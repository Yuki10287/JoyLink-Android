package com.joylink.android.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.joylink.android.data.CheckoutRequest
import com.joylink.android.data.Game
import com.joylink.android.data.OrderDetails
import com.joylink.android.data.OrderGame
import com.joylink.android.data.RentalAccountState
import com.joylink.android.data.RentalEstimate
import com.joylink.android.data.RentalOrdersRepository
import com.joylink.android.data.ShippingAddress
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal data class CheckoutUiState(
    val account: RentalAccountState,
    val hasGames: Boolean,
    val games: List<OrderGame>,
    val days: Int,
    val gamesExpanded: Boolean,
    val addresses: List<ShippingAddress>?,
    val selectedAddressId: String?,
    val readingAddresses: Boolean,
    val submitting: Boolean,
    val message: Int?,
    val total: String?,
    val rent: String?,
    val deposit: String?,
    val completedOrder: OrderDetails?,
)

internal class CheckoutViewModel(
    private val orders: RentalOrdersRepository,
    private val saved: SavedStateHandle,
    catalogueFlow: Flow<List<Game>>,
    private val untitled: (String) -> String,
) : ViewModel() {
    // Keep the dependency used by this checkout when navigating after Activity recreation.
    internal val navigationOrders get() = orders
    private val gameIds = saved.get<ArrayList<String>>("checkoutGameIds") ?: listOfNotNull(saved.get<String>("checkoutGameId"))
    private val cartEntryKeys = saved.get<ArrayList<String>>("checkoutCartEntryKeys").orEmpty()
    private val savedTitles = saved.get<ArrayList<String>>("checkoutGameTitles").orEmpty()
    private val savedCovers = saved.get<ArrayList<String>>("checkoutGameCovers").orEmpty()
    private val bookedGames = gameIds.mapIndexedNotNull { index, id ->
        savedTitles.getOrNull(index)?.let { OrderGame(id, it, savedCovers.getOrNull(index)) }
    }
    private val legacyName: String? = saved["checkoutGameName"]
    private val days: Int = saved["checkoutDays"] ?: 0
    private val estimate: String = saved["checkoutEstimate"] ?: ""
    private var catalogue = emptyMap<String, Game>()
    private var selectedAddressId: String?
        get() = saved["checkoutAddressId"]
        set(value) { saved["checkoutAddressId"] = value }
    private var addressCustomer: String?
        get() = saved["checkoutAddressCustomer"]
        set(value) { saved["checkoutAddressCustomer"] = value }
    private var gamesExpanded: Boolean
        get() = saved["checkoutGamesExpanded"] ?: false
        set(value) { saved["checkoutGamesExpanded"] = value }
    private var addresses: List<ShippingAddress>? = null
    private var displayedAddressCustomer: String? = null
    private var addressLoad: Job? = null
    private var addressVersion = 0
    private var submitting = false
    private var readingAddresses = false
    private var addressesFailed = false
    private var message: Int? = null
    private var completedOrder: OrderDetails? = null
    private fun cartridges(): List<OrderGame> {
        val pending = orders.state.value.attempt
        val ids = pending?.request?.gameIds ?: gameIds
        val snapshots = when {
            pending == null -> bookedGames
            pending.games.isNotEmpty() -> pending.games
            ids == gameIds -> bookedGames
            else -> emptyList()
        }.associateBy { it.id }
        val singleName = (pending?.gameName ?: legacyName)?.takeIf { ids.size == 1 && it.isNotBlank() }
        return ids.map { id ->
            val snapshot = snapshots[id]
            val game = catalogue[id]
            OrderGame(id, snapshot?.name ?: singleName ?: game?.name ?: untitled(id),
                snapshot?.coverUrl?.takeIf { it.isNotBlank() } ?: game?.coverUrl)
        }
    }
    private fun snapshot() = CheckoutUiState(
        orders.state.value, gameIds.isNotEmpty(), cartridges(), orders.state.value.attempt?.request?.days ?: days,
        gamesExpanded, addresses, selectedAddressId.takeIf {
            addressCustomer != null && addressCustomer == orders.state.value.customer?.id
        }, readingAddresses, submitting, message,
        estimate.takeIf { gameIds.isNotEmpty() && orders.state.value.attempt == null && it.isNotBlank() },
        saved["checkoutRent"], saved["checkoutDeposit"], completedOrder,
    )
    private val mutableState = MutableStateFlow(snapshot())
    val state = mutableState.asStateFlow()
    private fun publish() { mutableState.value = snapshot() }

    init {
        viewModelScope.launch { catalogueFlow.collect { games -> catalogue = games.associateBy { it.id }; publish() } }
        viewModelScope.launch {
            orders.state.collect { account ->
                val id = account.customer?.id
                if (displayedAddressCustomer != id) {
                    displayedAddressCustomer = id
                    addressVersion++
                    addressLoad?.cancel()
                    readingAddresses = false
                    addresses = null
                    addressesFailed = false
                    message = null
                    completedOrder = null
                }
                // A new process starts signed out. Keep only the saved selection's owner and ID
                // until login identifies the customer; never reuse another customer's selection.
                if (id != null && addressCustomer != id) {
                    addressCustomer = id
                    selectedAddressId = null
                }
                if (id != null && gameIds.isNotEmpty() && account.attempt == null && addresses == null && !addressesFailed) {
                    refreshAddresses()
                }
                publish()
            }
        }
    }

    fun toggleGames() { gamesExpanded = !gamesExpanded; publish() }

    fun selectAddress(customerId: String, id: String) {
        if (orders.state.value.customer?.id != customerId || orders.state.value.attempt != null || submitting) return
        if (addresses?.any { it.id == id } != true) return
        selectedAddressId = id
        publish()
    }

    fun addressSaved(customerId: String, id: String?) {
        if (orders.state.value.customer?.id != customerId || submitting) return
        selectedAddressId = id
        addressVersion++
        addressLoad?.cancel()
        readingAddresses = false
        refreshAddresses()
    }

    fun refreshAddresses() {
        val customerId = orders.state.value.customer?.id ?: return
        if (submitting || readingAddresses) return
        val version = ++addressVersion
        fun current() = version == addressVersion && addressCustomer == customerId && orders.state.value.customer?.id == customerId
        readingAddresses = true
        addressesFailed = false
        message = null
        publish()
        addressLoad = viewModelScope.launch {
            try {
                rentalRequest({ error -> if (current()) { message = error; addressesFailed = true } }) {
                    val list = orders.addresses(customerId)
                    if (current()) {
                        addresses = list
                        selectedAddressId = (list.firstOrNull { it.id == selectedAddressId }
                            ?: list.firstOrNull { it.isDefault } ?: list.firstOrNull())?.id
                    }
                }
            } finally {
                if (current()) { readingAddresses = false; publish() }
            }
        }
    }

    fun submit() {
        if (submitting || readingAddresses || completedOrder != null) return
        val account = orders.state.value
        val customer = account.customer ?: return
        val pending = account.attempt
        if (pending?.orderId != null) return
        val addressId = selectedAddressId
        if (pending == null && (gameIds.isEmpty() || addressCustomer != customer.id || addressId == null ||
                days !in RentalEstimate.allowedDays || addresses?.any { it.id == addressId } != true)) return
        val games = cartridges()
        submitting = true
        message = null
        publish()
        viewModelScope.launch {
            try {
                rentalRequest({ message = it }) {
                    val order = if (pending != null) orders.resumeOrder(customer.id)
                    else orders.placeOrder(customer.id, CheckoutRequest(gameIds, days, requireNotNull(addressId)),
                        legacyName ?: games.joinToString("、") { it.name }, cartEntryKeys, games)
                    if (orders.state.value.customer?.id == customer.id) completedOrder = order
                }
            } finally { submitting = false; publish() }
        }
    }

    fun orderOpened() { completedOrder = null; publish() }
}
