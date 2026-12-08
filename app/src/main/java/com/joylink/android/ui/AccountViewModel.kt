package com.joylink.android.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.joylink.android.data.RentalAccountState
import com.joylink.android.data.RentalOrdersRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class AccountUiState(
    val account: RentalAccountState = RentalAccountState(),
    val busy: Boolean = false,
    val message: Int? = null,
)

internal class AccountViewModel(private val orders: RentalOrdersRepository) : ViewModel() {
    private val mutableState = MutableStateFlow(AccountUiState(orders.state.value))
    val state = mutableState.asStateFlow()

    init {
        viewModelScope.launch { orders.state.collect { account -> mutableState.update { it.copy(account = account) } } }
    }

    fun signOut() {
        if (state.value.busy) return
        val customerId = orders.state.value.customer?.id ?: return
        mutableState.update { it.copy(busy = true, message = null) }
        viewModelScope.launch {
            try {
                rentalRequest({ error -> mutableState.update { it.copy(message = error) } }) { orders.signOut(customerId) }
            } finally {
                mutableState.update { it.copy(busy = false) }
            }
        }
    }
}
