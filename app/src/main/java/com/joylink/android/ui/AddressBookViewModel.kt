package com.joylink.android.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.joylink.android.R
import com.joylink.android.data.RentalOrdersRepository
import com.joylink.android.data.ShippingAddress
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class AddressBookState(
    val customerId: String? = null,
    val rows: List<ShippingAddress> = emptyList(),
    val busy: Boolean = false,
    val loaded: Boolean = false,
    val message: Int? = null,
)

internal class AddressBookViewModel(private val orders: RentalOrdersRepository) : ViewModel() {
    private val mutableState = MutableStateFlow(AddressBookState())
    val state = mutableState.asStateFlow()
    private var request: Job? = null

    init {
        viewModelScope.launch {
            orders.state.map { it.customer?.id }.distinctUntilChanged().collect { id ->
                request?.cancel()
                mutableState.value = AddressBookState(customerId = id)
                if (id != null) refresh()
            }
        }
    }

    fun refresh() = request(R.string.checkout_addresses_loading) { orders.addresses(it) }

    fun changeDefault(address: ShippingAddress) = request(R.string.account_saving) { id ->
        val updated = orders.changeDefaultAddress(id, address.id, !address.isDefault)
        state.value.rows.map { row ->
            when {
                row.id == updated.id -> updated
                updated.isDefault && row.isDefault -> row.copy(isDefault = false)
                else -> row
            }
        }
    }

    fun delete(address: ShippingAddress) = request(R.string.account_saving) { id ->
        orders.deleteAddress(id, address.id)
        state.value.rows.filterNot { it.id == address.id }
    }

    private fun request(progress: Int, action: suspend (String) -> List<ShippingAddress>) {
        val id = state.value.customerId ?: return
        if (state.value.busy || orders.state.value.customer?.id != id) return
        mutableState.update { it.copy(busy = true, message = progress) }
        request = viewModelScope.launch {
            try {
                rentalRequest({ error -> if (state.value.customerId == id) mutableState.update { it.copy(message = error) } }) {
                    val rows = action(id)
                    if (state.value.customerId == id && orders.state.value.customer?.id == id) {
                        mutableState.update { it.copy(rows = rows, loaded = true, message = null) }
                    }
                }
            } finally {
                if (state.value.customerId == id) mutableState.update { it.copy(busy = false) }
            }
        }
    }
}
