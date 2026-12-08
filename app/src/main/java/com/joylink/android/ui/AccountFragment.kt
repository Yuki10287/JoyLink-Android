package com.joylink.android.ui

import android.os.Bundle
import android.view.View
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.joylink.android.R
import com.joylink.android.databinding.FragmentAccountBinding
import kotlinx.coroutines.launch

class AccountFragment : Fragment(R.layout.fragment_account) {
    private val model: AccountViewModel by viewModels {
        rentalViewModelFactory { app, _ -> AccountViewModel(app.rentalOrders) }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val binding = FragmentAccountBinding.bind(view)
        val activity = requireActivity() as MainActivity
        binding.accountLogin.setOnClickListener { activity.openLogin() }
        binding.accountRegister.setOnClickListener { activity.openRegistration() }
        binding.accountOrders.setOnClickListener { activity.openOrders() }
        binding.accountOrderShortcuts.statusButtons().forEach { (status, button) ->
            button.setOnClickListener { activity.openOrders(status) }
        }
        binding.accountProfile.setOnClickListener { activity.openProfile() }
        binding.accountAddresses.setOnClickListener { activity.openAddressBook() }
        binding.accountPassword.setOnClickListener { activity.openPassword() }
        binding.accountSignOut.setOnClickListener { model.signOut() }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.state.collect { state ->
                    val customer = state.account.customer
                    binding.accountGuest.isVisible = customer == null
                    binding.accountSignedIn.isVisible = customer != null
                    binding.accountName.text = customer?.name.orEmpty()
                    binding.accountUsername.text = customer?.let { getString(R.string.account_handle, it.username) }.orEmpty()
                    binding.accountSignOut.isEnabled = !state.busy
                    binding.accountMessage.showOrderMessage(state.message)
                }
            }
        }
    }
}
