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
        val orders = activity.rentalOrders
        val owner = viewLifecycleOwner
        val addressId = arguments?.getString(ADDRESS_ID)
        val selectForCheckout = arguments?.getBoolean(SELECT_FOR_CHECKOUT) == true
        var loaded = addressId == null
        binding.header.orderScreenTitle.setText(if (addressId == null) R.string.checkout_add_address else R.string.address_edit)
        binding.header.orderBack.setOnClickListener { parentFragmentManager.popBackStack() }

        fun loadAddress() {
            val customerId = orders.state.value.customer?.id
            if (customerId == null || addressId == null) return
            binding.addressSaveButton.isEnabled = false
            binding.addressMessage.showOrderMessage(R.string.checkout_addresses_loading)
            owner.lifecycleScope.launch {
                try {
                    rentalRequest(binding.addressMessage::showOrderMessage) {
                        val address = orders.address(customerId, addressId)
                        binding.addressRecipientInput.setText(address.recipient)
                        binding.addressPhoneInput.setText(address.phone)
                        binding.addressFullInput.setText(address.address)
                        binding.addressDefault.isChecked = address.isDefault
                        loaded = true
                        binding.addressMessage.showOrderMessage(null)
                    }
                } finally {
                    binding.addressSaveButton.setText(if (loaded) R.string.address_save else R.string.orders_retry)
                    binding.addressSaveButton.isEnabled = true
                }
            }
        }
        if (!loaded) loadAddress()

        binding.addressSaveButton.setOnClickListener {
            val customer = orders.state.value.customer
            if (customer == null) {
                activity.openLogin()
                return@setOnClickListener
            }
            if (!loaded) {
                loadAddress()
                return@setOnClickListener
            }
            val draft = AddressDraft(
                binding.addressRecipientInput.text?.toString().orEmpty().trim(),
                binding.addressPhoneInput.text?.toString().orEmpty().trim(),
                binding.addressFullInput.text?.toString().orEmpty().trim(),
                binding.addressDefault.isChecked.takeIf { addressId != null || it },
            )
            val validPhone = draft.phone.length == 11 && draft.phone.all { it in '0'..'9' }
            binding.addressRecipientLayout.error = if (draft.recipient.isEmpty()) getString(R.string.address_recipient_required) else null
            binding.addressPhoneLayout.error = if (validPhone) null else getString(R.string.address_phone_invalid)
            binding.addressFullLayout.error = if (draft.address.isEmpty()) getString(R.string.address_full_required) else null
            if (draft.recipient.isEmpty() || !validPhone || draft.address.isEmpty()) return@setOnClickListener

            binding.addressSaveButton.isEnabled = false
            binding.addressMessage.showOrderMessage(null)
            owner.lifecycleScope.launch {
                try {
                    rentalRequest(binding.addressMessage::showOrderMessage) {
                        val address = if (addressId == null) orders.addAddress(customer.id, draft)
                        else orders.updateAddress(customer.id, addressId, draft)
                        if (!owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return@rentalRequest
                        ViewCompat.getWindowInsetsController(binding.root)?.hide(WindowInsetsCompat.Type.ime())
                        if (selectForCheckout) {
                            parentFragmentManager.setFragmentResult(RESULT, bundleOf(CUSTOMER_ID to customer.id, ADDRESS_ID to address.id))
                        }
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
        private const val SELECT_FOR_CHECKOUT = "selectForCheckout"

        fun edit(addressId: String?, selectForCheckout: Boolean) = ShippingAddressFragment().apply {
            arguments = bundleOf(ADDRESS_ID to addressId, SELECT_FOR_CHECKOUT to selectForCheckout)
        }
    }
}
