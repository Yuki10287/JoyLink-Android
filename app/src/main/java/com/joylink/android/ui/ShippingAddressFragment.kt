package com.joylink.android.ui

import android.os.Bundle
import android.view.View
import androidx.core.os.bundleOf
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import com.joylink.android.R
import com.joylink.android.data.AddressDraft
import com.joylink.android.databinding.FragmentShippingAddressBinding
import kotlinx.coroutines.launch

class ShippingAddressFragment : Fragment(R.layout.fragment_shipping_address) {
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val binding = FragmentShippingAddressBinding.bind(view)
        val activity = requireActivity() as MainActivity
        binding.header.orderScreenTitle.setText(R.string.checkout_add_address)
        binding.header.orderBack.setOnClickListener { parentFragmentManager.popBackStack() }
        binding.addressSaveButton.setOnClickListener {
            val customer = activity.rentalOrders.state.value.customer
            if (customer == null) {
                activity.openLogin()
                return@setOnClickListener
            }
            val draft = AddressDraft(
                binding.addressRecipientInput.text?.toString().orEmpty().trim(),
                binding.addressPhoneInput.text?.toString().orEmpty().trim(),
                binding.addressFullInput.text?.toString().orEmpty().trim(),
            )
            val validPhone = draft.phone.length == 11 && draft.phone.all { it in '0'..'9' }
            binding.addressRecipientLayout.error = if (draft.recipient.isEmpty()) getString(R.string.address_recipient_required) else null
            binding.addressPhoneLayout.error = if (validPhone) null else getString(R.string.address_phone_invalid)
            binding.addressFullLayout.error = if (draft.address.isEmpty()) getString(R.string.address_full_required) else null
            if (draft.recipient.isEmpty() || !validPhone || draft.address.isEmpty()) return@setOnClickListener

            binding.addressSaveButton.isEnabled = false
            binding.addressMessage.showOrderMessage(null)
            viewLifecycleOwner.lifecycleScope.launch {
                try {
                    rentalRequest(binding.addressMessage::showOrderMessage) {
                        val address = activity.rentalOrders.addAddress(customer.id, draft)
                        if (!viewLifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return@rentalRequest
                        ViewCompat.getWindowInsetsController(binding.root)?.hide(WindowInsetsCompat.Type.ime())
                        parentFragmentManager.setFragmentResult(RESULT, bundleOf(CUSTOMER_ID to customer.id, ADDRESS_ID to address.id))
                        parentFragmentManager.popBackStack()
                    }
                } finally {
                    binding.addressSaveButton.isEnabled = true
                }
            }
        }
    }

    internal companion object {
        const val RESULT = "saved-shipping-address"
        const val ADDRESS_ID = "addressId"
        const val CUSTOMER_ID = "customerId"
    }
}
