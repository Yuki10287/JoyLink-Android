package com.joylink.android.ui

import android.os.Bundle
import android.view.View
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.joylink.android.R
import com.joylink.android.databinding.FragmentAccountBinding
import kotlinx.coroutines.launch

class AccountFragment : Fragment(R.layout.fragment_account) {
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val binding = FragmentAccountBinding.bind(view)
        val activity = requireActivity() as MainActivity
        val orders = activity.rentalOrders
        val owner = viewLifecycleOwner

        binding.accountLogin.setOnClickListener { activity.openLogin() }
        binding.accountRegister.setOnClickListener { activity.openRegistration() }
        binding.accountOrders.setOnClickListener { activity.openOrders() }
        binding.accountOrderShortcuts.statusButtons().forEach { (status, button) ->
            button.setOnClickListener { activity.openOrders(status) }
        }
        binding.accountProfile.setOnClickListener { activity.openProfile() }
        binding.accountAddresses.setOnClickListener { activity.openAddressBook() }
        binding.accountPassword.setOnClickListener { activity.openPassword() }
        binding.accountSignOut.setOnClickListener {
            val customerId = orders.state.value.customer?.id ?: return@setOnClickListener
            binding.accountSignOut.isEnabled = false
            binding.accountMessage.showOrderMessage(null)
            owner.lifecycleScope.launch {
                try {
                    rentalRequest(binding.accountMessage::showOrderMessage) { orders.signOut(customerId) }
                } finally {
                    binding.accountSignOut.isEnabled = true
                }
            }
        }
        owner.lifecycleScope.launch {
            owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                orders.state.collect { state ->
                    val customer = state.customer
                    binding.accountGuest.isVisible = customer == null
                    binding.accountSignedIn.isVisible = customer != null
                    binding.accountName.text = customer?.name.orEmpty()
                    binding.accountUsername.text = customer?.let { getString(R.string.account_handle, it.username) }.orEmpty()
                }
            }
        }
    }
}
