package com.joylink.android.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.joylink.android.R
import com.joylink.android.data.AddressDraft
import com.joylink.android.data.RentalOrdersRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

internal data class AddressEditorState(
    val draft: AddressDraft,
    val customerId: String?,
    val authorized: Boolean,
    val loaded: Boolean,
    val busy: Boolean,
    val message: Int?,
    val errors: Map<String, Int>,
    val savedAddressId: String?,
)

internal class ShippingAddressViewModel(
    private val orders: RentalOrdersRepository,
    private val saved: SavedStateHandle,
) : ViewModel() {
    val addressId: String? = saved["addressId"]
    val selectForCheckout: Boolean = saved["selectForCheckout"] ?: false
    private var customerId: String?
        get() = saved["addressDraftCustomer"]
        set(value) { saved["addressDraftCustomer"] = value }
    private var loaded: Boolean
        get() = saved["addressDraftLoaded"] ?: (addressId == null)
        set(value) { saved["addressDraftLoaded"] = value }
    private var busy = false
    private var message: Int? = null
    private var errors = emptyMap<String, Int>()
    private var savedAddressId: String? = null
    private val authorized get() = customerId != null && customerId == orders.state.value.customer?.id
    private val draft get() = AddressDraft(
        saved["addressRecipient"] ?: "", saved["addressPhone"] ?: "", saved["addressText"] ?: "",
        saved["addressDefault"] ?: false,
    )
    private fun snapshot() = AddressEditorState(draft, customerId, authorized, loaded, busy,
        if (authorized) message else R.string.account_required, errors, savedAddressId)
    private val mutableState = MutableStateFlow(snapshot())
    val state = mutableState.asStateFlow()
    private fun publish() { mutableState.value = snapshot() }

    init {
        viewModelScope.launch {
            orders.state.map { it.customer?.id }.distinctUntilChanged().collect { id ->
                if (customerId == null) customerId = id
                if (authorized && !loaded) load()
                publish()
            }
        }
    }

    fun edit(field: String, value: String) {
        if (!authorized || !loaded || busy) return
        if (field !in setOf("addressRecipient", "addressPhone", "addressText")) return
        saved[field] = value
        errors = errors - field
        publish()
    }

    fun setDefault(value: Boolean) {
        if (!authorized || !loaded || busy) return
        saved["addressDefault"] = value
        publish()
    }

    fun load() {
        val id = customerId ?: return
        val address = addressId ?: return
        if (!authorized || loaded || busy) return
        busy = true
        message = R.string.checkout_addresses_loading
        publish()
        viewModelScope.launch {
            try {
                rentalRequest({ message = it }) {
                    val result = orders.address(id, address)
                    if (!authorized) return@rentalRequest
                    saved["addressRecipient"] = result.recipient
                    saved["addressPhone"] = result.phone
                    saved["addressText"] = result.address
                    saved["addressDefault"] = result.isDefault
                    loaded = true
                    message = null
                }
            } finally { busy = false; publish() }
        }
    }

    fun save() {
        if (!authorized || busy || savedAddressId != null) return
        if (!loaded) { load(); return }
        val id = customerId ?: return
        val input = draft.let {
            AddressDraft(it.recipient.trim(), it.phone.trim(), it.address.trim(),
                it.isDefault.takeIf { checked -> addressId != null || checked == true })
        }
        errors = buildMap {
            if (input.recipient.isEmpty()) put("addressRecipient", R.string.address_recipient_required)
            if (input.phone.length != 11 || input.phone.any { it !in '0'..'9' }) put("addressPhone", R.string.address_phone_invalid)
            if (input.address.isEmpty()) put("addressText", R.string.address_full_required)
        }
        if (errors.isNotEmpty()) { publish(); return }
        busy = true
        message = null
        publish()
        viewModelScope.launch {
            try {
                rentalRequest({ message = it }) {
                    val address = if (addressId == null) orders.addAddress(id, input)
                    else orders.updateAddress(id, addressId, input)
                    if (authorized) savedAddressId = address.id
                }
            } finally { busy = false; publish() }
        }
    }
}
