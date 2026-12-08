package com.joylink.android.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.ImageView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.joylink.android.R
import com.joylink.android.data.GameCard
import com.joylink.android.databinding.ItemGameBinding

class GameAdapter(
    private val open: (String, ImageView) -> Unit,
    private val toggle: (GameCard) -> Unit,
    private val cartAction: (GameCard) -> Unit,
) : ListAdapter<GameCard, GameAdapter.Holder>(Diff) {
    class Holder(val binding: ItemGameBinding) : RecyclerView.ViewHolder(binding.root)
    init { stateRestorationPolicy = StateRestorationPolicy.PREVENT_WHEN_EMPTY }
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val binding = ItemGameBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        val holder = Holder(binding)
        binding.root.setOnClickListener { currentCard(holder)?.let { open(it.game.id, binding.cover) } }
        binding.favorite.setOnClickListener { currentCard(holder)?.let(toggle) }
        binding.quickCart.setOnClickListener { currentCard(holder)?.let(cartAction) }
        return holder
    }

    private fun currentCard(holder: Holder): GameCard? =
        holder.bindingAdapterPosition.takeIf { it != RecyclerView.NO_POSITION }?.let(::getItem)

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val row = getItem(position); val game = row.game
        with(holder.binding) {
            name.text = game.name; meta.text = "${game.categoryName} · ${game.playersLabel}"; price.text = "¥${game.dailyRent} /天"
            cover.showSquareCover(game)
            cover.contentDescription = "查看${game.name}详情"
            cover.transitionName = coverTransitionName(game.id)
        }
        bindActions(holder.binding, row)
    }

    override fun onBindViewHolder(holder: Holder, position: Int, payloads: MutableList<Any>) {
        if (payloads.isEmpty()) onBindViewHolder(holder, position)
        else bindActions(holder.binding, getItem(position))
    }

    private fun bindActions(binding: ItemGameBinding, row: GameCard) = with(binding) {
        favorite.setImageResource(if (row.favorite) R.drawable.ic_heart_filled else R.drawable.ic_heart)
        favorite.contentDescription = (if (row.favorite) "取消收藏" else "收藏") + row.game.name
        quickCart.isEnabled = row.inCart || row.game.availableStock > 0
        quickCart.alpha = if (quickCart.isEnabled) 1f else 0.55f
        quickCart.setImageResource(if (row.inCart) R.drawable.ic_cart_checked else R.drawable.ic_cart_add)
        quickCart.contentDescription = root.context.getString(
            when {
                row.inCart -> R.string.catalog_game_in_cart
                !quickCart.isEnabled -> R.string.catalog_game_sold_out
                else -> R.string.catalog_add_game
            },
            row.game.name,
        )
    }
    object Diff : DiffUtil.ItemCallback<GameCard>() {
        override fun areItemsTheSame(old: GameCard, new: GameCard) = old.game.id == new.game.id
        override fun areContentsTheSame(old: GameCard, new: GameCard) = sameCoverAndText(old, new) &&
            old.favorite == new.favorite && old.inCart == new.inCart &&
            (old.game.availableStock > 0) == (new.game.availableStock > 0)

        override fun getChangePayload(old: GameCard, new: GameCard): Any? = Unit.takeIf { sameCoverAndText(old, new) }

        private fun sameCoverAndText(old: GameCard, new: GameCard): Boolean {
            val before = old.game
            val after = new.game
            return before.name == after.name &&
                before.coverUrl == after.coverUrl && before.categoryName == after.categoryName &&
                before.minPlayers == after.minPlayers && before.maxPlayers == after.maxPlayers &&
                before.dailyRent == after.dailyRent
        }
    }
}
