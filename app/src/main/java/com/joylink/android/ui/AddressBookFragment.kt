package com.joylink.android.ui

import android.os.Bundle
import android.view.View
import androidx.appcompat.widget.PopupMenu
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.joylink.android.R
import com.joylink.android.data.ShippingAddress
import com.joylink.android.databinding.FragmentAddressBookBinding
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class AddressBookFragment : Fragment(R.layout.fragment_address_book) {
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val binding = FragmentAddressBookBinding.bind(view)
        val activity = requireActivity() as MainActivity
        val orders = activity.rentalOrders
        val owner = viewLifecycleOwner
        var rows = emptyList<ShippingAddress>()
        var busy = false
        var loaded = false
        var message: Int? = null

        binding.header.orderScreenTitle.setText(R.string.account_address_book)
        binding.header.orderBack.setOnClickListener { parentFragmentManager.popBackStack() }
        binding.header.orderScreenRefresh.contentDescription = getString(R.string.address_manage_refresh)
        binding.addressEntries.layoutManager = LinearLayoutManager(requireContext())

        fun render() {
            val signedIn = orders.state.value.customer != null
            binding.header.orderScreenRefresh.isVisible = signedIn
            binding.header.orderScreenRefresh.isEnabled = !busy
            binding.addressEntries.isVisible = signedIn
            binding.addressBookEmpty.isVisible = signedIn && loaded && rows.isEmpty()
            binding.addressBookAdd.isEnabled = !busy
            binding.addressBookAdd.setText(if (signedIn) R.string.checkout_add_address else R.string.account_sign_in)
            binding.addressBookMessage.showOrderMessage(if (signedIn) message else R.string.account_required)
        }

        lateinit var adapter: AddressBookAdapter
        fun request(progress: Int, action: suspend (String) -> List<ShippingAddress>) {
            if (busy) return
            val customerId = orders.state.value.customer?.id ?: return
            busy = true
            message = progress
            render()
            owner.lifecycleScope.launch {
                try {
                    rentalRequest({ message = it }) {
                        val result = action(customerId)
                        if (orders.state.value.customer?.id == customerId) {
                            rows = result
                            adapter.submitList(result)
                            loaded = true
                            message = null
                        }
                    }
                } finally {
                    busy = false
                    render()
                }
            }
        }

        fun edit(address: ShippingAddress) {
            if (!busy) activity.openShippingAddress(address.id)
        }

        fun showOptions(anchor: View, address: ShippingAddress) {
            if (busy) return
            PopupMenu(requireContext(), anchor).apply {
                menu.add(R.string.address_edit).setOnMenuItemClickListener { edit(address); true }
                menu.add(if (address.isDefault) R.string.address_clear_default else R.string.address_make_default)
                    .setOnMenuItemClickListener {
                        request(R.string.account_saving) { id ->
                            val updated = orders.changeDefaultAddress(id, address.id, !address.isDefault)
                            rows.map { row ->
                                when {
                                    row.id == updated.id -> updated
                                    updated.isDefault && row.isDefault -> row.copy(isDefault = false)
                                    else -> row
                                }
                            }
                        }
                        true
                    }
                menu.add(R.string.address_remove).setOnMenuItemClickListener {
                    MaterialAlertDialogBuilder(requireContext())
                        .setTitle(R.string.address_remove)
                        .setMessage(getString(R.string.address_remove_confirm, address.recipient))
                        .setNegativeButton(android.R.string.cancel, null)
                        .setPositiveButton(R.string.address_remove) { _, _ ->
                            request(R.string.account_saving) { id ->
                                orders.deleteAddress(id, address.id)
                                rows.filterNot { it.id == address.id }
                            }
                        }
                        .show()
                    true
                }
                show()
            }
        }

        adapter = AddressBookAdapter(::edit, ::showOptions)
        binding.addressEntries.adapter = adapter
        binding.addressBookAdd.setOnClickListener {
            if (orders.state.value.customer == null) activity.openLogin() else activity.openShippingAddress()
        }
        binding.header.orderScreenRefresh.setOnClickListener { request(R.string.checkout_addresses_loading, orders::addresses) }

        owner.lifecycleScope.launch {
            owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                orders.state.map { it.customer?.id }.distinctUntilChanged().collect { customerId ->
                    rows = emptyList()
                    adapter.submitList(rows)
                    loaded = false
                    message = null
                    if (customerId != null) request(R.string.checkout_addresses_loading, orders::addresses)
                    render()
                }
            }
        }
        render()
    }
}
