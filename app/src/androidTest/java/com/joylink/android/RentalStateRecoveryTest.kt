package com.joylink.android

import android.content.Context
import android.view.View
import android.widget.EditText
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.joylink.android.data.Game
import com.joylink.android.data.OrderDetails
import com.joylink.android.data.OrderGame
import com.joylink.android.data.OrderSummary
import com.joylink.android.data.RentalApi
import com.joylink.android.data.RentalOrdersRepository
import com.joylink.android.ui.CheckoutViewModel
import com.joylink.android.ui.MainActivity
import com.joylink.android.ui.OrdersViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class RentalStateRecoveryTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    @Test fun sameCustomerKeepsSelectedAddressAfterNewProcessLogin() =
        checkRestoredAddress(customerId = "9", available = listOf("41", "42"), expected = "42")

    @Test fun anotherCustomerCannotReuseSavedAddressEvenWhenIdsOverlap() =
        checkRestoredAddress(customerId = "10", available = listOf("41", "42"), expected = "41")

    @Test fun deletedAddressFallsBackToAnAvailableDefault() =
        checkRestoredAddress(customerId = "9", available = listOf("41"), expected = "41")

    @Test fun anEmptyAddressBookDoesNotRestoreAnInvalidSelection() =
        checkRestoredAddress(customerId = "9", available = emptyList(), expected = null)

    private fun checkRestoredAddress(customerId: String, available: List<String>, expected: String?) {
        val fixture = RentalHttpFixture()
        fixture.expectLogin(customerId)
        fixture.expect("GET", "/api/account/addresses") {
            succeed(JSONArray().apply { available.forEachIndexed { i, id -> put(address(id, i == 0)) } })
        }
        withRepository(fixture) { repository ->
            val saved = SavedStateHandle(mapOf(
                "checkoutGameIds" to arrayListOf("1"), "checkoutDays" to 7,
                "checkoutAddressCustomer" to "9", "checkoutAddressId" to "42",
            ))
            val store = ViewModelStore()
            lateinit var model: CheckoutViewModel
            try {
                instrumentation.runOnMainSync {
                    model = CheckoutViewModel(repository, saved, MutableStateFlow(emptyList<Game>())) { it }
                    store.put("checkout", model)
                }
                instrumentation.waitForIdleSync()
                assertNull("A guest must not see saved account selections", model.state.value.selectedAddressId)
                assertNull(model.state.value.addresses)
                runBlocking { repository.signIn("test_customer", "fixture-password") }
                awaitState { model.state.value.addresses != null }
                assertEquals(available, model.state.value.addresses?.map { it.id })
                assertEquals(expected, model.state.value.selectedAddressId)
            } finally { instrumentation.runOnMainSync { store.clear() } }
        }
        fixture.assertConsumed()
    }

    @Test fun returnDialogAndDraftSurviveRecreationAndSubmitOnlyOnce() {
        val fixture = RentalHttpFixture()
        fixture.expectLogin()
        expectList(fixture)
        fixture.expect("POST", "/api/orders/72/return") { request ->
            assertEquals("SF-RESTORED-123", request.body.getString("tracking"))
            succeed(orderJson().put("status", "RETURNING").put("returnTracking", "SF-RESTORED-123"))
        }
        withRepository(fixture) { repository ->
            runBlocking { repository.signIn("test_customer", "fixture-password") }
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { it.showOrders("72", order(), repository) }
                waitForUi("Return action ready") { it.findViewById<View>(R.id.order_detail_primary)?.isShown == true }
                scenario.onActivity { it.findViewById<View>(R.id.order_detail_primary).performClick() }
                awaitDialog(scenario)
                scenario.onActivity { dialog(it)!!.findViewById<EditText>(R.id.return_tracking_input)!!.setText("  SF-RESTORED-123  ") }
                scenario.recreate()
                awaitDialog(scenario)
                scenario.onActivity {
                    val restored = dialog(it)!!
                    assertEquals("  SF-RESTORED-123  ", restored.findViewById<EditText>(R.id.return_tracking_input)!!.text.toString())
                }
                screenshot("17-return-draft-restored")
                scenario.onActivity { dialog(it)!!.getButton(AlertDialog.BUTTON_POSITIVE).performClick() }
                waitForUi("Order enters returning state") { it.findViewById<View>(R.id.order_detail_primary)?.isShown == false }
                scenario.recreate()
                instrumentation.waitForIdleSync()
                scenario.onActivity { assertNull("Completed action must not reopen the dialog", dialog(it)) }
            }
        }
        fixture.assertConsumed()
    }

    @Test fun explicitlyCancellingTheReturnDialogClearsItsDraft() {
        val fixture = RentalHttpFixture()
        fixture.expectLogin()
        expectList(fixture)
        withRepository(fixture) { repository ->
            runBlocking { repository.signIn("test_customer", "fixture-password") }
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { it.showOrders("72", order(), repository) }
                waitForUi("Return action ready") { it.findViewById<View>(R.id.order_detail_primary)?.isShown == true }
                scenario.onActivity { it.findViewById<View>(R.id.order_detail_primary).performClick() }
                awaitDialog(scenario)
                scenario.onActivity {
                    dialog(it)!!.findViewById<EditText>(R.id.return_tracking_input)!!.setText("DISCARDED-DRAFT")
                    dialog(it)!!.getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
                }
                scenario.recreate()
                instrumentation.waitForIdleSync()
                scenario.onActivity {
                    assertNull(dialog(it))
                    it.findViewById<View>(R.id.order_detail_primary).performClick()
                }
                awaitDialog(scenario)
                scenario.onActivity { assertEquals("", dialog(it)!!.findViewById<EditText>(R.id.return_tracking_input)!!.text.toString()) }
            }
        }
        fixture.assertConsumed()
    }

    @Test fun savedReturnDraftRecoversOnlyForItsOriginalCustomer() {
        val fixture = RentalHttpFixture()
        fixture.expectLogin()
        expectList(fixture)
        lateinit var restoredState: SavedStateHandle
        withRepository(fixture) { repository ->
            runBlocking { repository.signIn("test_customer", "fixture-password") }
            val store = ViewModelStore()
            lateinit var model: OrdersViewModel
            val saved = SavedStateHandle(mapOf("orderId" to "72", "orderCustomerId" to "9"))
            try {
                instrumentation.runOnMainSync {
                    model = OrdersViewModel(repository, saved, order())
                    store.put("orders", model)
                }
                awaitState { !model.state.value.loading }
                instrumentation.runOnMainSync {
                    model.openReturnDialog(order())
                    model.editReturnTracking("9", "72", "PROCESS-DRAFT")
                    restoredState = SavedStateHandle(saved.keys().associateWith { saved.get<Any?>(it) })
                }
            } finally { instrumentation.runOnMainSync { store.clear() } }
        }
        fixture.assertConsumed()
        checkRestoredReturn(SavedStateHandle(restoredState.keys().associateWith { restoredState.get<Any?>(it) }), "9", "PROCESS-DRAFT")
        checkRestoredReturn(restoredState, "10", null)
    }

    private fun checkRestoredReturn(saved: SavedStateHandle, customerId: String, expected: String?) {
        val fixture = RentalHttpFixture()
        fixture.expectLogin(customerId)
        if (customerId == "9") fixture.expect("GET", "/api/orders/72") { succeed(orderJson()) }
        expectList(fixture, empty = customerId != "9")
        withRepository(fixture) { repository ->
            val store = ViewModelStore()
            lateinit var model: OrdersViewModel
            try {
                instrumentation.runOnMainSync {
                    model = OrdersViewModel(repository, saved)
                    store.put("orders", model)
                }
                instrumentation.waitForIdleSync()
                assertNull(model.state.value.returnDraft)
                runBlocking { repository.signIn("test_customer", "fixture-password") }
                awaitState { model.state.value.displayedCustomer == customerId && !model.state.value.loading }
                if (expected == null) {
                    assertNull(model.state.value.returnDraft)
                    assertNull(model.state.value.selectedOrderId)
                } else {
                    awaitState { model.state.value.rows.firstOrNull()?.expanded?.details != null }
                    assertEquals(expected, model.state.value.returnDraft?.tracking)
                    assertTrue(model.state.value.returnDraft?.dialogOpen == true)
                }
            } finally { instrumentation.runOnMainSync { store.clear() } }
        }
        fixture.assertConsumed()
    }

    private fun expectList(fixture: RentalHttpFixture, empty: Boolean = false) {
        fixture.expect("GET", "/api/orders?page=1&pageSize=20") {
            succeed(JSONObject().put("page", 1).put("total", if (empty) 0 else 1)
                .put("list", JSONArray().apply { if (!empty) put(orderJson()) }))
        }
    }

    private fun order() = OrderDetails(
        OrderSummary("72", "RENTING", listOf(OrderGame("1", "Test cartridge", null)), 7,
            "21.00", "40.00", "61.00", "2026-12-01T12:00:00"),
        "9", "Test customer", "13800000000", "Test address", "2026-12-01T12:05:00",
        "SAMPLE-OUT", "2026-12-15T12:00:00", null, null, null,
    )

    private fun orderJson() = JSONObject().put("id", "72").put("customerId", "9").put("status", "RENTING")
        .put("rentalDays", 7).put("rentAmount", "21.00").put("depositAmount", "40.00").put("totalAmount", "61.00")
        .put("recipientName", "Test customer").put("phone", "13800000000").put("addressText", "Test address")
        .put("createdAt", "2026-12-01T12:00:00").put("paymentDueAt", "2026-12-01T12:05:00")
        .put("shippingTracking", "SAMPLE-OUT").put("returnDueAt", "2026-12-15T12:00:00")
        .put("games", JSONArray().put(JSONObject().put("gameId", "1").put("gameName", "Test cartridge")))
        .put("items", JSONArray().put(JSONObject().put("gameId", "1").put("gameName", "Test cartridge")))

    private fun address(id: String, default: Boolean) = JSONObject().put("id", id).put("recipientName", "Test customer")
        .put("phone", "13800000000").put("addressText", "Address $id").put("isDefault", default)

    private fun withRepository(fixture: RentalHttpFixture, action: (RentalOrdersRepository) -> Unit) {
        val context = instrumentation.targetContext
        val name = "recovery-${UUID.randomUUID()}"
        try { action(RentalOrdersRepository(context.getSharedPreferences(name, Context.MODE_PRIVATE), RentalApi(fixture::connect))) }
        finally { context.deleteSharedPreferences(name) }
    }

    private fun dialog(activity: MainActivity): AlertDialog? {
        val fragment = activity.supportFragmentManager.findFragmentById(R.id.fragment_container) ?: return null
        return fragment.javaClass.getDeclaredField("actionDialog").apply { isAccessible = true }.get(fragment) as? AlertDialog
    }

    private fun awaitDialog(scenario: ActivityScenario<MainActivity>) = awaitState {
        var showing = false
        scenario.onActivity { showing = dialog(it)?.isShowing == true }
        showing
    }

    private fun awaitState(ready: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 10000
        do {
            instrumentation.waitForIdleSync()
            if (ready()) return
            Thread.sleep(25)
        } while (System.currentTimeMillis() < deadline)
        assertTrue("Expected state did not arrive", ready())
    }
}
