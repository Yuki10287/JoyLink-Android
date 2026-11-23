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

    init {
        stateRestorationPolicy = StateRestorationPolicy.PREVENT_WHEN_EMPTY
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(ItemOrderBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val order = getItem(position)
        val binding = holder.binding
        val context = binding.root.context
        binding.orderRowMetadata.text = context.getString(R.string.order_number, order.id)
        binding.orderRowDate.text = orderTime(order.createdAt)
        binding.orderRowStatus.showOrderStatus(order.status)
        binding.orderRowGames.text = order.games.joinToString("、") { it.name }
        binding.orderRowDays.text = context.getString(R.string.checkout_days, order.days)
        binding.orderRowTotal.text = context.getString(R.string.rental_currency, order.total)
        val first = order.games.firstOrNull()
        binding.orderRowCover.showCover(first?.id, first?.coverUrl)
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
