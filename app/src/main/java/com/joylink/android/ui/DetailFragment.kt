package com.joylink.android.ui

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.joylink.android.R
import com.joylink.android.databinding.FragmentDetailBinding
import kotlinx.coroutines.launch

class DetailFragment : Fragment() {
    private var _binding: FragmentDetailBinding? = null
    private val model: JoyLinkViewModel by activityViewModels { JoyLinkViewModel.Factory }
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View = FragmentDetailBinding.inflate(inflater, container, false).also { _binding = it }.root
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = requireNotNull(_binding)
        val id = requireArguments().getString("gameId") ?: return
        val activity = requireActivity() as MainActivity
        b.back.setOnClickListener { parentFragmentManager.popBackStack() }
        b.rent.setOnClickListener { activity.openRental(id) }
        b.editNote.setOnClickListener { activity.editNote(id) }
        var lastCover: String? = null
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.detail(id).collect { state ->
                    val game = state.game
                    b.missing.isVisible = game == null
                    b.details.isVisible = game != null
                    b.favorite.isVisible = game != null
                    b.screenActions.isVisible = game != null
                    if(game == null) { b.missing.setText(R.string.no_game); return@collect }
                    b.name.text = game.name
                    if(lastCover != game.coverUrl) { b.cover.showCover(game, animate = true); lastCover = game.coverUrl }
                    b.tags.text = getString(R.string.detail_tags, game.categoryName, game.playersLabel, game.languageLabel)
                    b.price.text = getString(R.string.daily_price, game.dailyRent)
                    b.deposit.text = getString(R.string.deposit_price, game.deposit)
                    val available = game.availableStock > 0
                    b.stock.text = if (available) getString(R.string.detail_stock, game.availableStock) else getString(R.string.detail_no_stock)
                    b.stock.setTextColor(b.root.context.getColor(if (available) R.color.green else R.color.muted))
                    b.stock.backgroundTintList = ColorStateList.valueOf(
                        b.root.context.getColor(if (available) R.color.green_soft else R.color.soft),
                    )
                    b.dataTime.text = getString(R.string.detail_saved_at, formatTime(game.savedAt))
                    b.description.text = game.description.ifBlank { getString(R.string.no_description) }
                    b.localOnly.isVisible = state.fromSnapshot
                    val saved = state.favorite != null
                    b.notePanel.isVisible = saved
                    b.note.isVisible = !state.favorite?.note.isNullOrBlank()
                    b.note.text = state.favorite?.note.orEmpty()
                    b.favorite.contentDescription = getString(if (saved) R.string.remove_wishlist else R.string.add_wishlist)
                    b.favorite.setIconResource(if (saved) R.drawable.ic_heart_filled else R.drawable.ic_heart)
                    b.favorite.setOnClickListener { if (saved) model.remove(id) else model.add(game) }
                    b.editNote.setText(if (state.favorite?.note.isNullOrBlank()) R.string.add_note else R.string.edit_note)
                }
            }
        }
    }
    override fun onDestroyView() { _binding = null; super.onDestroyView() }
}
