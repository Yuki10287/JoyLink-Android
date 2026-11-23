package com.joylink.android.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.joylink.android.R
import com.joylink.android.data.WishlistEntry
import com.joylink.android.databinding.ItemWishlistBinding

class WishlistAdapter(private val open: (String) -> Unit, private val edit: (String) -> Unit, private val remove: (String) -> Unit) : ListAdapter<WishlistEntry, WishlistAdapter.Holder>(Diff) {
    class Holder(val binding: ItemWishlistBinding) : RecyclerView.ViewHolder(binding.root)
    init { stateRestorationPolicy = StateRestorationPolicy.PREVENT_WHEN_EMPTY }
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Holder(ItemWishlistBinding.inflate(LayoutInflater.from(parent.context), parent, false))
    override fun onBindViewHolder(holder: Holder, position: Int) = with(holder.binding) {
        val entry = getItem(position); val game = entry.game
        name.text = game.name; meta.text = "${game.categoryName} · ${game.playersLabel}"; price.text = "¥${game.dailyRent} /天"
        cover.showCover(game); cover.contentDescription = "查看${game.name}详情"
        note.text = entry.note.ifBlank { root.context.getString(R.string.note_empty) }
        editNote.contentDescription = "编辑${game.name}的备注"
        remove.contentDescription = "移除${game.name}"
        cover.setOnClickListener { open(game.id) }; name.setOnClickListener { open(game.id) }
        details.setOnClickListener { open(game.id) }; editNote.setOnClickListener { edit(game.id) }
        remove.setOnClickListener { remove(game.id) }
    }
    object Diff : DiffUtil.ItemCallback<WishlistEntry>() {
        override fun areItemsTheSame(old: WishlistEntry, new: WishlistEntry) = old.scopeId == new.scopeId && old.gameId == new.gameId
        override fun areContentsTheSame(old: WishlistEntry, new: WishlistEntry) = old == new
    }
}
