package com.joylink.android.ui

import android.os.Bundle
import android.view.View
import androidx.core.os.BundleCompat
import androidx.core.os.bundleOf
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.radiobutton.MaterialRadioButton
import com.joylink.android.R
import com.joylink.android.data.ShippingAddress
import com.joylink.android.databinding.DialogCheckoutAddressBinding

class CheckoutAddressSheet : BottomSheetDialogFragment(R.layout.dialog_checkout_address) {
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val binding = DialogCheckoutAddressBinding.bind(view)
        val args = requireArguments()
        val customerId = requireNotNull(args.getString(CUSTOMER_ID))
        val selectedId = args.getString(ADDRESS_ID)
        val entries = BundleCompat.getParcelableArrayList(args, ADDRESSES, Bundle::class.java).orEmpty()

        fun choose(addressId: String?) {
            val manager = parentFragmentManager
            if (manager.isStateSaved) return
            dismiss()
            manager.setFragmentResult(RESULT, bundleOf(CUSTOMER_ID to customerId, ADDRESS_ID to addressId))
        }

        for (entry in entries) {
            val id = requireNotNull(entry.getString(ADDRESS_ID))
            val address = getString(
                R.string.order_delivery_address,
                entry.getString(RECIPIENT).orEmpty(),
                entry.getString(PHONE).orEmpty(),
                entry.getString(STREET).orEmpty(),
            )
            val option = layoutInflater.inflate(
                R.layout.item_checkout_address, binding.checkoutAddressChoices, false,
            ) as MaterialRadioButton
            option.id = View.generateViewId()
            option.text = if (entry.getBoolean(DEFAULT)) getString(R.string.checkout_address_default, address) else address
            binding.checkoutAddressChoices.addView(option)
            option.isChecked = id == selectedId
            option.setOnClickListener { choose(id) }
        }
        binding.checkoutAddAddress.setOnClickListener { choose(null) }
    }

    override fun onStart() {
        super.onStart()
        (dialog as? BottomSheetDialog)?.behavior?.state = BottomSheetBehavior.STATE_EXPANDED
    }

    internal companion object {
        const val TAG = "checkout-address-sheet"
        const val RESULT = "checkout-address-choice"
        const val CUSTOMER_ID = "customerId"
        const val ADDRESS_ID = "addressId"
        private const val ADDRESSES = "addresses"
        private const val RECIPIENT = "recipient"
        private const val PHONE = "phone"
        private const val STREET = "street"
        private const val DEFAULT = "default"

        fun show(customerId: String, addresses: List<ShippingAddress>, selectedId: String?) =
            CheckoutAddressSheet().apply {
                arguments = bundleOf(CUSTOMER_ID to customerId, ADDRESS_ID to selectedId).apply {
                    putParcelableArrayList(ADDRESSES, ArrayList(addresses.map {
                        bundleOf(ADDRESS_ID to it.id, RECIPIENT to it.recipient, PHONE to it.phone,
                            STREET to it.address, DEFAULT to it.isDefault)
                    }))
                }
            }
    }
}
