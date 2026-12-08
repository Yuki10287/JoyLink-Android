package com.joylink.android.ui

import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.util.Patterns
import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.annotation.IdRes
import androidx.annotation.StringRes
import androidx.core.os.bundleOf
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import com.google.android.material.textfield.TextInputLayout
import com.joylink.android.R
import com.joylink.android.data.Registration
import com.joylink.android.databinding.FragmentAccountFormBinding
import kotlinx.coroutines.launch

class AccountFormFragment : Fragment(R.layout.fragment_account_form) {
    internal enum class Mode { REGISTER, PROFILE, PASSWORD }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val binding = FragmentAccountFormBinding.bind(view)
        val activity = requireActivity() as MainActivity
        binding.header.orderBack.setOnClickListener { parentFragmentManager.popBackStack() }
        when (Mode.valueOf(requireArguments().getString(MODE) ?: Mode.PROFILE.name)) {
            Mode.REGISTER -> bindRegistration(binding, activity)
            Mode.PROFILE -> bindProfile(binding, activity)
            Mode.PASSWORD -> bindPassword(binding, activity)
        }
    }

    private fun bindRegistration(binding: FragmentAccountFormBinding, activity: MainActivity) {
        binding.header.orderScreenTitle.setText(R.string.account_register)
        val username = binding.field(R.id.account_username_input, R.string.account_username, InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS, 30)
        val email = binding.field(R.id.account_email_input, R.string.account_email, InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
        val nickname = binding.field(R.id.account_nickname_input, R.string.account_nickname_optional, maxLength = 30)
        val password = binding.field(R.id.account_password_input, R.string.account_password, InputType.TYPE_TEXT_VARIATION_PASSWORD, 32)
        username.editText?.setAutofillHints("newUsername")
        email.editText?.setAutofillHints("emailAddress")
        password.editText?.setAutofillHints("newPassword")
        password.helperText = getString(R.string.account_password_rule)
        binding.formSubmit.setText(R.string.account_register)
        binding.formSubmit.setOnClickListener {
            val name = username.value().trim()
            val secret = password.value()
            val address = email.value().trim()
            val validName = username.validate(LoginFragment.usernamePattern.matches(name), R.string.account_username_invalid)
            val validEmail = email.validate(Patterns.EMAIL_ADDRESS.matcher(address).matches(), R.string.account_email_invalid)
            val validPassword = password.validate(passwordPattern.matches(secret), R.string.account_password_rule)
            if (!validName || !validEmail || !validPassword) return@setOnClickListener
            submit(binding) {
                val account = activity.rentalOrders.register(Registration(name, secret, address, nickname.value().trim()))
                if (canLeave()) {
                    hideKeyboard(binding.root)
                    val manager = parentFragmentManager
                    manager.setFragmentResult(LoginFragment.REGISTER_RESULT, bundleOf(LoginFragment.USERNAME to account.username))
                    manager.popBackStackImmediate()
                    if (manager.findFragmentById(R.id.fragment_container) !is LoginFragment) activity.openLogin()
                }
            }
        }
        submitOnDone(password, binding)
    }

    private fun bindProfile(binding: FragmentAccountFormBinding, activity: MainActivity) {
        binding.header.orderScreenTitle.setText(R.string.account_profile)
        binding.formSubmit.setText(R.string.account_save_profile)
        val customer = activity.rentalOrders.state.value.customer ?: return showLoginRequired(binding)
        val nickname = binding.field(R.id.account_nickname_input, R.string.account_nickname, maxLength = 30)
        val email = binding.field(R.id.account_email_input, R.string.account_email, InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
        nickname.editText?.setText(customer.name)
        email.editText?.setText(customer.email)
        viewLifecycleOwner.lifecycleScope.launch {
            rentalRequest(binding.formMessage::showOrderMessage) {
                val profile = activity.rentalOrders.refreshProfile(customer.id)
                if (nickname.value() == customer.name) nickname.editText?.setText(profile.name)
                if (email.value() == customer.email) email.editText?.setText(profile.email)
            }
        }
        binding.formSubmit.setOnClickListener {
            val name = nickname.value().trim()
            val address = email.value().trim()
            val validName = nickname.validate(name.isNotEmpty(), R.string.account_nickname_required)
            val validEmail = email.validate(Patterns.EMAIL_ADDRESS.matcher(address).matches(), R.string.account_email_invalid)
            if (!validName || !validEmail) return@setOnClickListener
            submit(binding) {
                activity.rentalOrders.updateProfile(customer.id, name, address)
                if (canLeave()) {
                    hideKeyboard(binding.root)
                    parentFragmentManager.popBackStack()
                }
            }
        }
        submitOnDone(email, binding)
    }

    private fun bindPassword(binding: FragmentAccountFormBinding, activity: MainActivity) {
        binding.header.orderScreenTitle.setText(R.string.account_change_password)
        binding.formSubmit.setText(R.string.account_save_password)
        val customer = activity.rentalOrders.state.value.customer ?: return showLoginRequired(binding)
        val current = binding.field(R.id.account_current_password_input, R.string.account_current_password, InputType.TYPE_TEXT_VARIATION_PASSWORD)
        val replacement = binding.field(R.id.account_new_password_input, R.string.account_new_password, InputType.TYPE_TEXT_VARIATION_PASSWORD, 32)
        val confirmation = binding.field(R.id.account_confirm_password_input, R.string.account_confirm_password, InputType.TYPE_TEXT_VARIATION_PASSWORD, 32)
        current.editText?.setAutofillHints("password")
        replacement.editText?.setAutofillHints("newPassword")
        replacement.helperText = getString(R.string.account_password_rule)
        binding.formSubmit.setOnClickListener {
            val old = current.value()
            val new = replacement.value()
            val validCurrent = current.validate(old.isNotEmpty(), R.string.account_password_required)
            val validReplacement = replacement.validate(passwordPattern.matches(new), R.string.account_password_rule)
            val matches = confirmation.validate(confirmation.value() == new, R.string.account_password_mismatch)
            if (!validCurrent || !validReplacement || !matches) return@setOnClickListener
            submit(binding) {
                activity.rentalOrders.changePassword(customer.id, old, new)
                if (canLeave()) {
                    hideKeyboard(binding.root)
                    activity.reopenLoginAfterPasswordChange(customer.username)
                }
            }
        }
        submitOnDone(confirmation, binding)
    }

    private fun FragmentAccountFormBinding.field(
        @IdRes id: Int,
        @StringRes label: Int,
        input: Int = InputType.TYPE_TEXT_VARIATION_NORMAL,
        maxLength: Int? = null,
    ): TextInputLayout {
        val field = layoutInflater.inflate(R.layout.view_account_field, formFields, false) as TextInputLayout
        field.hint = getString(label)
        requireNotNull(field.editText).apply {
            this.id = id
            inputType = InputType.TYPE_CLASS_TEXT or input
            maxLength?.let { filters = arrayOf(InputFilter.LengthFilter(it)) }
            if (input == InputType.TYPE_TEXT_VARIATION_PASSWORD) {
                isSaveEnabled = false
                field.endIconMode = TextInputLayout.END_ICON_PASSWORD_TOGGLE
            }
        }
        formFields.addView(field)
        return field
    }

    private fun TextInputLayout.value() = editText?.text?.toString().orEmpty()

    private fun TextInputLayout.validate(valid: Boolean, @StringRes message: Int): Boolean {
        error = if (valid) null else getString(message)
        return valid
    }

    private fun submitOnDone(field: TextInputLayout, binding: FragmentAccountFormBinding) {
        field.editText?.apply {
            imeOptions = EditorInfo.IME_ACTION_DONE
            setOnEditorActionListener { _, action, _ ->
                if (action != EditorInfo.IME_ACTION_DONE || !binding.formSubmit.isEnabled) false
                else binding.formSubmit.performClick()
            }
        }
    }

    private fun submit(binding: FragmentAccountFormBinding, action: suspend () -> Unit) {
        binding.formSubmit.isEnabled = false
        binding.formMessage.showOrderMessage(R.string.account_saving)
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                rentalRequest(binding.formMessage::showOrderMessage, action)
            } finally {
                binding.formSubmit.isEnabled = true
            }
        }
    }

    private fun showLoginRequired(binding: FragmentAccountFormBinding) {
        binding.formMessage.showOrderMessage(R.string.account_required)
        binding.formSubmit.isEnabled = false
    }

    private fun canLeave() = viewLifecycleOwnerLiveData.value?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.STARTED) == true &&
        isAdded && !parentFragmentManager.isStateSaved

    private fun hideKeyboard(view: View) = ViewCompat.getWindowInsetsController(view)?.hide(WindowInsetsCompat.Type.ime())

    internal companion object {
        private const val MODE = "accountFormMode"
        private val passwordPattern = Regex("[!-~]{8,32}")

        fun forMode(mode: Mode) = AccountFormFragment().apply { arguments = bundleOf(MODE to mode.name) }
    }
}
