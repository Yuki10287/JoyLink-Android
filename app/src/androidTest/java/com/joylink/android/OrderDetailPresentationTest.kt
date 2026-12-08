package com.joylink.android

import androidx.core.view.isVisible
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.joylink.android.data.OrderDetails
import com.joylink.android.data.OrderGame
import com.joylink.android.data.OrderSummary
import com.joylink.android.databinding.FragmentOrderDetailBinding
import com.joylink.android.ui.MainActivity
import com.joylink.android.ui.OrderDetailFragment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OrderDetailPresentationTest {
    @Test
    fun groupsFeesAndShowsTheDeadlineAndActionsForTheCurrentStatus() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { it.openOrder("72") }
            waitForUi("订单详情已打开") { it.findViewById<android.view.View>(R.id.order_detail_retry)?.isShown == true }
            scenario.onActivity { activity ->
                val fragment = activity.supportFragmentManager.findFragmentById(R.id.fragment_container)
                    as OrderDetailFragment
                val binding = FragmentOrderDetailBinding.bind(fragment.requireView())
                val pending = OrderDetails(
                    summary = OrderSummary(
                        id = "72",
                        status = "PENDING_PAYMENT",
                        games = listOf(OrderGame("1", "测试卡带", null)),
                        days = 7,
                        rent = "21.00",
                        deposit = "40.00",
                        total = "61.00",
                        createdAt = "2026-11-23T20:00:00",
                    ),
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
                fragment.showOrder(binding, pending)
                assertEquals("待支付", binding.orderDetailStatus.text.toString())
                assertEquals("¥61.00", binding.orderDetailTotal.orderFactValue.text.toString())
                assertTrue(binding.orderDetailPaymentDue.root.isVisible)
                assertTrue(binding.orderDetailPrimary.isVisible)
                assertTrue(binding.orderDetailCancel.isVisible)
                assertTrue(binding.screenActions.isVisible)
                assertFalse(binding.orderDetailReturnTracking.root.isVisible)

                val returning = pending.copy(
                    summary = pending.summary.copy(status = "RETURNING"),
                    shippingTracking = "SF000001",
                    returnDueAt = "2026-11-30T20:00:00",
                    returnTracking = "SF000002",
                )
                fragment.showOrder(binding, returning)
                assertEquals("归还中", binding.orderDetailStatus.text.toString())
                assertFalse(binding.orderDetailPaymentDue.root.isVisible)
                assertFalse(binding.orderDetailPrimary.isVisible)
                assertFalse(binding.orderDetailCancel.isVisible)
                assertFalse(binding.screenActions.isVisible)
                assertEquals("SF000002", binding.orderDetailReturnTracking.orderFactValue.text.toString())
                assertTrue(binding.orderDetailReturnTracking.root.isVisible)

                val completed = returning.copy(
                    summary = returning.summary.copy(status = "COMPLETED"),
                    refundAmount = "40.00",
                )
                fragment.showOrder(binding, completed)
                assertEquals("已完成", binding.orderDetailStatus.text.toString())
                assertTrue(binding.orderDetailRefund.root.isVisible)
                assertEquals("¥40.00", binding.orderDetailRefund.orderFactValue.text.toString())
            }
        }
    }
}
