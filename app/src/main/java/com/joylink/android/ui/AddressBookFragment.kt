package com.joylink.android.ui

import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.PopupMenu
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.joylink.android.R
import com.joylink.android.data.ShippingAddress
import com.joylink.android.databinding.FragmentAddressBookBinding
import kotlinx.coroutines.launch

class AddressBookFragment : Fragment(R.layout.fragment_address_book) {
    private val model: AddressBookViewModel by viewModels {
        rentalViewModelFactory { app, _ -> AddressBookViewModel(app.rentalOrders) }
    }
    private var actionDialog: AlertDialog? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val binding = FragmentAddressBookBinding.bind(view)
        val activity = requireActivity() as MainActivity
        binding.header.orderScreenTitle.setText(R.string.account_address_book)
        binding.header.orderBack.setOnClickListener { parentFragmentManager.popBackStack() }
        binding.header.orderScreenRefresh.contentDescription = getString(R.string.address_manage_refresh)
        binding.addressEntries.layoutManager = LinearLayoutManager(requireContext())

        fun edit(address: ShippingAddress) {
            if (!model.state.value.busy) activity.openShippingAddress(address.id)
        }
        fun showOptions(anchor: View, address: ShippingAddress) {
            if (model.state.value.busy) return
            PopupMenu(requireContext(), anchor).apply {
                menu.add(R.string.address_edit).setOnMenuItemClickListener { edit(address); true }
                menu.add(if (address.isDefault) R.string.address_clear_default else R.string.address_make_default)
                    .setOnMenuItemClickListener { model.changeDefault(address); true }
                menu.add(R.string.address_remove).setOnMenuItemClickListener {
                    actionDialog = MaterialAlertDialogBuilder(requireContext())
                        .setTitle(R.string.address_remove)
                        .setMessage(getString(R.string.address_remove_confirm, address.recipient))
                        .setNegativeButton(android.R.string.cancel, null)
                        .setPositiveButton(R.string.address_remove) { _, _ -> model.delete(address) }
                        .show()
                    true
                }
                show()
            }
        }
        val adapter = AddressBookAdapter(::edit, ::showOptions)
        binding.addressEntries.adapter = adapter
        binding.addressBookAdd.setOnClickListener {
            if (model.state.value.customerId == null) activity.openLogin() else activity.openShippingAddress()
        }
        binding.header.orderScreenRefresh.setOnClickListener { model.refresh() }
        parentFragmentManager.setFragmentResultListener(ShippingAddressFragment.UPDATED, viewLifecycleOwner) { _, result ->
            if (result.getString(ShippingAddressFragment.CUSTOMER_ID) == model.state.value.customerId) model.refresh()
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.state.collect { state ->
                    val signedIn = state.customerId != null
                    binding.header.orderScreenRefresh.isVisible = signedIn
                    binding.header.orderScreenRefresh.isEnabled = !state.busy
                    binding.addressEntries.isVisible = signedIn
                    adapter.submitList(state.rows)
                    binding.addressBookEmpty.isVisible = signedIn && state.loaded && state.rows.isEmpty()
                    binding.addressBookAdd.isEnabled = !state.busy
                    binding.addressBookAdd.setText(if (signedIn) R.string.checkout_add_address else R.string.account_sign_in)
                    binding.addressBookMessage.showOrderMessage(if (signedIn) state.message else R.string.account_required)
                    if (!signedIn) actionDialog?.dismiss()
                }
            }
        }
    }

    override fun onDestroyView() {
        actionDialog?.dismiss()
        actionDialog = null
        view?.findViewById<RecyclerView>(R.id.address_entries)?.adapter = null
        super.onDestroyView()
    }
}
