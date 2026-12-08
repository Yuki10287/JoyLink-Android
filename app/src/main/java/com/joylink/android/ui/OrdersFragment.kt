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
import com.joylink.android.data.OrderSummary
import com.joylink.android.data.RentalOrdersRepository
import com.joylink.android.data.normalizeReturnTracking
import com.joylink.android.databinding.DialogOrderReturnBinding
import com.joylink.android.databinding.FragmentOrdersBinding
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class OrdersFragment internal constructor(
    private var confirmedOrder: OrderDetails?,
    private val ordersOverride: RentalOrdersRepository?,
) : Fragment(R.layout.fragment_orders) {
    constructor() : this(null, null)

    private var selectedOrderId: String? = null
    private var selectedCustomerId: String? = null
    private var statusFilter = OrderStatusFilter.ALL
    private var overdueOnly = false
    private var actionDialog: AlertDialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val state = savedInstanceState ?: arguments
        selectedOrderId = state?.getString(ORDER_ID)
        selectedCustomerId = state?.getString(CUSTOMER_ID)
        val savedStatus = state?.getString(STATUS_FILTER)
        statusFilter = OrderStatusFilter.entries.firstOrNull { it.name == savedStatus } ?: OrderStatusFilter.ALL
        overdueOnly = state?.getBoolean(OVERDUE_FILTER) == true
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val binding = FragmentOrdersBinding.bind(view)
        val owner = viewLifecycleOwner
        val activity = requireActivity() as MainActivity
        val orders = ordersOverride ?: activity.rentalOrders
        val list = binding.ordersList
        val shortcuts = binding.ordersShortcuts.statusButtons()
        val history = mapOf(
            OrderStatusFilter.ALL to binding.ordersFilterAll,
            OrderStatusFilter.COMPLETED to binding.ordersFilterCompleted,
            OrderStatusFilter.CANCELLED to binding.ordersFilterCancelled,
        )
        val statusButtons: Map<OrderStatusFilter, View> = shortcuts + history
        lateinit var adapter: OrderAdapter
        var displayedCustomer: String? = null
        var rows = emptyList<OrderSummary>()
        var currentPage = 0
        var hasMore = false
        var loading = false
        var message: Int? = null
        var expanded: InlineOrderState? = null
        var detailRequest: Job? = null
        var listRequest: Job? = null
        var listRequestVersion = 0
        var acknowledgment: Job? = null
        var scrollToOrderId = selectedOrderId

        fun currentSelection(customerId: String, orderId: String): Boolean =
            orders.state.value.customer?.id == customerId && selectedOrderId == orderId

        fun storeSummary(summary: OrderSummary) {
            val index = rows.indexOfFirst { it.id == summary.id }
            if (index < 0 && overdueOnly) return
            rows = if (index < 0) listOf(summary) + rows else rows.toMutableList().apply { set(index, summary) }
        }

        fun clearSelection() {
            actionDialog?.dismiss()
            selectedOrderId = null
            scrollToOrderId = null
            expanded = null
        }

        fun render() {
            if (owner.lifecycle.currentState == Lifecycle.State.DESTROYED) return
            val state = orders.state.value
            val signedIn = state.customer != null
            val working = expanded?.busy == true
            binding.ordersGuest.isVisible = !signedIn
            binding.ordersFilters.isVisible = signedIn
            statusButtons.values.forEach { it.isEnabled = !working }
            shortcuts.forEach { (status, button) -> button.isSelected = statusFilter == status }
            history.forEach { (status, chip) -> chip.isChecked = statusFilter == status }
            binding.ordersFilterOverdue.isChecked = overdueOnly
            binding.ordersFilterOverdue.isEnabled = !working
            list.isVisible = signedIn && displayedCustomer == state.customer?.id
            binding.ordersPendingButton.isVisible = signedIn && state.attempt != null
            binding.ordersPendingButton.isEnabled = !working
            binding.ordersMoreButton.isVisible = signedIn && hasMore
            binding.ordersMoreButton.isEnabled = !loading && !working
            binding.header.orderScreenRefresh.isVisible = signedIn
            binding.header.orderScreenRefresh.isEnabled = !loading && !working
            binding.ordersMessage.showOrderMessage(message.takeIf { signedIn })
            adapter.submitList(rows.map { summary ->
                OrderRow(summary, expanded.takeIf { summary.id == selectedOrderId })
            }) {
                val target = scrollToOrderId ?: return@submitList
                val index = adapter.currentList.indexOfFirst { it.summary.id == target }
                if (index >= 0) {
                    scrollToOrderId = null
                    list.scrollToPosition(index)
                }
            }
        }

        fun fetch(reset: Boolean, scrollToTop: Boolean = false) {
            val customerId = orders.state.value.customer?.id ?: return
            if ((!reset && (loading || !hasMore)) || expanded?.busy == true) return
            val nextPage = if (reset) 1 else currentPage + 1
            val requestedStatus = statusFilter
            val requestedOverdue = overdueOnly
            val version = ++listRequestVersion
            listRequest?.cancel()
            fun requestIsCurrent() = version == listRequestVersion && orders.state.value.customer?.id == customerId
            loading = true
            message = R.string.orders_loading.takeIf { rows.isEmpty() }
            render()
            listRequest = owner.lifecycleScope.launch {
                try {
                    rentalRequest({ if (requestIsCurrent()) message = it }) {
                        val page = orders.listOrders(customerId, nextPage, requestedStatus, requestedOverdue)
                        if (!requestIsCurrent()) return@rentalRequest
                        val selected = expanded?.details?.summary ?: rows.firstOrNull { it.id == selectedOrderId }
                        val incoming = page.orders.filter { requestedStatus.includes(it.status) }
                        rows = if (reset) incoming else (rows + incoming).distinctBy { it.id }
                        if (selected != null && requestedStatus.includes(selected.status)) storeSummary(selected)
                        if (reset && requestedOverdue && selectedOrderId != null && expanded?.busy != true &&
                            rows.none { it.id == selectedOrderId }
                        ) {
                            detailRequest?.cancel()
                            clearSelection()
                        }
                        currentPage = nextPage
                        hasMore = page.hasMore
                        val empty = if (requestedStatus == OrderStatusFilter.ALL && !requestedOverdue) {
                            R.string.orders_empty
                        } else {
                            R.string.orders_filter_empty
                        }
                        message = empty.takeIf { rows.isEmpty() && selectedOrderId == null }
                        if (scrollToTop && selectedOrderId == null) list.scrollToPosition(0)
                    }
                } finally {
                    if (requestIsCurrent()) {
                        loading = false
                        render()
                    }
                }
            }
        }

        fun changeFilter(status: OrderStatusFilter, overdue: Boolean = false) {
            if (expanded?.busy == true || displayedCustomer == null ||
                orders.state.value.customer?.id != displayedCustomer ||
                (status == statusFilter && overdue == overdueOnly)
            ) {
                render()
                return
            }
            detailRequest?.cancel()
            clearSelection()
            statusFilter = status
            overdueOnly = overdue
            rows = emptyList()
            currentPage = 0
            hasMore = false
            fetch(reset = true, scrollToTop = true)
        }

        fun applyDetails(order: OrderDetails, notice: Int? = null, afterAction: Boolean = false) {
            val summary = order.summary
            if (!statusFilter.includes(summary.status)) {
                rows = rows.filterNot { it.id == summary.id }
                clearSelection()
                Snackbar.make(
                    binding.root,
                    getString(R.string.order_updated_status, summary.id, getString(orderStatusLabel(summary.status))),
                    Snackbar.LENGTH_SHORT,
                ).show()
                fetch(reset = true)
                return
            }
            storeSummary(summary)
            expanded = InlineOrderState(order, message = notice)
            if (message == R.string.orders_empty || message == R.string.orders_filter_empty) message = null
            if (overdueOnly && afterAction) fetch(reset = true)
        }

        suspend fun readDetails(customerId: String, orderId: String, actionError: Int? = null) {
            var failure: Int? = null
            rentalRequest({ failure = it }) {
                val order = orders.order(customerId, orderId)
                if (!currentSelection(customerId, orderId)) return@rentalRequest
                val notice = when (actionError) {
                    R.string.order_network_error, R.string.order_response_error, R.string.order_service_error ->
                        R.string.order_action_refreshed
                    else -> actionError
                }
                applyDetails(order, notice, afterAction = actionError != null)
            }
            if (!currentSelection(customerId, orderId)) return
            if (failure != null) {
                expanded = InlineOrderState(
                    details = expanded?.details,
                    message = if (actionError == null) failure else R.string.order_action_refresh_failed,
                    retry = true,
                )
                // The requested order may be absent from the current page.
                if (rows.none { it.id == orderId }) {
                    message = expanded?.message
                    clearSelection()
                }
            }
            render()
        }

        fun loadDetails(orderId: String) {
            val customerId = orders.state.value.customer?.id ?: return
            detailRequest?.cancel()
            expanded = InlineOrderState()
            render()
            detailRequest = owner.lifecycleScope.launch { readDetails(customerId, orderId) }
        }

        fun collapse(): Boolean {
            if (selectedOrderId == null || expanded?.busy == true) return false
            detailRequest?.cancel()
            clearSelection()
            render()
            return true
        }

        fun toggle(orderId: String) {
            val customerId = displayedCustomer ?: return
            if (orders.state.value.customer?.id != customerId || expanded?.busy == true) return
            if (selectedOrderId == orderId) {
                collapse()
                return
            }
            actionDialog?.dismiss()
            selectedOrderId = orderId
            selectedCustomerId = customerId
            scrollToOrderId = null
            loadDetails(orderId)
        }

        fun handleAction(orderId: String, action: OrderAction) {
            val orderState = expanded ?: return
            val order = orderState.details ?: return
            val customerId = order.customerId
            if (!currentSelection(customerId, orderId) || orderState.busy || orderState.retry ||
                !action.isAvailable(order.summary.status)
            ) return
            confirmAction(action, order) { tracking ->
                if (!currentSelection(customerId, orderId) || expanded !== orderState) return@confirmAction
                expanded = orderState.copy(message = R.string.order_action_working, busy = true)
                render()
                detailRequest = owner.lifecycleScope.launch {
                    var failure: Int? = null
                    rentalRequest({ failure = it }) {
                        val updated = orders.updateOrder(customerId, orderId, action, tracking)
                        if (!currentSelection(customerId, orderId)) return@rentalRequest
                        applyDetails(updated, afterAction = true)
                    }
                    if (!currentSelection(customerId, orderId)) return@launch
                    if (failure != null) readDetails(customerId, orderId, failure)
                    else render()
                }
            }
        }

        fun acknowledgeShownOrder(order: OrderDetails) {
            val id = order.summary.id
            if (!currentSelection(order.customerId, id) || acknowledgment?.isActive == true ||
                orders.state.value.attempt?.orderId != id
            ) return
            acknowledgment = owner.lifecycleScope.launch {
                rentalRequest({ error ->
                    if (currentSelection(order.customerId, id)) {
                        expanded = expanded?.copy(message = error, retry = true)
                        render()
                    }
                }) { orders.acknowledgeOrder(order.customerId, id) }
            }
        }

        adapter = OrderAdapter(
            onToggle = ::toggle,
            onAction = ::handleAction,
            onRetry = { if (it == selectedOrderId && expanded?.busy != true) loadDetails(it) },
            onDetailsShown = ::acknowledgeShownOrder,
        )
        list.layoutManager = LinearLayoutManager(requireContext())
        list.itemAnimator = null
        list.adapter = adapter
        val blankTap = GestureDetector(requireContext(), object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapUp(event: MotionEvent): Boolean =
                list.findChildViewUnder(event.x, event.y) == null && collapse()
        })
        list.addOnItemTouchListener(object : RecyclerView.SimpleOnItemTouchListener() {
            override fun onInterceptTouchEvent(view: RecyclerView, event: MotionEvent): Boolean =
                blankTap.onTouchEvent(event)
        })

        binding.header.orderScreenTitle.setText(R.string.orders_title)
        binding.header.orderBack.setOnClickListener { parentFragmentManager.popBackStack() }
        statusButtons.forEach { (status, button) ->
            button.setOnClickListener { changeFilter(status) }
        }
        binding.ordersFilterOverdue.setOnClickListener {
            changeFilter(statusFilter, overdue = binding.ordersFilterOverdue.isChecked)
        }
        binding.header.orderScreenRefresh.setOnClickListener {
            fetch(reset = true, scrollToTop = true)
            selectedOrderId?.let(::loadDetails)
        }
        binding.ordersLogin.setOnClickListener { activity.openLogin() }
        binding.ordersPendingButton.setOnClickListener { activity.openPendingCheckout() }
        binding.ordersMoreButton.setOnClickListener { fetch(reset = false) }

        owner.lifecycleScope.launch {
            owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                orders.state.collect { state ->
                    val customerId = state.customer?.id
                    if (customerId != displayedCustomer) {
                        displayedCustomer = customerId
                        detailRequest?.cancel()
                        listRequestVersion++
                        listRequest?.cancel()
                        actionDialog?.dismiss()
                        rows = emptyList()
                        expanded = null
                        currentPage = 0
                        hasMore = false
                        loading = false
                        message = null
                        if (selectedCustomerId != null && selectedCustomerId != customerId) {
                            clearSelection()
                            selectedCustomerId = null
                            statusFilter = OrderStatusFilter.ALL
                            overdueOnly = false
                        }
                        if (customerId != null) {
                            selectedCustomerId = customerId
                            val selected = selectedOrderId
                            val created = confirmedOrder?.takeIf { it.customerId == customerId && it.summary.id == selected }
                            confirmedOrder = null
                            if (created != null) {
                                storeSummary(created.summary)
                                expanded = InlineOrderState(created, message = null)
                            } else if (selected != null) {
                                loadDetails(selected)
                            }
                            fetch(reset = true)
                        }
                    }
                    render()
                }
            }
        }
        render()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(ORDER_ID, selectedOrderId)
        outState.putString(CUSTOMER_ID, selectedCustomerId)
        outState.putString(STATUS_FILTER, statusFilter.name)
        outState.putBoolean(OVERDUE_FILTER, overdueOnly)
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
            .setNegativeButton(R.string.order_action_back, null)
        val input = if (action == OrderAction.RETURN) DialogOrderReturnBinding.inflate(layoutInflater) else null
        if (input == null) {
            builder.setPositiveButton(orderActionLabel(action)) { _, _ -> submit(null) }
        } else {
            builder.setView(input.root).setPositiveButton(orderActionLabel(action), null)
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
