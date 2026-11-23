package com.joylink.android.ui

import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import com.joylink.android.R
import com.joylink.android.databinding.FragmentLoginBinding
import kotlinx.coroutines.launch

class LoginFragment : Fragment(R.layout.fragment_login) {
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val binding = FragmentLoginBinding.bind(view)
        val activity = requireActivity() as MainActivity
        binding.header.orderScreenTitle.setText(R.string.account_login)
        binding.header.orderBack.setOnClickListener { parentFragmentManager.popBackStack() }
        binding.loginSubmit.setOnClickListener {
            val username = binding.loginUsername.text?.toString().orEmpty().trim()
            val password = binding.loginPassword.text?.toString().orEmpty()
            val validUsername = usernamePattern.matches(username)
            binding.loginUsernameLayout.error = if (validUsername) null else getString(R.string.account_username_invalid)
            binding.loginPasswordLayout.error = if (password.isEmpty()) getString(R.string.account_password_required) else null
            if (!validUsername || password.isEmpty()) return@setOnClickListener

            binding.loginSubmit.isEnabled = false
            binding.loginMessage.showOrderMessage(R.string.account_signing_in)
            viewLifecycleOwner.lifecycleScope.launch {
                try {
                    rentalRequest(binding.loginMessage::showOrderMessage) {
                        activity.rentalOrders.signIn(username, password)
                        binding.loginMessage.showOrderMessage(null)
                        binding.loginPassword.text?.clear()
                        ViewCompat.getWindowInsetsController(binding.root)?.hide(WindowInsetsCompat.Type.ime())
                        if (viewLifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                            parentFragmentManager.popBackStack()
                        }
                    }
                } finally {
                    binding.loginSubmit.isEnabled = true
                }
            }
        }
        binding.loginPassword.setOnEditorActionListener { _, action, _ ->
            if (action != EditorInfo.IME_ACTION_DONE || !binding.loginSubmit.isEnabled) return@setOnEditorActionListener false
            binding.loginSubmit.performClick()
        }
    }

    private companion object {
        val usernamePattern = Regex("[A-Za-z0-9_]{3,30}")
    }
}
