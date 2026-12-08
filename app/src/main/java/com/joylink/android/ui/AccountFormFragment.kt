package com.joylink.android.ui

import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.annotation.IdRes
import androidx.annotation.StringRes
import androidx.core.os.bundleOf
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.textfield.TextInputLayout
import com.joylink.android.R
import com.joylink.android.databinding.FragmentAccountFormBinding
import kotlinx.coroutines.launch

class AccountFormFragment : Fragment(R.layout.fragment_account_form) {
    private val model: AccountFormViewModel by viewModels {
        rentalViewModelFactory { app, saved -> AccountFormViewModel(app.rentalOrders, saved) }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val binding = FragmentAccountFormBinding.bind(view)
        val activity = requireActivity() as MainActivity
        val fields = linkedMapOf<Int, TextInputLayout>()
        fun field(@IdRes id: Int, @StringRes label: Int,
            input: Int = InputType.TYPE_TEXT_VARIATION_NORMAL, maxLength: Int? = null): TextInputLayout {
            val field = layoutInflater.inflate(R.layout.view_account_field, binding.formFields, false) as TextInputLayout
            field.hint = getString(label)
            requireNotNull(field.editText).apply {
                this.id = id
                inputType = InputType.TYPE_CLASS_TEXT or input
                isSaveEnabled = false // The ViewModel saves non-secret fields through SavedStateHandle.
                maxLength?.let { filters = arrayOf(InputFilter.LengthFilter(it)) }
                if (input == InputType.TYPE_TEXT_VARIATION_PASSWORD) field.endIconMode = TextInputLayout.END_ICON_PASSWORD_TOGGLE
                doAfterTextChanged { model.edit(id, it.toString()) }
            }
            binding.formFields.addView(field)
            fields[id] = field
            return field
        }
        binding.header.orderBack.setOnClickListener { parentFragmentManager.popBackStack() }
        when (model.mode) {
            AccountFormMode.REGISTER -> {
                binding.header.orderScreenTitle.setText(R.string.account_register)
                binding.formSubmit.setText(R.string.account_register)
                field(R.id.account_username_input, R.string.account_username, InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS, 30)
                    .editText?.setAutofillHints("newUsername")
                field(R.id.account_email_input, R.string.account_email, InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
                    .editText?.setAutofillHints("emailAddress")
                field(R.id.account_nickname_input, R.string.account_nickname_optional, maxLength = 30)
                field(R.id.account_password_input, R.string.account_password, InputType.TYPE_TEXT_VARIATION_PASSWORD, 32).apply {
                    editText?.setAutofillHints("newPassword")
                    helperText = getString(R.string.account_password_rule)
                }
            }
            AccountFormMode.PROFILE -> {
                binding.header.orderScreenTitle.setText(R.string.account_profile)
                binding.formSubmit.setText(R.string.account_save_profile)
                field(R.id.account_nickname_input, R.string.account_nickname, maxLength = 30)
                field(R.id.account_email_input, R.string.account_email, InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
            }
            AccountFormMode.PASSWORD -> {
                binding.header.orderScreenTitle.setText(R.string.account_change_password)
                binding.formSubmit.setText(R.string.account_save_password)
                field(R.id.account_current_password_input, R.string.account_current_password, InputType.TYPE_TEXT_VARIATION_PASSWORD)
                    .editText?.setAutofillHints("password")
                field(R.id.account_new_password_input, R.string.account_new_password, InputType.TYPE_TEXT_VARIATION_PASSWORD, 32).apply {
                    editText?.setAutofillHints("newPassword")
                    helperText = getString(R.string.account_password_rule)
                }
                field(R.id.account_confirm_password_input, R.string.account_confirm_password, InputType.TYPE_TEXT_VARIATION_PASSWORD, 32)
            }
        }
        binding.formSubmit.setOnClickListener { model.submit() }
        fields.values.lastOrNull()?.editText?.apply {
            imeOptions = EditorInfo.IME_ACTION_DONE
            setOnEditorActionListener { _, action, _ ->
                if (action != EditorInfo.IME_ACTION_DONE || !binding.formSubmit.isEnabled) false
                else binding.formSubmit.performClick()
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.state.collect { state ->
                    fields.forEach { (id, field) ->
                        field.editText?.showDraft(state.values[id].orEmpty())
                        field.editText?.isEnabled = state.authorized && !state.busy
                        field.error = state.errors[id]?.let(::getString)
                    }
                    binding.formSubmit.isEnabled = state.authorized && !state.busy && state.completion == null
                    binding.formMessage.showOrderMessage(state.message)
                    state.completion?.takeUnless { parentFragmentManager.isStateSaved }?.let { done ->
                        WindowCompat.getInsetsController(activity.window, binding.root).hide(WindowInsetsCompat.Type.ime())
                        when (done.mode) {
                            AccountFormMode.REGISTER -> {
                                val manager = parentFragmentManager
                                manager.setFragmentResult(LoginFragment.REGISTER_RESULT, bundleOf(LoginFragment.USERNAME to done.username))
                                manager.popBackStackImmediate()
                                if (manager.findFragmentById(R.id.fragment_container) !is LoginFragment) activity.openLogin()
                            }
                            AccountFormMode.PROFILE -> parentFragmentManager.popBackStack()
                            AccountFormMode.PASSWORD -> activity.reopenLoginAfterPasswordChange(done.username)
                        }
                    }
                }
            }
        }
    }

    internal companion object {
        fun forMode(mode: AccountFormMode) = AccountFormFragment().apply {
            arguments = bundleOf("accountFormMode" to mode.name)
        }
    }
}
