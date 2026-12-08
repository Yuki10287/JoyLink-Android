package com.joylink.android.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.joylink.android.R
import com.joylink.android.data.ShippingAddress
import com.joylink.android.databinding.ItemAddressBookBinding

internal class AddressBookAdapter(
    private val edit: (ShippingAddress) -> Unit,
    private val options: (View, ShippingAddress) -> Unit,
) : ListAdapter<ShippingAddress, AddressBookAdapter.Holder>(Diff) {
    class Holder(val binding: ItemAddressBookBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(ItemAddressBookBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) = with(holder.binding) {
        val address = getItem(position)
        addressBookRecipient.text = address.recipient
        addressBookPhone.text = address.phone
        addressBookText.text = address.address
        addressBookDefault.isVisible = address.isDefault
        root.setOnClickListener { edit(address) }
        addressBookOptions.contentDescription = root.context.getString(R.string.address_options, address.recipient)
        addressBookOptions.setOnClickListener { options(it, address) }
    }

    private object Diff : DiffUtil.ItemCallback<ShippingAddress>() {
        override fun areItemsTheSame(old: ShippingAddress, new: ShippingAddress) = old.id == new.id
        override fun areContentsTheSame(old: ShippingAddress, new: ShippingAddress) = old == new
    }
}
