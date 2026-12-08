package com.joylink.android.ui

import android.os.Bundle
import android.view.View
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
import com.joylink.android.databinding.FragmentShippingAddressBinding
import kotlinx.coroutines.launch

class ShippingAddressFragment : Fragment(R.layout.fragment_shipping_address) {
    private val model: ShippingAddressViewModel by viewModels {
        rentalViewModelFactory { app, saved -> ShippingAddressViewModel(app.rentalOrders, saved) }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val binding = FragmentShippingAddressBinding.bind(view)
        val activity = requireActivity() as MainActivity
        binding.header.orderScreenTitle.setText(if (model.addressId == null) R.string.checkout_add_address else R.string.address_edit)
        binding.header.orderBack.setOnClickListener { parentFragmentManager.popBackStack() }
        binding.addressRecipientInput.doAfterTextChanged { model.edit("addressRecipient", it.toString()) }
        binding.addressPhoneInput.doAfterTextChanged { model.edit("addressPhone", it.toString()) }
        binding.addressFullInput.doAfterTextChanged { model.edit("addressText", it.toString()) }
        binding.addressDefault.setOnCheckedChangeListener { _, checked -> model.setDefault(checked) }
        binding.addressSaveButton.setOnClickListener {
            if (!model.state.value.authorized) activity.openLogin() else model.save()
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.state.collect { state ->
                    binding.addressRecipientInput.showDraft(state.draft.recipient)
                    binding.addressPhoneInput.showDraft(state.draft.phone)
                    binding.addressFullInput.showDraft(state.draft.address)
                    binding.addressDefault.isChecked = state.draft.isDefault == true
                    val editable = state.authorized && state.loaded && !state.busy
                    binding.addressRecipientInput.isEnabled = editable
                    binding.addressPhoneInput.isEnabled = editable
                    binding.addressFullInput.isEnabled = editable
                    binding.addressDefault.isEnabled = editable
                    binding.addressRecipientLayout.error = state.errors["addressRecipient"]?.let(::getString)
                    binding.addressPhoneLayout.error = state.errors["addressPhone"]?.let(::getString)
                    binding.addressFullLayout.error = state.errors["addressText"]?.let(::getString)
                    binding.addressMessage.showOrderMessage(state.message)
                    binding.addressSaveButton.isEnabled = !state.busy
                    binding.addressSaveButton.setText(when {
                        !state.authorized -> R.string.account_sign_in
                        !state.loaded -> R.string.orders_retry
                        else -> R.string.address_save
                    })
                    val savedId = state.savedAddressId
                    if (savedId != null && !parentFragmentManager.isStateSaved) {
                        WindowCompat.getInsetsController(activity.window, binding.root).hide(WindowInsetsCompat.Type.ime())
                        val result = bundleOf(CUSTOMER_ID to state.customerId, ADDRESS_ID to savedId)
                        parentFragmentManager.setFragmentResult(UPDATED, result)
                        if (model.selectForCheckout) parentFragmentManager.setFragmentResult(RESULT, result)
                        parentFragmentManager.popBackStack()
                    }
                }
            }
        }
    }

    internal companion object {
        const val RESULT = "saved-shipping-address"
        const val UPDATED = "updated-shipping-address"
        const val ADDRESS_ID = "addressId"
        const val CUSTOMER_ID = "customerId"
        private const val SELECT_FOR_CHECKOUT = "selectForCheckout"

        fun edit(addressId: String?, selectForCheckout: Boolean) = ShippingAddressFragment().apply {
            arguments = bundleOf(ADDRESS_ID to addressId, SELECT_FOR_CHECKOUT to selectForCheckout)
        }
    }
}
