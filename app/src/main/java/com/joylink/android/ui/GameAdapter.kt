package com.joylink.android.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.joylink.android.R
import com.joylink.android.data.GameCard
import com.joylink.android.databinding.ItemGameBinding

class GameAdapter(private val open: (String) -> Unit, private val toggle: (GameCard) -> Unit) : ListAdapter<GameCard, GameAdapter.Holder>(Diff) {
    class Holder(val binding: ItemGameBinding) : RecyclerView.ViewHolder(binding.root)
    init { stateRestorationPolicy = StateRestorationPolicy.PREVENT_WHEN_EMPTY }
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Holder(ItemGameBinding.inflate(LayoutInflater.from(parent.context), parent, false))
    override fun onBindViewHolder(holder: Holder, position: Int) {
        val row = getItem(position); val game = row.game
        with(holder.binding) {
            name.text = game.name; meta.text = "${game.categoryName} · ${game.playersLabel}"; price.text = "¥${game.dailyRent} /天"
            cover.showCover(game); cover.contentDescription = "查看${game.name}详情"
            cover.setOnClickListener { open(game.id) }; name.setOnClickListener { open(game.id) }
            favorite.setIconResource(if(row.favorite) R.drawable.ic_heart_filled else R.drawable.ic_heart)
            favorite.contentDescription = (if(row.favorite) "取消收藏" else "收藏") + game.name
            favorite.setOnClickListener { toggle(row) }
        }
    }
    object Diff : DiffUtil.ItemCallback<GameCard>() {
        override fun areItemsTheSame(old: GameCard, new: GameCard) = old.game.id == new.game.id
        override fun areContentsTheSame(old: GameCard, new: GameCard) = old == new
    }
}
