package com.joylink.android.ui

import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.core.os.bundleOf
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.joylink.android.R
import com.joylink.android.databinding.FragmentLoginBinding
import kotlinx.coroutines.launch

class LoginFragment : Fragment(R.layout.fragment_login) {
    private val model: LoginViewModel by viewModels {
        rentalViewModelFactory { app, saved -> LoginViewModel(app.rentalOrders, saved) }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val binding = FragmentLoginBinding.bind(view)
        val activity = requireActivity() as MainActivity
        binding.header.orderScreenTitle.setText(R.string.account_login)
        binding.header.orderBack.setOnClickListener { parentFragmentManager.popBackStack() }
        binding.loginUsername.doAfterTextChanged { model.setUsername(it.toString()) }
        binding.loginPassword.doAfterTextChanged { model.setPassword(it.toString()) }
        parentFragmentManager.setFragmentResultListener(REGISTER_RESULT, viewLifecycleOwner) { _, result ->
            model.registered(result.getString(USERNAME).orEmpty())
        }
        binding.loginRegister.setOnClickListener { activity.openRegistration() }
        binding.loginSubmit.setOnClickListener { model.signIn() }
        binding.loginPassword.setOnEditorActionListener { _, action, _ ->
            if (action != EditorInfo.IME_ACTION_DONE || !binding.loginSubmit.isEnabled) false
            else binding.loginSubmit.performClick()
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.state.collect { state ->
                    binding.loginUsername.showDraft(state.username)
                    binding.loginPassword.showDraft(state.password)
                    binding.loginUsernameLayout.error = state.usernameError?.let(::getString)
                    binding.loginPasswordLayout.error = state.passwordError?.let(::getString)
                    binding.loginMessage.showOrderMessage(state.message)
                    binding.loginUsername.isEnabled = !state.busy
                    binding.loginPassword.isEnabled = !state.busy
                    binding.loginSubmit.isEnabled = !state.busy && !state.completed
                    binding.loginRegister.isEnabled = !state.busy
                    if (state.completed && !parentFragmentManager.isStateSaved) {
                        WindowCompat.getInsetsController(activity.window, binding.root).hide(WindowInsetsCompat.Type.ime())
                        parentFragmentManager.popBackStack()
                    }
                }
            }
        }
    }

    internal companion object {
        const val REGISTER_RESULT = "account-registration"
        const val USERNAME = "username"
        private const val PASSWORD_CHANGED = "passwordChanged"

        fun afterPasswordChange(username: String) = LoginFragment().apply {
            arguments = bundleOf(USERNAME to username, PASSWORD_CHANGED to true)
        }
    }
}
