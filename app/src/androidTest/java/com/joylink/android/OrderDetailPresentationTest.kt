package com.joylink.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.GeneralClickAction
import androidx.test.espresso.action.Press
import androidx.test.espresso.action.Tap
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.matcher.ViewMatchers.isDescendantOfA
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import coil.request.SuccessResult
import coil.result
import com.joylink.android.data.OrderDetails
import com.joylink.android.data.OrderGame
import com.joylink.android.data.OrderSummary
import com.joylink.android.data.RentalApi
import com.joylink.android.data.RentalOrdersRepository
import com.joylink.android.databinding.FragmentOrdersBinding
import com.joylink.android.databinding.ItemOrderBinding
import com.joylink.android.databinding.ViewInlineOrderDetailsBinding
import com.joylink.android.ui.InlineOrderState
import com.joylink.android.ui.MainActivity
import com.joylink.android.ui.OrdersFragment
import com.joylink.android.ui.showInlineOrder
import kotlinx.coroutines.runBlocking
import org.hamcrest.Matchers.allOf
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class OrderDetailPresentationTest {
    private val cartridges = listOf(
        OrderGame("4", "星之卡比 探索发现", null),
        OrderGame("5", "超级马力欧 奥德赛", null),
        OrderGame("6", "路易吉洋馆 3", null),
    )

    private val summary = OrderSummary(
        id = "72", status = "PENDING_PAYMENT", games = cartridges, days = 7,
        rent = "21.00", deposit = "40.00", total = "61.00", createdAt = "2026-11-23T20:00:00",
    )

    @Test
    fun tappingTheStackExpandsDetailsInPlaceAndBlankSpaceCollapses() {
        val fixture = RentalHttpFixture()
        fixture.expectLogin()
        fun games(includeBanner: Boolean = false) = JSONArray(cartridges.map { game ->
            JSONObject().put("gameId", game.id).put("gameName", game.name).apply {
                if (includeBanner) put("coverUrl", "/media/games/${game.id}.jpg")
            }
        })
        fun snapshot() = JSONObject()
            .put("id", summary.id).put("status", summary.status).put("rentalDays", summary.days)
            .put("rentAmount", summary.rent).put("depositAmount", summary.deposit).put("totalAmount", summary.total)
            .put("createdAt", summary.createdAt)
        fixture.expect("GET", "/api/orders?page=1&pageSize=20") {
            succeed(JSONObject().put("page", 1).put("total", 1)
                .put("list", JSONArray().put(snapshot().put("games", games(includeBanner = true)))))
        }
        fixture.expect("GET", "/api/orders/72") {
            succeed(snapshot().put("items", games()).put("customerId", "9").put("recipientName", "测试收件人")
                .put("phone", "13800000000").put("addressText", "测试地址")
                .put("paymentDueAt", "2026-11-23T20:05:00"))
        }

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "inline-order-test-" + UUID.randomUUID()
        val repository = RentalOrdersRepository(
            context.getSharedPreferences(name, Context.MODE_PRIVATE), RentalApi(fixture::connect),
        )
        try {
            runBlocking { repository.signIn("test_customer", "fixture-password") }
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { it.showOrders(ordersOverride = repository) }
                waitForUi("订单卡带叠放已显示") { it.findViewById<View>(R.id.order_row_covers)?.isShown == true }
                lateinit var fragment: OrdersFragment
                lateinit var row: ItemOrderBinding
                lateinit var previewArtwork: Bitmap
                scenario.onActivity { activity ->
                    fragment = activity.supportFragmentManager.findFragmentById(R.id.fragment_container) as OrdersFragment
                    val list = FragmentOrdersBinding.bind(fragment.requireView()).ordersList
                    row = ItemOrderBinding.bind(requireNotNull(list.findViewHolderForAdapterPosition(0)).itemView)
                    assertFalse(row.orderRowDetails.root.isVisible)
                }
                waitForUi("列表返回横幅地址时也直接显示方形封面") {
                    val result = row.orderCoverFirst.root.result as? SuccessResult
                    val artwork = (result?.drawable as? BitmapDrawable)?.bitmap
                    result?.request?.data == "file:///android_asset/square-covers/kirby-forgotten-land.jpg" &&
                        artwork != null && artwork.width == artwork.height
                }
                scenario.onActivity {
                    val result = row.orderCoverFirst.root.result as SuccessResult
                    previewArtwork = (result.drawable as BitmapDrawable).bitmap
                }
                screenshot("10-order-preview")
                onView(withId(R.id.order_row_covers)).perform(click())
                waitForUi("费用、物流与三张卡带在同一张订单卡里展开") {
                    row.orderRowCartridges.childCount == cartridges.size &&
                        row.orderRowDetails.orderDetailContent.isShown &&
                        row.orderRowDetails.root.alpha == 1f
                }
                waitForUi("展开后沿用叠放时的方形封面") {
                    val cover = row.orderRowCartridges.getChildAt(0)?.findViewById<ImageView>(R.id.cartridge_art)
                    val result = cover?.result as? SuccessResult
                    val artwork = (result?.drawable as? BitmapDrawable)?.bitmap
                    result?.request?.data == "file:///android_asset/square-covers/kirby-forgotten-land.jpg" &&
                        artwork != null && previewArtwork.sameAs(artwork)
                }
                screenshot("09-order-expanded")
                onView(allOf(withText(cartridges.first().name), isDescendantOfA(withId(R.id.order_row_cartridges))))
                    .perform(click())
                scenario.onActivity { activity ->
                    assertSame(fragment, activity.supportFragmentManager.findFragmentById(R.id.fragment_container))
                    assertTrue(row.orderRowCartridges.isVisible)
                    assertEquals("¥61.00", row.orderRowDetails.orderDetailTotal.orderFactValue.text.toString())
                    assertTrue(row.orderRowDetails.orderDetailDelivery.text.contains("测试地址"))
                }

                onView(withId(R.id.orders_list)).perform(GeneralClickAction(Tap.SINGLE, {
                    val origin = IntArray(2)
                    row.root.getLocationOnScreen(origin)
                    val padding = 6 * row.root.resources.displayMetrics.density
                    floatArrayOf(origin[0] + row.root.width / 2f, origin[1] + padding)
                }, Press.FINGER))
                waitForUi("点击空白后收起订单并恢复卡带叠放") {
                    val artwork = (row.orderCoverFirst.root.drawable as? BitmapDrawable)?.bitmap
                    row.orderRowCovers.isShown && !row.orderRowCartridges.isVisible &&
                        !row.orderRowDetails.root.isVisible && artwork != null && previewArtwork.sameAs(artwork)
                }
            }
            fixture.assertConsumed()
        } finally {
            context.deleteSharedPreferences(name)
        }
    }

    @Test
    fun groupsFeesAndShowsTheDeadlineAndActionsForTheCurrentStatus() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val binding = ViewInlineOrderDetailsBinding.inflate(activity.layoutInflater)
                val pending = OrderDetails(
                    summary = summary,
                    customerId = "9",
                    recipient = "测试收件人",
                    phone = "13800000000",
                    address = "测试地址",
                    paymentDueAt = "2026-11-23T20:05:00",
                    shippingTracking = null,
                    returnDueAt = null,
                    returnTracking = null,
                    cancelReason = null,
                    refundAmount = null,
                )
                binding.showInlineOrder(InlineOrderState(pending, message = null))
                assertEquals("¥61.00", binding.orderDetailTotal.orderFactValue.text.toString())
                assertTrue(binding.orderDetailPaymentDue.root.isVisible)
                assertTrue(binding.orderDetailPrimary.isVisible)
                assertTrue(binding.orderDetailCancel.isVisible)
                assertTrue(binding.orderDetailActions.isVisible)
                assertFalse(binding.orderDetailReturnTracking.root.isVisible)

                val returning = pending.copy(
                    summary = pending.summary.copy(status = "RETURNING"),
                    shippingTracking = "SF000001",
                    returnDueAt = "2026-11-30T20:00:00",
                    returnTracking = "SF000002",
                )
                binding.showInlineOrder(InlineOrderState(returning, message = null))
                assertFalse(binding.orderDetailPaymentDue.root.isVisible)
                assertFalse(binding.orderDetailPrimary.isVisible)
                assertFalse(binding.orderDetailCancel.isVisible)
                assertFalse(binding.orderDetailActions.isVisible)
                assertEquals("SF000002", binding.orderDetailReturnTracking.orderFactValue.text.toString())
                assertTrue(binding.orderDetailReturnTracking.root.isVisible)

                val completed = returning.copy(
                    summary = returning.summary.copy(status = "COMPLETED"),
                    refundAmount = "40.00",
                )
                binding.showInlineOrder(InlineOrderState(completed, message = null))
                assertTrue(binding.orderDetailRefund.root.isVisible)
                assertEquals("¥40.00", binding.orderDetailRefund.orderFactValue.text.toString())
            }
        }
    }
}
