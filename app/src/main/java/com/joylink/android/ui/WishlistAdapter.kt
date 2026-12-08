package com.joylink.android.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.ImageView
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.joylink.android.R
import com.joylink.android.databinding.ItemWishlistBinding

internal class WishlistAdapter(
    private val open: (String, ImageView) -> Unit,
    private val edit: (String) -> Unit,
    private val remove: (String) -> Unit,
    private val cartAction: (WishlistRow) -> Unit,
) : ListAdapter<WishlistRow, WishlistAdapter.Holder>(Diff) {
    class Holder(val binding: ItemWishlistBinding) : RecyclerView.ViewHolder(binding.root)

    init { stateRestorationPolicy = StateRestorationPolicy.PREVENT_WHEN_EMPTY }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(ItemWishlistBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) = with(holder.binding) {
        val row = getItem(position)
        val entry = row.entry
        val game = row.game
        val context = root.context
        name.text = game.name
        price.text = context.getString(R.string.daily_price, game.dailyRent)
        cover.showSquareCover(game)
        cover.transitionName = coverTransitionName(game.id)
        note.text = entry.note
        note.isVisible = entry.note.isNotBlank()
        editNote.contentDescription = context.getString(R.string.wishlist_edit_game_note, game.name)
        remove.contentDescription = context.getString(R.string.cart_remove_item, game.name)
        details.setOnClickListener { open(game.id, cover) }
        editNote.setOnClickListener { edit(game.id) }
        note.setOnClickListener { edit(game.id) }
        remove.setOnClickListener { remove(game.id) }
        wishlistCart.isEnabled = row.inCart || row.canAdd
        wishlistCart.setText(
            when {
                row.inCart -> R.string.wishlist_view_cart
                row.canAdd -> R.string.wishlist_add_to_cart
                else -> R.string.wishlist_unavailable
            },
        )
        wishlistCart.setIconResource(
            when {
                row.inCart -> R.drawable.ic_cart_checked
                row.canAdd -> R.drawable.ic_cart_add
                else -> 0
            },
        )
        wishlistCart.contentDescription = context.getString(
            when {
                row.inCart -> R.string.catalog_game_in_cart
                row.canAdd -> R.string.catalog_add_game
                else -> R.string.wishlist_game_unavailable
            },
            game.name,
        )
        wishlistCart.setOnClickListener { cartAction(row) }
    }

    private object Diff : DiffUtil.ItemCallback<WishlistRow>() {
        override fun areItemsTheSame(old: WishlistRow, new: WishlistRow) =
            old.entry.scopeId == new.entry.scopeId && old.entry.gameId == new.entry.gameId

        override fun areContentsTheSame(old: WishlistRow, new: WishlistRow) = old == new
    }
}
