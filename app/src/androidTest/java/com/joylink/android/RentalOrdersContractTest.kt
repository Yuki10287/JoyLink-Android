package com.joylink.android

import android.content.Context
import android.content.SharedPreferences
import android.view.View
import android.widget.CompoundButton
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withSubstring
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.joylink.android.data.AddressDraft
import com.joylink.android.data.CheckoutRequest
import com.joylink.android.data.Game
import com.joylink.android.data.OrderAction
import com.joylink.android.data.OrderGame
import com.joylink.android.data.RentalApi
import com.joylink.android.data.RentalApiException
import com.joylink.android.data.RentalCart
import com.joylink.android.data.RentalEstimate
import com.joylink.android.data.RentalOrdersRepository
import com.joylink.android.data.Registration
import com.joylink.android.data.normalizeReturnTracking
import com.joylink.android.ui.CheckoutFragment
import com.joylink.android.ui.MainActivity
import com.joylink.android.ui.OrdersFragment
import com.joylink.android.ui.ShippingAddressFragment
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class RentalOrdersContractTest {
    private val temporaryPreferences = mutableSetOf<String>()

    @After
    fun cleanUpPreferences() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        temporaryPreferences.forEach { context.deleteSharedPreferences(it) }
    }

    @Test
    fun registersUpdatesProfileAndClearsTheSessionOnlyAfterChangingThePassword() = runBlocking {
        val fixture = RentalHttpFixture()
        val repository = repository(fixture)
        val profile = JSONObject().put("id", "9").put("username", "test_customer")
            .put("nickname", "测试用户").put("email", "user@example.test").put("role", "CUSTOMER")
        fixture.expect("GET", "/api/auth/csrf") {
            succeed(JSONObject.NULL, cookies = listOf("XSRF-TOKEN=csrf-register; Path=/api; Secure"))
        }
        fixture.expect("POST", "/api/auth/register") { request ->
            assertEquals("csrf-register", request.headers["X-XSRF-TOKEN"])
            assertEquals("test_customer", request.body.getString("username"))
            assertEquals("user@example.test", request.body.getString("email"))
            assertFalse(request.body.has("nickname"))
            succeed(profile, status = 201)
        }
        fixture.expectLogin()
        fixture.expect("GET", "/api/account") { succeed(profile) }
        fixture.expect("PUT", "/api/account/profile") { request ->
            assertEquals("新昵称", request.body.getString("nickname"))
            assertEquals("new@example.test", request.body.getString("email"))
            assertOrderWrite(request)
            succeed(JSONObject(profile.toString()).put("nickname", "新昵称").put("email", "new@example.test"))
        }
        fixture.expect("PUT", "/api/account/password") { fail(400, "CURRENT_PASSWORD_INCORRECT") }
        fixture.expect("PUT", "/api/account/password") { request ->
            assertEquals("fixture-password", request.body.getString("currentPassword"))
            assertEquals("changed-password", request.body.getString("newPassword"))
            assertOrderWrite(request)
            succeed(JSONObject.NULL)
        }
        val registered = repository.register(Registration("test_customer", "fixture-password", "user@example.test", ""))
        assertEquals("test_customer", registered.username)
        assertNull(repository.state.value.customer)
        repository.signIn("test_customer", "fixture-password")
        assertEquals("user@example.test", repository.refreshProfile("9").email)
        repository.updateProfile("9", "新昵称", "new@example.test")
        assertEquals("新昵称", repository.state.value.customer?.name)
        val rejected = runCatching { repository.changePassword("9", "wrong", "changed-password") }.exceptionOrNull()
        assertEquals("CURRENT_PASSWORD_INCORRECT", (rejected as RentalApiException).code)
        assertEquals("9", repository.state.value.customer?.id)
        repository.changePassword("9", "fixture-password", "changed-password")
        assertNull(repository.state.value.customer)
        fixture.assertConsumed()
    }

    @Test
    fun managesAddressesThroughTheAccountEndpoints() = runBlocking {
        val fixture = RentalHttpFixture()
        val repository = repository(fixture)
        val edited = address().put("addressText", "新地址")
        val nonDefault = JSONObject(edited.toString()).put("isDefault", false)
        fixture.expectLogin()
        fixture.expect("GET", "/api/account/addresses") { succeed(JSONArray()) }
        fixture.expect("POST", "/api/account/addresses") { request ->
            assertTrue(request.body.getBoolean("isDefault"))
            succeed(address(), status = 201)
        }
        fixture.expect("GET", "/api/account/addresses/41") { succeed(address()) }
        fixture.expect("PUT", "/api/account/addresses/41") { request ->
            assertEquals("新地址", request.body.getString("addressText"))
            assertTrue(request.body.getBoolean("isDefault"))
            succeed(edited)
        }
        fixture.expect("GET", "/api/account/addresses/41") { succeed(edited) }
        fixture.expect("PUT", "/api/account/addresses/41") { request ->
            assertFalse(request.body.getBoolean("isDefault"))
            assertEquals("新地址", request.body.getString("addressText"))
            succeed(nonDefault)
        }
        fixture.expect("PUT", "/api/account/addresses/41/default") { request ->
            assertEquals(0, request.body.length())
            assertOrderWrite(request)
            succeed(edited)
        }
        fixture.expect("DELETE", "/api/account/addresses/41") { request ->
            assertOrderWrite(request)
            succeed(JSONObject.NULL)
        }
        repository.signIn("test_customer", "fixture-password")
        val draft = AddressDraft("测试用户", "13800000000", "测试地址", true)
        assertTrue(repository.addAddress("9", draft).isDefault)
        assertEquals("测试地址", repository.address("9", "41").address)
        assertEquals("新地址", repository.updateAddress("9", "41", draft.copy(address = "新地址")).address)
        assertFalse(repository.changeDefaultAddress("9", "41", false).isDefault)
        assertTrue(repository.changeDefaultAddress("9", "41", true).isDefault)
        repository.deleteAddress("9", "41")
        fixture.assertConsumed()
    }

    @Test
    fun orderShortcutsFilterAllPagesOnTheServer() {
        val fixture = RentalHttpFixture()
        val repository = repository(fixture)
        fixture.expectLogin()
        fun row(id: Int, status: String) = order().put("id", id.toString()).put("status", status).put("games", games())
        fun page(number: Int, total: Int, entries: List<JSONObject>) =
            succeed(JSONObject().put("page", number).put("total", total).put("list", JSONArray(entries)))

        val completed = row(51, "COMPLETED")
        fixture.expect("GET", "/api/orders?page=1&pageSize=20") { page(1, 1, listOf(completed)) }
        fixture.expect("GET", "/api/orders?page=1&pageSize=20&status=PENDING_PAYMENT") {
            page(1, 21, (100 downTo 81).map { row(it, "PENDING_PAYMENT") })
        }
        fixture.expect("GET", "/api/orders?page=2&pageSize=20&status=PENDING_PAYMENT") {
            page(2, 21, listOf(row(80, "PENDING_PAYMENT")))
        }
        fixture.expect("GET", "/api/orders?page=1&pageSize=20&status=SHIPPED") {
            page(1, 1, listOf(row(70, "SHIPPED")))
        }
        fixture.expect("GET", "/api/orders?page=1&pageSize=20&status=SHIPPED&overdue=true") {
            page(1, 0, emptyList())
        }
        fixture.expect("GET", "/api/orders?page=1&pageSize=20&status=COMPLETED") {
            page(1, 1, listOf(completed))
        }
        runBlocking { repository.signIn("test_customer", "fixture-password") }

        fun waitForList(count: Int, statusLabel: Int) {
            waitForUi("订单分类显示 $count 条订单") { root ->
                root.findViewById<RecyclerView>(R.id.orders_list)?.adapter?.itemCount == count &&
                    root.findViewById<TextView>(R.id.order_row_status)?.text?.toString() == root.resources.getString(statusLabel)
            }
        }

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { it.showOrders(ordersOverride = repository) }
            waitForList(1, R.string.order_status_completed)
            onView(withId(R.id.order_shortcut_payment)).perform(click())
            waitForList(20, R.string.order_status_payment)
            scenario.recreate()
            waitForList(20, R.string.order_status_payment)
            onView(withId(R.id.orders_more_button)).perform(click())
            waitForList(21, R.string.order_status_payment)
            onView(withId(R.id.order_shortcut_receipt)).perform(click())
            waitForList(1, R.string.order_status_shipped)
            onView(withId(R.id.orders_filter_overdue)).perform(click())
            waitForUi("逾期筛选显示空状态，并保留待收货分类") { root ->
                root.findViewById<View>(R.id.order_shortcut_receipt)?.isSelected == true &&
                    root.findViewById<CompoundButton>(R.id.orders_filter_overdue)?.isChecked == true &&
                    root.findViewById<TextView>(R.id.orders_message)?.text?.toString() ==
                    root.resources.getString(R.string.orders_filter_empty)
            }
            onView(withId(R.id.orders_filter_completed)).perform(click())
            waitForList(1, R.string.order_status_completed)
        }
        fixture.assertConsumed()
    }

    @Test
    fun choosingAnAddressAndSubmittingCheckoutExpandsTheCreatedOrder() {
        val fixture = RentalHttpFixture()
        val repository = repository(fixture)
        fixture.expectLogin()
        fixture.expect("GET", "/api/account/addresses") {
            succeed(JSONArray().put(address()).put(address().put("id", "42").put("addressText", "另一个测试地址").put("isDefault", false)))
        }
        val submitted = java.util.concurrent.CountDownLatch(1)
        val finish = java.util.concurrent.CountDownLatch(1)
        var key = ""
        fixture.expect("PUT", "/api/checkout-confirmations/") { request ->
            key = request.path.substringAfterLast('/')
            assertCheckout(request.body, addressId = "42")
            succeed(confirmation(key, request.body, null))
        }
        fixture.expect("POST", "/api/orders") { request ->
            assertEquals(key, request.body.getString("confirmationKey"))
            assertCheckout(request.body.getJSONObject("content"), addressId = "42")
            assertOrderWrite(request)
            submitted.countDown()
            assertTrue("Release the simulated order response", finish.await(20, java.util.concurrent.TimeUnit.SECONDS))
            succeed(order())
        }
        fixture.expect("GET", "/api/orders?page=1&pageSize=20") {
            succeed(JSONObject().put("page", 1).put("total", 1)
                .put("list", JSONArray().put(order().put("games", games()))))
        }
        runBlocking { repository.signIn("test_customer", "fixture-password") }

        val estimate = requireNotNull(RentalEstimate.calculate("3.00", "40.00", 7))
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val checkout = CheckoutFragment.start(listOf(OrderGame("1", "测试卡带", "/media/games/1.jpg")), estimate, repository)
                activity.supportFragmentManager.beginTransaction().setReorderingAllowed(true)
                    .replace(R.id.fragment_container, checkout, "checkout")
                    .addToBackStack("checkout").commit()
            }
            waitForUi("已选中收货地址，可提交订单") { root ->
                val action = root.findViewById<TextView>(R.id.checkout_action)
                action != null && action.isEnabled && action.text == root.resources.getString(R.string.checkout_submit)
            }
            onView(withId(R.id.checkout_selected_address)).check(matches(withText("测试地址")))
            onView(withId(R.id.checkout_change_address)).perform(click())
            screenshot("15-checkout-address-sheet")
            onView(withSubstring("另一个测试地址")).perform(click())
            onView(withId(R.id.checkout_selected_address)).check(matches(withText("另一个测试地址")))
            scenario.recreate()
            onView(withId(R.id.checkout_selected_address)).check(matches(withText("另一个测试地址")))
            screenshot("16-checkout-confirm")
            onView(withId(R.id.checkout_action)).perform(click())
            try {
                assertTrue(submitted.await(10, java.util.concurrent.TimeUnit.SECONDS))
                scenario.recreate()
                waitForUi("重建后仍在提交同一笔订单") { root ->
                    root.findViewById<View>(R.id.checkout_action)?.isEnabled == false
                }
            } finally { finish.countDown() }
            waitForUi("刚提交的订单原位展开并确认") { root ->
                val title = root.findViewById<TextView>(R.id.order_screen_title)
                title?.text == root.resources.getString(R.string.orders_title) &&
                    root.findViewById<android.view.View>(R.id.order_detail_content)?.isShown == true &&
                    repository.state.value.attempt == null
            }
            scenario.onActivity { activity ->
                val detail = activity.supportFragmentManager.findFragmentById(R.id.fragment_container)
                assertTrue(detail is OrdersFragment)
                assertEquals("72", detail?.arguments?.getString("orderId"))
            }
        }
        assertNull(repository.state.value.attempt)
        fixture.assertConsumed()
    }

    @Test
    fun checkoutOffersToAddAnAddressWhenNoneIsSaved() {
        val fixture = RentalHttpFixture()
        val repository = repository(fixture)
        fixture.expectLogin()
        fixture.expect("GET", "/api/account/addresses") { succeed(JSONArray()) }
        runBlocking { repository.signIn("test_customer", "fixture-password") }

        val estimate = requireNotNull(RentalEstimate.calculate("3.00", "40.00", 7))
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val checkout = CheckoutFragment.start(listOf(OrderGame("1", "测试卡带", null)), estimate, repository)
                activity.supportFragmentManager.beginTransaction().setReorderingAllowed(true)
                    .replace(R.id.fragment_container, checkout, "checkout")
                    .addToBackStack("checkout").commit()
            }
            waitForUi("可添加第一个收货地址") { root ->
                val action = root.findViewById<TextView>(R.id.checkout_action)
                action != null && action.isEnabled && action.text == root.resources.getString(R.string.checkout_add_address)
            }
            onView(withId(R.id.checkout_action)).perform(click())
            scenario.onActivity { activity ->
                val form = activity.supportFragmentManager.findFragmentById(R.id.fragment_container)
                assertTrue(form is ShippingAddressFragment)
            }
        }
        fixture.assertConsumed()
    }

    @Test
    fun followsTheSameOrderFromCheckoutThroughReturnAndRefund() = runBlocking {
        val fixture = RentalHttpFixture()
        val repository = repository(fixture)
        fixture.expectLogin()
        fixture.expect("GET", "/api/account/addresses") { succeed(JSONArray()) }
        fixture.expect("POST", "/api/account/addresses") { request ->
            assertEquals("13800000000", request.body.getString("phone"))
            assertEquals("测试地址", request.body.getString("addressText"))
            assertEquals("csrf-after-login", request.headers["X-XSRF-TOKEN"])
            succeed(address(), status = 201)
        }
        var key = ""
        fixture.expect("PUT", "/api/checkout-confirmations/") { request ->
            key = request.path.substringAfterLast('/')
            UUID.fromString(key)
            assertCheckout(request.body)
            assertEquals("csrf-after-login", request.headers["X-XSRF-TOKEN"])
            succeed(confirmation(key, request.body, null))
        }
        fixture.expect("POST", "/api/orders") { request ->
            assertEquals(key, request.body.getString("confirmationKey"))
            assertCheckout(request.body.getJSONObject("content"))
            assertTrue(request.headers["Cookie"].orEmpty().contains("JSESSIONID=session-token"))
            succeed(order())
        }
        fixture.expect("GET", "/api/orders?page=1&pageSize=20") {
            succeed(JSONObject().put("page", 1).put("total", 1)
                .put("list", JSONArray().put(order().put("games", games()))))
        }
        fixture.expect("GET", "/api/orders/72") { succeed(order()) }
        fixture.expect("POST", "/api/orders/72/payment") { request ->
            assertOrderWrite(request)
            succeed(order().put("status", "PENDING_SHIPMENT"))
        }
        fixture.expect("GET", "/api/orders/72") {
            succeed(order().put("status", "SHIPPED").put("shippingTracking", "SF000001"))
        }
        fixture.expect("POST", "/api/orders/72/receipt") { request ->
            assertOrderWrite(request)
            succeed(order().put("status", "RENTING"))
        }
        fixture.expect("POST", "/api/orders/72/return") { request ->
            assertOrderWrite(request)
            assertEquals("SF000002", request.body.getString("tracking"))
            succeed(order().put("status", "RETURNING"))
        }
        fixture.expect("GET", "/api/orders/72") {
            succeed(order().put("status", "COMPLETED").put("refundAmount", "40.00"))
        }
        fixture.expect("POST", "/api/auth/logout") { request ->
            assertEquals("csrf-after-login", request.headers["X-XSRF-TOKEN"])
            succeed(JSONObject.NULL)
        }

        repository.signIn("test_customer", "fixture-password")
        assertEquals("9", repository.state.value.customer?.id)
        val selected = repository.addAddress("9", AddressDraft("测试用户", "13800000000", "测试地址"))
        val submitted = repository.placeOrder("9", CheckoutRequest(listOf("1"), 7, selected.id), "测试卡带")
        assertEquals("72", submitted.summary.id)
        assertEquals("61.00", submitted.summary.total)
        assertEquals("72", repository.state.value.attempt?.orderId)
        val listed = repository.listOrders("9", 1)
        assertFalse(listed.hasMore)
        val preview = listed.orders.single().games.single()
        assertEquals("测试卡带", preview.name)
        assertEquals("1", preview.id)
        assertEquals("/media/games/1.jpg", preview.coverUrl)
        assertEquals("测试地址", repository.order("9", "72").address)
        repository.acknowledgeOrder("9", "72")
        assertNull(repository.state.value.attempt)
        val paid = repository.updateOrder("9", submitted.summary.id, OrderAction.PAY)
        assertEquals("PENDING_SHIPMENT", paid.summary.status)
        val shipped = repository.order("9", submitted.summary.id)
        assertEquals("SHIPPED", shipped.summary.status)
        assertEquals("SF000001", shipped.shippingTracking)
        val received = repository.updateOrder("9", submitted.summary.id, OrderAction.RECEIVE)
        assertEquals("RENTING", received.summary.status)
        val returned = repository.updateOrder("9", submitted.summary.id, OrderAction.RETURN, "SF000002")
        assertEquals("RETURNING", returned.summary.status)
        val completed = repository.order("9", submitted.summary.id)
        assertEquals(submitted.summary.id, completed.summary.id)
        assertEquals("COMPLETED", completed.summary.status)
        assertEquals("40.00", completed.refundAmount)
        repository.signOut("9")
        assertNull(repository.state.value.customer)
        fixture.assertConsumed()
    }

    @Test
    fun recoversACartOrderAfterTheResponseIsLostAndRemovesOnlyItsOriginalEntries() = runBlocking {
        val preferencesName = "rental-order-recovery-${UUID.randomUUID()}"
        val cartPreferences = preferences("rental-cart-recovery-${UUID.randomUUID()}")
        val cart = RentalCart(cartPreferences)
        val gameIds = listOf("1", "4")
        for (id in gameIds + "5") cart.add(cartGame(id))
        cart.select(cart.entries.value.last().key, false)
        val entryKeys = cart.entries.value.filter { it.selected }.map { it.key }
        val first = RentalHttpFixture()
        val original = repository(first, preferencesName, cart)
        var key = ""
        first.expectLogin()
        first.expect("PUT", "/api/checkout-confirmations/") { request ->
            key = request.path.substringAfterLast('/')
            assertCheckout(request.body, gameIds)
            succeed(confirmation(key, request.body, null))
        }
        first.expect("POST", "/api/orders") { request ->
            assertEquals(key, request.body.getString("confirmationKey"))
            assertCheckout(request.body.getJSONObject("content"), gameIds)
            throw IOException("Fixture loses the response after committing the order")
        }

        original.signIn("test_customer", "fixture-password")
        val failure = runCatching {
            original.placeOrder("9", CheckoutRequest(gameIds, 7, "41"), "两张测试卡带", entryKeys)
        }.exceptionOrNull()
        assertTrue(failure is IOException)
        assertEquals(key, original.state.value.attempt?.key)
        assertEquals(listOf("1", "4", "5"), cart.entries.value.map { it.gameId })
        first.assertConsumed()

        val restarted = RentalHttpFixture()
        val reopenedCart = RentalCart(cartPreferences)
        assertEquals(cart.entries.value, reopenedCart.entries.value)
        reopenedCart.remove(listOf(entryKeys.first()))
        reopenedCart.add(cartGame("1"))
        reopenedCart.add(cartGame("1"))
        val recovered = repository(restarted, preferencesName, reopenedCart)
        restarted.expectLogin()
        restarted.expect("PUT", "/api/checkout-confirmations/$key") { request ->
            assertCheckout(request.body, gameIds)
            succeed(confirmation(key, request.body, "72"))
        }
        restarted.expect("GET", "/api/orders/72") {
            succeed(order().put("items", games().put(JSONObject().put("gameId", "4").put("gameName", "另一张卡带"))))
        }
        recovered.signIn("test_customer", "fixture-password")
        assertEquals(key, recovered.state.value.attempt?.key)
        val completed = recovered.resumeOrder("9")
        assertEquals("72", completed.summary.id)
        assertEquals(gameIds, completed.summary.games.map { it.id })
        assertEquals(listOf("5", "1"), reopenedCart.entries.value.map { it.gameId })
        recovered.acknowledgeOrder("9", "72")
        assertEquals(reopenedCart.entries.value, RentalCart(cartPreferences).entries.value)
        restarted.assertConsumed()
    }

    @Test
    fun readsThePreviousVersionsSingleGameCheckout() = runBlocking {
        val name = "rental-legacy-${UUID.randomUUID()}"
        val key = UUID.randomUUID().toString()
        val previous = JSONObject().put("key", key).put("gameId", "1").put("days", 7)
            .put("addressId", "41").put("gameName", "测试卡带")
        assertTrue(preferences(name).edit().putString("9", previous.toString()).commit())
        val fixture = RentalHttpFixture()
        fixture.expectLogin()
        val repository = repository(fixture, name)
        repository.signIn("test_customer", "fixture-password")
        val attempt = repository.state.value.attempt
        assertEquals(key, attempt?.key)
        assertEquals(CheckoutRequest(listOf("1"), 7, "41"), attempt?.request)
        assertTrue(attempt?.cartEntryKeys.orEmpty().isEmpty())
        fixture.assertConsumed()
    }

    @Test
    fun refreshesCsrfBeforeRetryingAndUnblocksCheckoutAfterAStockRejection() = runBlocking {
        val fixture = RentalHttpFixture()
        val repository = repository(fixture)
        var key = ""
        fixture.expectLogin()
        fixture.expect("PUT", "/api/checkout-confirmations/") { request ->
            key = request.path.substringAfterLast('/')
            assertCheckout(request.body)
            fail(403, "CSRF_TOKEN_INVALID")
        }
        fixture.expect("GET", "/api/auth/csrf") {
            succeed(JSONObject.NULL, cookies = listOf("XSRF-TOKEN=refreshed; Path=/api; Secure"))
        }
        fixture.expect("PUT", "/api/checkout-confirmations/") { request ->
            assertEquals(key, request.path.substringAfterLast('/'))
            assertEquals("refreshed", request.headers["X-XSRF-TOKEN"])
            assertCheckout(request.body)
            succeed(confirmation(key, request.body, null))
        }
        fixture.expect("POST", "/api/orders") { request ->
            assertEquals(key, request.body.getString("confirmationKey"))
            fail(409, "INSUFFICIENT_STOCK")
        }
        repository.signIn("test_customer", "fixture-password")
        val failure = runCatching {
            repository.placeOrder("9", CheckoutRequest(listOf("1"), 7, "41"), "测试卡带")
        }.exceptionOrNull()
        assertNotNull(failure)
        assertEquals("INSUFFICIENT_STOCK", (failure as RentalApiException).code)
        assertNull(repository.state.value.attempt)
        fixture.assertConsumed()
    }

    @Test
    fun paysAndCancelsAnOrderUsingTheCustomerSession() = runBlocking {
        val fixture = RentalHttpFixture()
        val repository = repository(fixture)
        fixture.expectLogin()
        fixture.expect("POST", "/api/orders/72/payment") { request ->
            assertOrderWrite(request)
            assertEquals(0, request.body.length())
            succeed(order().put("status", "PENDING_SHIPMENT"))
        }
        fixture.expect("POST", "/api/orders/72/cancellation") { request ->
            assertOrderWrite(request)
            assertEquals(0, request.body.length())
            succeed(order().put("status", "CANCELLED").put("cancelReason", "CUSTOMER").put("refundAmount", "61.00"))
        }

        repository.signIn("test_customer", "fixture-password")
        assertEquals(listOf(OrderAction.PAY, OrderAction.CANCEL), actionsFor("PENDING_PAYMENT"))
        val paid = repository.updateOrder("9", "72", OrderAction.PAY)
        assertEquals("PENDING_SHIPMENT", paid.summary.status)
        assertEquals(listOf(OrderAction.CANCEL), actionsFor(paid.summary.status))
        val cancelled = repository.updateOrder("9", "72", OrderAction.CANCEL)
        assertEquals("CANCELLED", cancelled.summary.status)
        assertEquals("CUSTOMER", cancelled.cancelReason)
        assertEquals("61.00", cancelled.refundAmount)
        assertTrue(actionsFor(cancelled.summary.status).isEmpty())
        fixture.assertConsumed()
    }

    @Test
    fun confirmsReceiptAndReturnsTheWholeOrderWithATrackingNumber() = runBlocking {
        val fixture = RentalHttpFixture()
        val repository = repository(fixture)
        fixture.expectLogin()
        fixture.expect("POST", "/api/orders/72/receipt") { request ->
            assertOrderWrite(request)
            assertEquals(0, request.body.length())
            succeed(order().put("status", "RENTING").put("returnDueAt", "2026-11-30T20:00:00"))
        }
        fixture.expect("POST", "/api/orders/72/return") { request ->
            assertOrderWrite(request)
            assertEquals(1, request.body.length())
            assertEquals("SF1234567890", request.body.getString("tracking"))
            succeed(order().put("status", "RETURNING").put("returnTracking", "SF1234567890"))
        }

        repository.signIn("test_customer", "fixture-password")
        assertEquals(listOf(OrderAction.RECEIVE), actionsFor("SHIPPED"))
        val received = repository.updateOrder("9", "72", OrderAction.RECEIVE)
        assertEquals("RENTING", received.summary.status)
        assertEquals("2026-11-30T20:00:00", received.returnDueAt)
        assertEquals(listOf(OrderAction.RETURN), actionsFor(received.summary.status))
        assertNull(normalizeReturnTracking(" \n "))
        assertNull(normalizeReturnTracking("A".repeat(256)))
        assertEquals(255, normalizeReturnTracking("A".repeat(255))?.length)
        val returned = repository.updateOrder("9", "72", OrderAction.RETURN, "  SF1234567890  ")
        assertEquals("RETURNING", returned.summary.status)
        assertEquals("SF1234567890", returned.returnTracking)
        assertTrue(actionsFor(returned.summary.status).isEmpty())
        assertTrue(actionsFor("COMPLETED").isEmpty())
        fixture.assertConsumed()
    }

    @Test
    fun exposesTheTimeoutAndReadsTheCancelledOrder() = runBlocking {
        val fixture = RentalHttpFixture()
        val repository = repository(fixture)
        fixture.expectLogin()
        fixture.expect("POST", "/api/orders/72/payment") { request ->
            assertOrderWrite(request)
            fail(409, "PAYMENT_DEADLINE_PASSED")
        }
        fixture.expect("GET", "/api/orders/72") {
            succeed(order().put("status", "CANCELLED").put("cancelReason", "PAYMENT_TIMEOUT"))
        }

        repository.signIn("test_customer", "fixture-password")
        val failure = runCatching { repository.updateOrder("9", "72", OrderAction.PAY) }.exceptionOrNull()
        assertEquals("PAYMENT_DEADLINE_PASSED", (failure as RentalApiException).code)
        val refreshed = repository.order("9", "72")
        assertEquals("CANCELLED", refreshed.summary.status)
        assertEquals("PAYMENT_TIMEOUT", refreshed.cancelReason)
        assertNull(refreshed.refundAmount)
        assertTrue(actionsFor(refreshed.summary.status).isEmpty())
        fixture.assertConsumed()
    }

    private fun actionsFor(status: String) = OrderAction.entries.filter { it.isAvailable(status) }

    private fun assertOrderWrite(request: RecordedRequest) {
        assertEquals("csrf-after-login", request.headers["X-XSRF-TOKEN"])
        assertTrue(request.headers["Cookie"].orEmpty().contains("JSESSIONID=session-token"))
    }

    private fun repository(
        fixture: RentalHttpFixture,
        preferencesName: String = "rental-order-test-${UUID.randomUUID()}",
        cart: RentalCart? = null,
    ) = RentalOrdersRepository(preferences(preferencesName), RentalApi(fixture::connect), cart)

    private fun preferences(name: String): SharedPreferences {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        temporaryPreferences.add(name)
        return context.getSharedPreferences(name, Context.MODE_PRIVATE)
    }

    private fun assertCheckout(body: JSONObject, gameIds: List<String> = listOf("1"), addressId: String = "41") {
        val ids = body.getJSONArray("gameIds")
        assertEquals(gameIds, List(ids.length()) { ids.getString(it) })
        assertEquals(7, body.getInt("rentalDays"))
        assertEquals(addressId, body.getString("addressId"))
    }

    private fun cartGame(id: String) = Game(
        id = id, name = "测试卡带 $id", description = "", categoryName = "冒险", coverUrl = "",
        minPlayers = 1, maxPlayers = 1, languages = "zh-CN", dailyRent = "3.00", deposit = "40.00",
        availableStock = 1, catalogOrder = 0, savedAt = 0,
    )

    private fun address() = JSONObject()
        .put("id", "41").put("recipientName", "测试用户").put("phone", "13800000000")
        .put("addressText", "测试地址").put("isDefault", true)

    private fun games() = JSONArray().put(
        JSONObject().put("gameId", "1").put("gameName", "测试卡带").put("coverUrl", "/media/games/1.jpg"),
    )

    private fun order() = address()
        .put("id", "72").put("customerId", "9").put("status", "PENDING_PAYMENT").put("rentalDays", 7)
        .put("rentAmount", "21.00").put("depositAmount", "40.00").put("totalAmount", "61.00")
        .put("createdAt", "2026-11-23T20:00:00").put("paymentDueAt", "2026-11-23T20:05:00")
        .put("shippingTracking", JSONObject.NULL).put("returnDueAt", JSONObject.NULL)
        .put("items", JSONArray().put(JSONObject().put("gameId", "1").put("gameName", "测试卡带")
            .put("dailyRent", "3.00").put("deposit", "40.00"))).put("games", games())

    private fun confirmation(key: String, content: JSONObject, orderId: String?) =
        JSONObject().put("confirmationKey", key).put("content", content).put("orderId", orderId ?: JSONObject.NULL)
}

internal data class RecordedRequest(val path: String, val headers: Map<String, String>, val body: JSONObject)

internal data class FixtureResponse(val status: Int, val payload: JSONObject, val cookies: List<String>)

internal fun succeed(data: Any, status: Int = 200, cookies: List<String> = emptyList()) =
    FixtureResponse(status, JSONObject().put("code", "SUCCESS").put("data", data), cookies)

private fun fail(status: Int, code: String) =
    FixtureResponse(status, JSONObject().put("code", code).put("data", JSONObject.NULL), emptyList())

internal class RentalHttpFixture {
    private data class ExpectedRequest(
        val method: String,
        val path: String,
        val respond: (RecordedRequest) -> FixtureResponse,
    )

    private val requests = ArrayDeque<ExpectedRequest>()

    fun expect(method: String, path: String, respond: (RecordedRequest) -> FixtureResponse) {
        requests.addLast(ExpectedRequest(method, path, respond))
    }

    fun expectLogin(customerId: String = "9", beforeResponse: () -> Unit = {}) {
        expect("GET", "/api/auth/csrf") {
            succeed(JSONObject.NULL, cookies = listOf("XSRF-TOKEN=csrf-before-login; Path=/api; Secure"))
        }
        expect("POST", "/api/auth/login") { request ->
            assertEquals("csrf-before-login", request.headers["X-XSRF-TOKEN"])
            assertEquals("test_customer", request.body.getString("username"))
            assertEquals("fixture-password", request.body.getString("password"))
            beforeResponse()
            succeed(
                JSONObject().put("id", customerId).put("role", "CUSTOMER").put("nickname", "测试顾客"),
                cookies = listOf("JSESSIONID=session-token; Path=/api; Secure; HttpOnly"),
            )
        }
        expect("GET", "/api/auth/csrf") { request ->
            assertTrue(request.headers["Cookie"].orEmpty().contains("JSESSIONID=session-token"))
            succeed(JSONObject.NULL, cookies = listOf("XSRF-TOKEN=csrf-after-login; Path=/api; Secure"))
        }
    }

    fun assertConsumed() = assertTrue("Expected requests remain", requests.isEmpty())

    fun connect(uri: URI): HttpURLConnection {
        assertEquals("https", uri.scheme)
        return object : HttpURLConnection(uri.toURL()) {
            private val written = ByteArrayOutputStream()
            private val headers = mutableMapOf<String, String>()
            private val response by lazy {
                val expected = requests.removeFirst()
                val path = uri.rawPath + (uri.rawQuery?.let { "?$it" } ?: "")
                assertEquals(expected.method, requestMethod)
                if (expected.path.endsWith('/')) assertTrue(path.startsWith(expected.path))
                else assertEquals(expected.path, path)
                assertFalse(instanceFollowRedirects)
                val body = if (written.size() == 0) JSONObject() else JSONObject(written.toString(Charsets.UTF_8.name()))
                expected.respond(RecordedRequest(path, headers.toMap(), body))
            }

            override fun setRequestProperty(key: String, value: String) {
                headers[key] = value
            }

            override fun getOutputStream() = written
            override fun getResponseCode() = response.status
            override fun getHeaderFields() = mapOf("Set-Cookie" to response.cookies)
            override fun getInputStream() = response.payload.toString().byteInputStream(Charsets.UTF_8)
            override fun getErrorStream() = inputStream
            override fun connect() = Unit
            override fun disconnect() = Unit
            override fun usingProxy() = false
        }
    }
}
