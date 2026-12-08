package com.joylink.android.ui

import android.util.Patterns
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.joylink.android.R
import com.joylink.android.data.Registration
import com.joylink.android.data.RentalOrdersRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal enum class AccountFormMode { REGISTER, PROFILE, PASSWORD }
internal data class AccountFormCompletion(val mode: AccountFormMode, val username: String)
internal data class AccountFormState(
    val values: Map<Int, String>,
    val errors: Map<Int, Int>,
    val busy: Boolean,
    val authorized: Boolean,
    val message: Int?,
    val completion: AccountFormCompletion?,
)

internal class AccountFormViewModel(
    private val orders: RentalOrdersRepository,
    private val saved: SavedStateHandle,
) : ViewModel() {
    val mode = AccountFormMode.entries.firstOrNull { it.name == saved.get<String>("accountFormMode") } ?: AccountFormMode.PROFILE
    private val secretIds = setOf(R.id.account_password_input, R.id.account_current_password_input,
        R.id.account_new_password_input, R.id.account_confirm_password_input)
    private val fieldIds = secretIds + setOf(R.id.account_username_input, R.id.account_nickname_input, R.id.account_email_input)
    private val secrets = mutableMapOf<Int, String>()
    private var busy = false
    private var message: Int? = null
    private var errors = emptyMap<Int, Int>()
    private var completion: AccountFormCompletion? = null
    private val authorized get() = if (mode == AccountFormMode.REGISTER) orders.state.value.customer == null
        else orders.state.value.customer?.id?.let { it == saved.get<String>("formCustomerId") } == true
    private fun value(id: Int): String = if (id in secretIds) secrets[id].orEmpty() else saved["form:$id"] ?: ""
    private fun snapshot() = AccountFormState(fieldIds.associateWith(::value), errors, busy, authorized,
        if (authorized || completion != null) message else if (mode == AccountFormMode.REGISTER) R.string.account_already_signed_in
        else R.string.account_required, completion)
    private val mutableState = MutableStateFlow(snapshot())
    val state = mutableState.asStateFlow()
    private fun publish() { mutableState.value = snapshot() }

    init {
        val customer = orders.state.value.customer
        if (!saved.contains("formCustomerId")) saved["formCustomerId"] = customer?.id
        if (mode == AccountFormMode.PROFILE && customer != null && authorized) {
            if (!saved.contains("form:${R.id.account_nickname_input}")) saved["form:${R.id.account_nickname_input}"] = customer.name
            if (!saved.contains("form:${R.id.account_email_input}")) saved["form:${R.id.account_email_input}"] = customer.email
            if (saved.get<Boolean>("profileLoaded") != true) {
                val nameBefore = value(R.id.account_nickname_input)
                val emailBefore = value(R.id.account_email_input)
                viewModelScope.launch {
                    rentalRequest({ message = it }) {
                        val profile = orders.refreshProfile(customer.id)
                        if (!authorized) return@rentalRequest
                        if (value(R.id.account_nickname_input) == nameBefore) saved["form:${R.id.account_nickname_input}"] = profile.name
                        if (value(R.id.account_email_input) == emailBefore) saved["form:${R.id.account_email_input}"] = profile.email
                        saved["profileLoaded"] = true
                    }
                    publish()
                }
            }
        }
        publish()
        viewModelScope.launch { orders.state.collect { publish() } }
    }

    fun edit(id: Int, text: String) {
        if (busy || id !in fieldIds || value(id) == text) return
        if (id in secretIds) secrets[id] = text else saved["form:$id"] = text
        errors = errors - id
        publish()
    }

    fun submit() {
        if (busy || !authorized || completion != null) return
        val name = value(R.id.account_username_input).trim()
        val nickname = value(R.id.account_nickname_input).trim()
        val email = value(R.id.account_email_input).trim()
        val password = value(R.id.account_password_input)
        val current = value(R.id.account_current_password_input)
        val replacement = value(R.id.account_new_password_input)
        errors = buildMap {
            fun check(id: Int, valid: Boolean, error: Int) { if (!valid) put(id, error) }
            when (mode) {
                AccountFormMode.REGISTER -> {
                    check(R.id.account_username_input, usernamePattern.matches(name), R.string.account_username_invalid)
                    check(R.id.account_email_input, Patterns.EMAIL_ADDRESS.matcher(email).matches(), R.string.account_email_invalid)
                    check(R.id.account_password_input, passwordPattern.matches(password), R.string.account_password_rule)
                }
                AccountFormMode.PROFILE -> {
                    check(R.id.account_nickname_input, nickname.isNotEmpty(), R.string.account_nickname_required)
                    check(R.id.account_email_input, Patterns.EMAIL_ADDRESS.matcher(email).matches(), R.string.account_email_invalid)
                }
                AccountFormMode.PASSWORD -> {
                    check(R.id.account_current_password_input, current.isNotEmpty(), R.string.account_password_required)
                    check(R.id.account_new_password_input, passwordPattern.matches(replacement), R.string.account_password_rule)
                    check(R.id.account_confirm_password_input, value(R.id.account_confirm_password_input) == replacement, R.string.account_password_mismatch)
                }
            }
        }
        if (errors.isNotEmpty()) { publish(); return }
        val customer = orders.state.value.customer
        busy = true
        message = R.string.account_saving
        publish()
        viewModelScope.launch {
            try {
                rentalRequest({ message = it }) {
                    val username = when (mode) {
                        AccountFormMode.REGISTER -> orders.register(Registration(name, password, email, nickname)).username
                        AccountFormMode.PROFILE -> {
                            orders.updateProfile(requireNotNull(customer).id, nickname, email)
                            customer.username
                        }
                        AccountFormMode.PASSWORD -> {
                            orders.changePassword(requireNotNull(customer).id, current, replacement)
                            customer.username
                        }
                    }
                    secrets.clear()
                    message = null
                    completion = AccountFormCompletion(mode, username)
                }
            } finally { busy = false; publish() }
        }
    }
}
