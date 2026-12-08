package com.joylink.android.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.joylink.android.R
import com.joylink.android.data.OrderAction
import com.joylink.android.data.OrderDetails
import com.joylink.android.data.OrderStatusFilter
import com.joylink.android.data.OrderSummary
import com.joylink.android.data.RentalAccountState
import com.joylink.android.data.RentalOrdersRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal data class ReturnTrackingDraft(
    val customerId: String,
    val orderId: String,
    val tracking: String,
    val dialogOpen: Boolean,
)

internal data class OrdersUiState(
    val account: RentalAccountState,
    val rows: List<OrderRow>,
    val selectedOrderId: String?,
    val displayedCustomer: String?,
    val statusFilter: OrderStatusFilter,
    val overdueOnly: Boolean,
    val loading: Boolean,
    val hasMore: Boolean,
    val message: Int?,
    val working: Boolean,
    val scrollToOrderId: String?,
    val scrollToTop: Boolean,
    val statusNotice: OrderSummary?,
    val returnDraft: ReturnTrackingDraft?,
)

internal class OrdersViewModel(
    private val orders: RentalOrdersRepository,
    private val saved: SavedStateHandle,
    private var confirmedOrder: OrderDetails? = null,
) : ViewModel() {
    private var selectedOrderId: String?
        get() = saved["orderId"]
        set(value) { saved["orderId"] = value }
    private var selectedCustomerId: String?
        get() = saved["orderCustomerId"]
        set(value) { saved["orderCustomerId"] = value }
    private var statusFilter: OrderStatusFilter
        get() = OrderStatusFilter.entries.firstOrNull { it.name == saved.get<String>("orderStatusFilter") } ?: OrderStatusFilter.ALL
        set(value) { saved["orderStatusFilter"] = value.name }
    private var overdueOnly: Boolean
        get() = saved["orderOverdueFilter"] ?: false
        set(value) { saved["orderOverdueFilter"] = value }
    private var displayedCustomer: String? = null
    private var returnDraft: ReturnTrackingDraft?
        get() {
            val customer = saved.get<String>("returnDraftCustomer") ?: return null
            val order = saved.get<String>("returnDraftOrder") ?: return null
            return ReturnTrackingDraft(customer, order, saved["returnDraftTracking"] ?: "", saved["returnDialogOpen"] ?: false)
        }
        set(value) {
            saved["returnDraftCustomer"] = value?.customerId
            saved["returnDraftOrder"] = value?.orderId
            saved["returnDraftTracking"] = value?.tracking
            saved["returnDialogOpen"] = value?.dialogOpen
        }
    private var rows = emptyList<OrderSummary>()
    private var currentPage = 0
    private var hasMore = false
    private var loading = false
    private var message: Int? = null
    private var expanded: InlineOrderState? = null
    private var detailRequest: Job? = null
    private var listRequest: Job? = null
    private var listRequestVersion = 0
    private var acknowledgment: Job? = null
    private var scrollToOrderId = selectedOrderId
    private var scrollToTopPending = false
    private var statusNotice: OrderSummary? = null
    private fun snapshot() = OrdersUiState(
        orders.state.value, rows.map { OrderRow(it, expanded.takeIf { _ -> it.id == selectedOrderId }) },
        selectedOrderId, displayedCustomer, statusFilter, overdueOnly, loading, hasMore, message,
        expanded?.busy == true, scrollToOrderId, scrollToTopPending, statusNotice,
        returnDraft?.takeIf { it.customerId == orders.state.value.customer?.id && it.orderId == selectedOrderId },
    )
    private val mutableState = MutableStateFlow(snapshot())
    val state = mutableState.asStateFlow()
    private fun publish() { mutableState.value = snapshot() }

    init {
        viewModelScope.launch {
            orders.state.collect { state ->
                val customerId = state.customer?.id
                if (customerId != displayedCustomer) {
                    displayedCustomer = customerId
                    detailRequest?.cancel()
                    listRequestVersion++
                    listRequest?.cancel()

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
                publish()
            }
        }
    }

    private fun currentSelection(customerId: String, orderId: String): Boolean =
        orders.state.value.customer?.id == customerId && selectedOrderId == orderId

    private fun storeSummary(summary: OrderSummary) {
        val index = rows.indexOfFirst { it.id == summary.id }
        if (index < 0 && overdueOnly) return
        rows = if (index < 0) listOf(summary) + rows else rows.toMutableList().apply { set(index, summary) }
    }

    private fun clearSelection() {
        returnDraft = null
        selectedOrderId = null
        scrollToOrderId = null
        expanded = null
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
        publish()
        listRequest = viewModelScope.launch {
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
                    if (scrollToTop && selectedOrderId == null) scrollToTopPending = true
                }
            } finally {
                if (requestIsCurrent()) {
                    loading = false
                    publish()
                }
            }
        }
    }

    fun changeFilter(status: OrderStatusFilter, overdue: Boolean = false) {
        if (expanded?.busy == true || displayedCustomer == null ||
            orders.state.value.customer?.id != displayedCustomer ||
            (status == statusFilter && overdue == overdueOnly)
        ) {
            publish()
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

    private fun applyDetails(order: OrderDetails, notice: Int? = null, afterAction: Boolean = false) {
        val summary = order.summary
        if (returnDraft?.orderId == summary.id && !OrderAction.RETURN.isAvailable(summary.status)) returnDraft = null
        if (!statusFilter.includes(summary.status)) {
            rows = rows.filterNot { it.id == summary.id }
            clearSelection()
            statusNotice = summary
            fetch(reset = true)
            return
        }
        storeSummary(summary)
        expanded = InlineOrderState(order, message = notice)
        if (message == R.string.orders_empty || message == R.string.orders_filter_empty) message = null
        if (overdueOnly && afterAction) fetch(reset = true)
    }

    private suspend fun readDetails(customerId: String, orderId: String, actionError: Int? = null) {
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
        publish()
    }

    private fun loadDetails(orderId: String) {
        val customerId = orders.state.value.customer?.id ?: return
        detailRequest?.cancel()
        expanded = InlineOrderState()
        publish()
        detailRequest = viewModelScope.launch { readDetails(customerId, orderId) }
    }

    fun collapse(): Boolean {
        if (selectedOrderId == null || expanded?.busy == true) return false
        detailRequest?.cancel()
        clearSelection()
        publish()
        return true
    }

    fun toggle(orderId: String) {
        val customerId = displayedCustomer ?: return
        if (orders.state.value.customer?.id != customerId || expanded?.busy == true) return
        if (selectedOrderId == orderId) {
            collapse()
            return
        }
        returnDraft = null
        selectedOrderId = orderId
        selectedCustomerId = customerId
        scrollToOrderId = null
        loadDetails(orderId)
    }

    fun openReturnDialog(order: OrderDetails) {
        val current = expanded ?: return
        if (current.details != order || current.busy || current.retry ||
            !currentSelection(order.customerId, order.summary.id) || !OrderAction.RETURN.isAvailable(order.summary.status)
        ) return
        val previous = returnDraft?.takeIf { it.customerId == order.customerId && it.orderId == order.summary.id }
        returnDraft = ReturnTrackingDraft(order.customerId, order.summary.id, previous?.tracking.orEmpty(), dialogOpen = true)
        publish()
    }

    fun editReturnTracking(customerId: String, orderId: String, tracking: String) {
        val draft = returnDraft ?: return
        if (!currentSelection(customerId, orderId) || draft.customerId != customerId || draft.orderId != orderId || !draft.dialogOpen) return
        returnDraft = draft.copy(tracking = tracking)
        publish()
    }

    fun cancelReturnDialog(customerId: String, orderId: String) {
        val draft = returnDraft ?: return
        if (draft.customerId != customerId || draft.orderId != orderId) return
        returnDraft = null
        publish()
    }

    fun performAction(orderId: String, action: OrderAction, expected: OrderDetails, tracking: String?) {
        val orderState = expanded ?: return
        val order = orderState.details ?: return
        val customerId = order.customerId
        if (order != expected || !currentSelection(customerId, orderId) || orderState.busy || orderState.retry ||
            !action.isAvailable(order.summary.status)
        ) return
        if (action == OrderAction.RETURN) returnDraft = returnDraft?.copy(dialogOpen = false)
        expanded = orderState.copy(message = R.string.order_action_working, busy = true)
        publish()
        detailRequest = viewModelScope.launch {
            var failure: Int? = null
            rentalRequest({ failure = it }) {
                val updated = orders.updateOrder(customerId, orderId, action, tracking)
                if (!currentSelection(customerId, orderId)) return@rentalRequest
                applyDetails(updated, afterAction = true)
            }
            if (!currentSelection(customerId, orderId)) return@launch
            if (failure != null) readDetails(customerId, orderId, failure)
            else publish()
        }
    }

    fun acknowledgeShownOrder(order: OrderDetails) {
        val id = order.summary.id
        if (!currentSelection(order.customerId, id) || acknowledgment?.isActive == true ||
            orders.state.value.attempt?.orderId != id
        ) return
        acknowledgment = viewModelScope.launch {
            rentalRequest({ error ->
                if (currentSelection(order.customerId, id)) {
                    expanded = expanded?.copy(message = error, retry = true)
                    publish()
                }
            }) { orders.acknowledgeOrder(order.customerId, id) }
        }
    }


    fun refresh() {
        if (expanded?.busy == true) return
        fetch(reset = true, scrollToTop = true)
        selectedOrderId?.let(::loadDetails)
    }

    fun retry(orderId: String) {
        if (orderId == selectedOrderId && expanded?.busy != true) loadDetails(orderId)
    }

    fun scrollHandled(orderId: String?) {
        if (orderId == scrollToOrderId) scrollToOrderId = null
        scrollToTopPending = false
        publish()
    }

    fun noticeHandled() { statusNotice = null; publish() }
}
