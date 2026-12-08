package com.joylink.android.ui

import android.os.Bundle
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import androidx.appcompat.app.AlertDialog
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.joylink.android.R
import com.joylink.android.data.OrderAction
import com.joylink.android.data.OrderDetails
import com.joylink.android.data.OrderStatusFilter
import com.joylink.android.data.RentalOrdersRepository
import com.joylink.android.data.normalizeReturnTracking
import com.joylink.android.databinding.DialogOrderReturnBinding
import com.joylink.android.databinding.FragmentOrdersBinding
import kotlinx.coroutines.launch

class OrdersFragment internal constructor(
    private val confirmedOrder: OrderDetails?,
    private val ordersOverride: RentalOrdersRepository?,
) : Fragment(R.layout.fragment_orders) {
    constructor() : this(null, null)
    private val model: OrdersViewModel by viewModels {
        rentalViewModelFactory { app, saved -> OrdersViewModel(ordersOverride ?: app.rentalOrders, saved, confirmedOrder) }
    }
    private var actionDialog: AlertDialog? = null
    private var dialogAction: OrderAction? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val binding = FragmentOrdersBinding.bind(view)
        val activity = requireActivity() as MainActivity
        val list = binding.ordersList
        val shortcuts = binding.ordersShortcuts.statusButtons()
        val history = mapOf(
            OrderStatusFilter.ALL to binding.ordersFilterAll,
            OrderStatusFilter.COMPLETED to binding.ordersFilterCompleted,
            OrderStatusFilter.CANCELLED to binding.ordersFilterCancelled,
        )
        val statusButtons: Map<OrderStatusFilter, View> = shortcuts + history
        val adapter = OrderAdapter(
            onToggle = model::toggle,
            onAction = { id, action ->
                val selected = model.state.value.rows.firstOrNull { it.summary.id == id }?.expanded
                val order = selected?.details
                if (order != null && !selected.busy && !selected.retry && action.isAvailable(order.summary.status)) {
                    if (action == OrderAction.RETURN) model.openReturnDialog(order)
                    else confirmAction(action, order) { tracking -> model.performAction(id, action, order, tracking) }
                }
            },
            onRetry = model::retry,
            onDetailsShown = model::acknowledgeShownOrder,
        )
        list.layoutManager = LinearLayoutManager(requireContext())
        list.itemAnimator = null
        list.adapter = adapter
        val blankTap = GestureDetector(requireContext(), object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapUp(event: MotionEvent): Boolean =
                list.findChildViewUnder(event.x, event.y) == null && model.collapse()
        })
        list.addOnItemTouchListener(object : RecyclerView.SimpleOnItemTouchListener() {
            override fun onInterceptTouchEvent(view: RecyclerView, event: MotionEvent): Boolean = blankTap.onTouchEvent(event)
        })
        binding.header.orderScreenTitle.setText(R.string.orders_title)
        binding.header.orderBack.setOnClickListener { parentFragmentManager.popBackStack() }
        statusButtons.forEach { (status, button) -> button.setOnClickListener { model.changeFilter(status) } }
        binding.ordersFilterOverdue.setOnClickListener {
            model.changeFilter(model.state.value.statusFilter, binding.ordersFilterOverdue.isChecked)
        }
        binding.header.orderScreenRefresh.setOnClickListener { model.refresh() }
        binding.ordersLogin.setOnClickListener { activity.openLogin() }
        binding.ordersPendingButton.setOnClickListener { activity.openPendingCheckout() }
        binding.ordersMoreButton.setOnClickListener { model.fetch(reset = false) }
        var dialogSelection: Pair<String?, String?>? = null
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.state.collect { state ->
                    val signedIn = state.account.customer != null
                    val selection = state.displayedCustomer to state.selectedOrderId
                    if (dialogSelection != selection) actionDialog?.dismiss()
                    dialogSelection = selection
                    val draft = state.returnDraft?.takeIf { it.dialogOpen }
                    if (dialogAction == OrderAction.RETURN && draft == null) actionDialog?.dismiss()
                    if (draft != null && actionDialog == null) {
                        val selected = state.rows.firstOrNull { it.summary.id == draft.orderId }?.expanded
                        val order = selected?.details
                        if (order != null && !selected.busy && !selected.retry && OrderAction.RETURN.isAvailable(order.summary.status)) {
                            confirmAction(OrderAction.RETURN, order) { tracking ->
                                model.performAction(draft.orderId, OrderAction.RETURN, order, tracking)
                            }
                        }
                    }
                    binding.ordersGuest.isVisible = !signedIn
                    binding.ordersFilters.isVisible = signedIn
                    statusButtons.values.forEach { it.isEnabled = !state.working }
                    shortcuts.forEach { (status, button) -> button.isSelected = state.statusFilter == status }
                    history.forEach { (status, chip) -> chip.isChecked = state.statusFilter == status }
                    binding.ordersFilterOverdue.isChecked = state.overdueOnly
                    binding.ordersFilterOverdue.isEnabled = !state.working
                    list.isVisible = signedIn && state.displayedCustomer == state.account.customer?.id
                    binding.ordersPendingButton.isVisible = signedIn && state.account.attempt != null
                    binding.ordersPendingButton.isEnabled = !state.working
                    binding.ordersMoreButton.isVisible = signedIn && state.hasMore
                    binding.ordersMoreButton.isEnabled = !state.loading && !state.working
                    binding.header.orderScreenRefresh.isVisible = signedIn
                    binding.header.orderScreenRefresh.isEnabled = !state.loading && !state.working
                    binding.ordersMessage.showOrderMessage(state.message.takeIf { signedIn })
                    adapter.submitList(state.rows) {
                        val latest = model.state.value
                        val target = latest.scrollToOrderId
                        val index = adapter.currentList.indexOfFirst { it.summary.id == target }
                        if (target != null && index >= 0) {
                            list.scrollToPosition(index)
                            model.scrollHandled(target)
                        } else if (latest.scrollToTop) {
                            list.scrollToPosition(0)
                            model.scrollHandled(null)
                        }
                    }
                    state.statusNotice?.let { order ->
                        Snackbar.make(binding.root,
                            getString(R.string.order_updated_status, order.id, getString(orderStatusLabel(order.status))),
                            Snackbar.LENGTH_SHORT).show()
                        model.noticeHandled()
                    }
                }
            }
        }
    }

    override fun onDestroyView() {
        actionDialog?.dismiss()
        view?.findViewById<RecyclerView>(R.id.orders_list)?.adapter = null
        super.onDestroyView()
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
            .setTitle(orderActionLabel(action))
            .setMessage(message)
            .setNegativeButton(R.string.order_action_back) { _, _ ->
                if (action == OrderAction.RETURN) model.cancelReturnDialog(order.customerId, order.summary.id)
            }
        val input = if (action == OrderAction.RETURN) DialogOrderReturnBinding.inflate(layoutInflater) else null
        if (input == null) {
            builder.setPositiveButton(orderActionLabel(action)) { _, _ -> submit(null) }
        } else {
            builder.setView(input.root).setPositiveButton(orderActionLabel(action), null)
        }
        val dialog = builder.create()
        actionDialog = dialog
        dialogAction = action
        dialog.setOnCancelListener {
            if (action == OrderAction.RETURN) model.cancelReturnDialog(order.customerId, order.summary.id)
        }
        // Dismissing a window during view destruction must not erase the saved draft.
        dialog.setOnDismissListener { if (actionDialog === dialog) { actionDialog = null; dialogAction = null } }
        dialog.show()
        if (input != null) {
            input.returnTrackingInput.setText(model.state.value.returnDraft?.tracking.orEmpty())
            input.returnTrackingInput.setSelection(input.returnTrackingInput.text?.length ?: 0)
            input.returnTrackingInput.doAfterTextChanged {
                input.returnTrackingLayout.error = null
                model.editReturnTracking(order.customerId, order.summary.id, it.toString())
            }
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

    internal companion object {
        private const val ORDER_ID = "orderId"
        private const val CUSTOMER_ID = "orderCustomerId"
        private const val STATUS_FILTER = "orderStatusFilter"
        private const val OVERDUE_FILTER = "orderOverdueFilter"

        fun show(
            orderId: String?,
            confirmed: OrderDetails?,
            orders: RentalOrdersRepository?,
            status: OrderStatusFilter = OrderStatusFilter.ALL,
        ) =
            OrdersFragment(confirmed, orders).apply {
                arguments = bundleOf(
                    ORDER_ID to orderId,
                    CUSTOMER_ID to (confirmed?.customerId ?: orders?.state?.value?.customer?.id),
                    STATUS_FILTER to status.name,
                )
            }
    }
}
