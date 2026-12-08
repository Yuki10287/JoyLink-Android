package com.joylink.android.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.ImageView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.joylink.android.R
import com.joylink.android.databinding.ItemCartBinding

internal class CartAdapter(
    private val open: (String, ImageView) -> Unit,
    private val select: (String, Boolean) -> Unit,
    private val remove: (String) -> Unit,
) : ListAdapter<CartRow, CartAdapter.Holder>(Diff) {
    init { stateRestorationPolicy = StateRestorationPolicy.PREVENT_WHEN_EMPTY }

    class Holder(val binding: ItemCartBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(ItemCartBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) = with(holder.binding) {
        val row = getItem(position)
        val entry = row.entry
        val game = row.game
        val name = game?.name ?: entry.name
        val context = root.context
        cartName.text = name
        cartPrice.text = when {
            game == null -> context.getString(R.string.cart_game_missing)
            !row.available -> context.getString(R.string.detail_no_stock)
            else -> context.getString(R.string.daily_price, game.dailyRent)
        }
        cartCover.showSquareCover(entry.gameId, game?.coverUrl)
        cartCover.transitionName = coverTransitionName(entry.gameId)
        cartGame.isEnabled = game != null
        cartGame.setOnClickListener { open(entry.gameId, cartCover) }
        cartCheck.isEnabled = row.available
        cartCheck.isChecked = row.selected
        cartCheck.contentDescription = context.getString(R.string.cart_select_item, name)
        cartCheck.setOnClickListener {
            val checked = cartCheck.isChecked
            cartCheck.isChecked = row.selected
            select(entry.key, checked)
        }
        cartRemove.contentDescription = context.getString(R.string.cart_remove_item, name)
        cartRemove.setOnClickListener { remove(entry.key) }
    }

    private object Diff : DiffUtil.ItemCallback<CartRow>() {
        override fun areItemsTheSame(old: CartRow, new: CartRow) = old.entry.key == new.entry.key
        override fun areContentsTheSame(old: CartRow, new: CartRow) = old == new
    }
}
