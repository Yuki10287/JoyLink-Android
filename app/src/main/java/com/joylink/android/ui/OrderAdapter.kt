package com.joylink.android.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.joylink.android.R
import com.joylink.android.data.OrderSummary
import com.joylink.android.databinding.ItemOrderBinding

internal class OrderAdapter(private val onOrderSelected: (String) -> Unit) :
    ListAdapter<OrderSummary, OrderAdapter.Holder>(DIFF) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(ItemOrderBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val order = getItem(position)
        val binding = holder.binding
        val context = binding.root.context
        binding.orderRowMetadata.text = context.getString(R.string.orders_row_info, order.id, orderTime(order.createdAt))
        binding.orderRowStatus.setText(orderStatusLabel(order.status))
        binding.orderRowGames.text = order.gameNames.joinToString("、")
        binding.orderRowTotal.text = context.getString(R.string.orders_row_total, order.days, order.total)
        binding.root.setOnClickListener { onOrderSelected(order.id) }
    }

    class Holder(val binding: ItemOrderBinding) : RecyclerView.ViewHolder(binding.root)

    private companion object {
        val DIFF = object : DiffUtil.ItemCallback<OrderSummary>() {
            override fun areItemsTheSame(oldItem: OrderSummary, newItem: OrderSummary) = oldItem.id == newItem.id
            override fun areContentsTheSame(oldItem: OrderSummary, newItem: OrderSummary) = oldItem == newItem
        }
    }
}
