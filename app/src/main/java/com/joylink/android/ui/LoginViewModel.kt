package com.joylink.android.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.joylink.android.R
import com.joylink.android.data.RentalOrdersRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal val usernamePattern = Regex("[A-Za-z0-9_]{3,30}")
internal val passwordPattern = Regex("[!-~]{8,32}")

internal data class LoginUiState(
    val username: String = "",
    val password: String = "",
    val usernameError: Int? = null,
    val passwordError: Int? = null,
    val message: Int? = null,
    val busy: Boolean = false,
    val completed: Boolean = false,
)

internal class LoginViewModel(
    private val orders: RentalOrdersRepository,
    private val saved: SavedStateHandle,
) : ViewModel() {
    // Only the username is saved to instance state. Passwords remain in memory.
    private val mutableState = MutableStateFlow(LoginUiState(
        username = saved["username"] ?: "",
        message = R.string.account_password_changed.takeIf { saved.get<Boolean>("passwordChanged") == true },
    ))
    val state = mutableState.asStateFlow()

    fun setUsername(value: String) {
        saved["username"] = value
        mutableState.update { it.copy(username = value, usernameError = null) }
    }

    fun setPassword(value: String) { mutableState.update { it.copy(password = value, passwordError = null) } }

    fun registered(username: String) {
        setUsername(username)
        mutableState.update { it.copy(password = "", message = R.string.account_registered) }
    }

    fun signIn() {
        val draft = state.value
        if (draft.busy || draft.completed) return
        val name = draft.username.trim()
        val nameError = R.string.account_username_invalid.takeUnless { usernamePattern.matches(name) }
        val secretError = R.string.account_password_required.takeIf { draft.password.isEmpty() }
        mutableState.update { it.copy(usernameError = nameError, passwordError = secretError) }
        if (nameError != null || secretError != null) return
        mutableState.update { it.copy(busy = true, message = R.string.account_signing_in) }
        viewModelScope.launch {
            try {
                rentalRequest({ error -> mutableState.update { it.copy(message = error) } }) {
                    orders.signIn(name, draft.password)
                    mutableState.update { it.copy(password = "", message = null, completed = true) }
                }
            } finally {
                mutableState.update { it.copy(busy = false) }
            }
        }
    }
}
