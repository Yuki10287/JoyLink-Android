package com.joylink.android.ui

import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AlertDialog
import androidx.core.os.bundleOf
import androidx.core.view.doOnPreDraw
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.joylink.android.R
import com.joylink.android.data.OrderAction
import com.joylink.android.data.OrderDetails
import com.joylink.android.data.normalizeReturnTracking
import com.joylink.android.databinding.DialogOrderReturnBinding
import com.joylink.android.databinding.FragmentOrderDetailBinding
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class OrderDetailFragment : Fragment(R.layout.fragment_order_detail) {
    private var actionDialog: AlertDialog? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val binding = FragmentOrderDetailBinding.bind(view)
        val activity = requireActivity() as MainActivity
        val orders = activity.rentalOrders
        val scope = viewLifecycleOwner.lifecycleScope
        val orderId = requireNotNull(requireArguments().getString(ORDER_ID))
        var displayedOrder: OrderDetails? = null
        var request: Job? = null
        binding.header.orderScreenTitle.setText(R.string.order_details_title)
        binding.header.orderBack.setOnClickListener { parentFragmentManager.popBackStack() }

        suspend fun load(customerId: String, actionError: Int? = null) {
            displayedOrder = null
            binding.orderDetailContent.isVisible = false
            binding.screenActions.isVisible = false
            binding.header.orderScreenRefresh.isVisible = false
            binding.orderDetailMessage.showOrderMessage(R.string.orders_loading)
            binding.orderDetailRetry.isVisible = false
            rentalRequest({ error ->
                if (orders.state.value.customer?.id == customerId) {
                    val message = if (actionError == null) error else R.string.order_action_refresh_failed
                    binding.orderDetailMessage.showOrderMessage(message)
                    binding.orderDetailRetry.setText(R.string.orders_refresh)
                    binding.orderDetailRetry.isVisible = true
                }
            }) {
                val order = orders.order(customerId, orderId)
                if (orders.state.value.customer?.id != customerId) return@rentalRequest
                displayedOrder = order
                val message = when (actionError) {
                    R.string.order_network_error, R.string.order_response_error, R.string.order_service_error ->
                        R.string.order_action_refreshed
                    else -> actionError
                }
                showOrder(binding, order, message)
                if (orders.state.value.attempt?.orderId == orderId) {
                    binding.orderDetailContent.doOnPreDraw {
                        scope.launch {
                            rentalRequest(binding.orderDetailMessage::showOrderMessage) {
                                orders.acknowledgeOrder(customerId, orderId)
                            }
                        }
                    }
                }
            }
        }

        fun confirm(action: OrderAction) {
            val order = displayedOrder ?: return
            if (!action.isAvailable(order.summary.status) || request?.isActive == true) return
            confirmAction(action, order) { tracking ->
                val customerId = order.customerId
                if (displayedOrder !== order || orders.state.value.customer?.id != customerId) return@confirmAction
                binding.orderDetailPrimary.isEnabled = false
                binding.orderDetailCancel.isEnabled = false
                binding.header.orderScreenRefresh.isEnabled = false
                binding.orderDetailMessage.showOrderMessage(R.string.order_action_working)
                request = scope.launch {
                    var actionError: Int? = null
                    rentalRequest({ actionError = it }) {
                        val updated = orders.updateOrder(customerId, orderId, action, tracking)
                        if (orders.state.value.customer?.id != customerId) return@rentalRequest
                        displayedOrder = updated
                        showOrder(binding, updated)
                    }
                    val failure = actionError
                    if (failure != null && orders.state.value.customer?.id == customerId) load(customerId, failure)
                }
            }
        }

        binding.orderDetailPrimary.setOnClickListener {
            displayedOrder?.let { primaryAction(it.summary.status) }?.let(::confirm)
        }
        binding.orderDetailCancel.setOnClickListener { confirm(OrderAction.CANCEL) }
        binding.header.orderScreenRefresh.setOnClickListener {
            val customerId = orders.state.value.customer?.id ?: return@setOnClickListener
            if (request?.isActive != true) request = scope.launch { load(customerId) }
        }
        binding.orderDetailRetry.setOnClickListener {
            val customer = orders.state.value.customer
            if (customer == null) activity.openLogin()
            else if (request?.isActive != true) request = scope.launch { load(customer.id) }
        }
        scope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                orders.state.map { it.customer?.id }.distinctUntilChanged().collect { id ->
                    request?.cancel()
                    actionDialog?.dismiss()
                    if (id == null) {
                        displayedOrder = null
                        binding.orderDetailContent.isVisible = false
                        binding.screenActions.isVisible = false
                        binding.header.orderScreenRefresh.isVisible = false
                        binding.orderDetailMessage.showOrderMessage(R.string.account_required)
                        binding.orderDetailRetry.setText(R.string.account_login)
                        binding.orderDetailRetry.isVisible = true
                    } else {
                        request = scope.launch { load(id) }
                    }
                }
            }
        }
    }

    override fun onDestroyView() {
        actionDialog?.dismiss()
        super.onDestroyView()
    }

    internal fun showOrder(binding: FragmentOrderDetailBinding, order: OrderDetails, message: Int? = null) {
        val summary = order.summary
        binding.orderDetailStatus.showOrderStatus(summary.status)
        binding.orderDetailNumber.text = getString(R.string.order_meta, summary.id, orderTime(summary.createdAt))
        binding.orderDetailGames.text = summary.games.joinToString("、") { it.name }
        binding.orderDetailDays.text = getString(R.string.checkout_days, summary.days)
        val first = summary.games.firstOrNull()
        binding.orderDetailCover.showCover(first?.id, first?.coverUrl)
        binding.orderDetailRent.showFact(R.string.order_label_rent, currency(summary.rent))
        binding.orderDetailDeposit.showFact(R.string.order_label_deposit, currency(summary.deposit))
        binding.orderDetailTotal.showFact(R.string.order_label_total, currency(summary.total))
        binding.orderDetailTotal.orderFactValue.setTextAppearance(R.style.Text_JoyLink_Price)
        binding.orderDetailRefund.showFact(R.string.order_label_refund, order.refundAmount?.let(::currency))
        binding.orderDetailDelivery.text = getString(R.string.order_delivery_address, order.recipient, order.phone, order.address)
        val paymentDue = order.paymentDueAt.takeIf { summary.status == "PENDING_PAYMENT" }
        binding.orderDetailPaymentDue.showFact(R.string.order_label_payment_due, paymentDue?.let(::deadline))
        binding.orderDetailShipped.showFact(R.string.order_label_shipment, order.shippingTracking)
        binding.orderDetailReturnDue.showFact(R.string.order_label_return_due, order.returnDueAt?.let(::deadline))
        binding.orderDetailReturnTracking.showFact(R.string.order_label_return_tracking, order.returnTracking)
        val primary = primaryAction(summary.status)
        val canCancel = OrderAction.CANCEL.isAvailable(summary.status)
        binding.orderDetailPrimary.isVisible = primary != null
        binding.orderDetailPrimary.isEnabled = true
        if (primary != null) binding.orderDetailPrimary.setText(actionLabel(primary))
        binding.orderDetailCancel.isVisible = canCancel
        binding.orderDetailCancel.isEnabled = true
        binding.screenActions.isVisible = primary != null || canCancel
        binding.header.orderScreenRefresh.isVisible = true
        binding.header.orderScreenRefresh.isEnabled = true
        binding.orderDetailMessage.showOrderMessage(
            message ?: R.string.order_payment_expired.takeIf { order.cancelReason == "PAYMENT_TIMEOUT" },
        )
        binding.orderDetailContent.isVisible = true
    }

    private fun currency(value: String) = getString(R.string.rental_currency, value)

    private fun deadline(value: String) = getString(R.string.order_deadline, orderTime(value))

    private fun primaryAction(status: String) = OrderAction.entries.firstOrNull {
        it != OrderAction.CANCEL && it.isAvailable(status)
    }

    private fun confirmAction(action: OrderAction, order: OrderDetails, submit: (String?) -> Unit) {
        if (actionDialog?.isShowing == true) return
        val message = when (action) {
            OrderAction.PAY -> getString(R.string.order_confirm_payment, order.summary.total)
            OrderAction.CANCEL -> getString(
                if (order.summary.status == "PENDING_SHIPMENT") R.string.order_confirm_cancel_paid
                else R.string.order_confirm_cancel,
            )
            OrderAction.RECEIVE -> getString(R.string.order_confirm_receipt)
            OrderAction.RETURN -> getString(R.string.order_confirm_return)
        }
        val builder = MaterialAlertDialogBuilder(requireContext())
            .setTitle(actionLabel(action))
            .setMessage(message)
            .setNegativeButton(R.string.order_action_back, null)
        val input = if (action == OrderAction.RETURN) DialogOrderReturnBinding.inflate(layoutInflater) else null
        if (input == null) {
            builder.setPositiveButton(actionLabel(action)) { _, _ -> submit(null) }
        } else {
            builder.setView(input.root).setPositiveButton(actionLabel(action), null)
        }
        val dialog = builder.create()
        actionDialog = dialog
        dialog.setOnDismissListener { actionDialog = null }
        dialog.show()
        if (input != null) {
            input.returnTrackingInput.doAfterTextChanged { input.returnTrackingLayout.error = null }
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val tracking = normalizeReturnTracking(input.returnTrackingInput.text.toString())
                if (tracking == null) {
                    input.returnTrackingLayout.error = getString(R.string.order_return_tracking_invalid)
                } else {
                    dialog.dismiss()
                    submit(tracking)
                }
            }
        }
    }

    private fun actionLabel(action: OrderAction) = when (action) {
        OrderAction.PAY -> R.string.order_action_pay
        OrderAction.CANCEL -> R.string.order_action_cancel
        OrderAction.RECEIVE -> R.string.order_action_receive
        OrderAction.RETURN -> R.string.order_action_return
    }

    internal companion object {
        private const val ORDER_ID = "orderId"

        fun show(orderId: String) = OrderDetailFragment().apply {
            arguments = bundleOf(ORDER_ID to orderId)
        }
    }
}
