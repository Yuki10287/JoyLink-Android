package com.joylink.android.ui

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
        b.back.setOnClickListener { parentFragmentManager.popBackStack() }
        b.rent.setOnClickListener { (requireActivity() as MainActivity).openRental(id) }
        var lastCover: String? = null
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.detail(id).collect { state ->
                    val game = state.game
                    b.missing.isVisible = game == null; b.details.isVisible = game != null
                    if(game == null) { b.missing.setText(R.string.no_game); return@collect }
                    b.name.text = game.name
                    if(lastCover != game.coverUrl) { b.cover.showCover(game, animate = true); lastCover = game.coverUrl }
                    b.tags.text = "Nintendo Switch  ·  ${game.categoryName}\n${game.playersLabel}  ·  ${game.languageLabel}"
                    b.price.text = "¥${game.dailyRent} /天"; b.deposit.text = "押金 ¥${game.deposit}"
                    b.stock.text = if(game.availableStock > 0) "参考库存 ${game.availableStock} 张" else "暂无库存"
                    b.dataTime.text = "资料保存于 ${formatTime(game.savedAt)}\n${getString(R.string.reference_price)}"
                    b.description.text = game.description.ifBlank { getString(R.string.no_description) }
                    b.localOnly.isVisible = state.fromSnapshot
                    b.notePanel.isVisible = !state.favorite?.note.isNullOrBlank()
                    b.note.text = state.favorite?.note.orEmpty()
                    b.favorite.setText(if(state.favorite == null) R.string.add_wishlist else R.string.saved_wishlist)
                    b.favorite.setIconResource(if(state.favorite == null) R.drawable.ic_heart else R.drawable.ic_heart_filled)
                    b.favorite.setOnClickListener { if(state.favorite == null) model.add(game) else (requireActivity() as MainActivity).showWishlist() }
                    b.editNote.isVisible = state.favorite != null
                    b.editNote.setText(if(state.favorite?.note.isNullOrBlank()) R.string.write_reason else R.string.edit_note)
                    b.editNote.setOnClickListener { (requireActivity() as MainActivity).editNote(id) }
                }
            }
        }
    }
    override fun onDestroyView() { _binding = null; super.onDestroyView() }
}
