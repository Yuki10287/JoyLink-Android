package com.joylink.android.ui

import android.animation.ValueAnimator
import android.content.res.ColorStateList
import android.os.Bundle
import android.transition.ChangeBounds
import android.transition.ChangeImageTransform
import android.transition.ChangeTransform
import android.transition.Fade
import android.transition.TransitionSet
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.doOnLayout
import androidx.core.view.doOnPreDraw
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.joylink.android.R
import com.joylink.android.databinding.FragmentDetailBinding
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

class DetailFragment : Fragment() {
    private var _binding: FragmentDetailBinding? = null
    private val model: JoyLinkViewModel by activityViewModels { JoyLinkViewModel.Factory }
    private var descriptionExpanded = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (arguments?.getString(COVER_TRANSITION) != null && ValueAnimator.areAnimatorsEnabled()) {
            sharedElementEnterTransition = coverTransition()
            sharedElementReturnTransition = coverTransition()
            enterTransition = Fade(Fade.IN).setDuration(180L)
            returnTransition = Fade(Fade.OUT).setDuration(160L)
            if (savedInstanceState == null) postponeEnterTransition(280L, TimeUnit.MILLISECONDS)
        }
    }

    private fun coverTransition() = TransitionSet()
        .addTransition(ChangeBounds())
        .addTransition(ChangeTransform())
        .addTransition(ChangeImageTransform())
        .setDuration(220L)


    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View = FragmentDetailBinding.inflate(inflater, container, false).also { _binding = it }.root
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = requireNotNull(_binding)
        val id = requireArguments().getString("gameId") ?: return
        val activity = requireActivity() as MainActivity
        val coverName = arguments?.getString(COVER_TRANSITION)
        b.cover.transitionName = coverName
        descriptionExpanded = savedInstanceState?.getBoolean(DESCRIPTION_EXPANDED) ?: descriptionExpanded
        b.back.setOnClickListener { parentFragmentManager.popBackStack() }
        b.rent.setOnClickListener { activity.openRental(id) }
        b.editNote.setOnClickListener { activity.editNote(id) }
        b.toggleDescription.setOnClickListener {
            descriptionExpanded = !descriptionExpanded
            updateDescriptionPreview(b)
        }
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
                    if (lastCover != game.coverUrl) {
                        if (coverName == null) b.cover.showCover(game, animate = true)
                        else b.cover.showCover(game, onReady = {
                            if (_binding === b) b.cover.doOnPreDraw { startPostponedEnterTransition() }
                        })
                        lastCover = game.coverUrl
                    }
                    b.tags.text = getString(R.string.detail_tags, game.categoryName, game.playersLabel, game.languageLabel)
                    b.price.text = getString(R.string.daily_price, game.dailyRent)
                    b.deposit.text = getString(R.string.deposit_price, game.deposit)
                    val available = game.availableStock > 0
                    b.rent.isEnabled = available && !state.fromSnapshot
                    b.addToCart.setText(if (state.inCart) R.string.open_cart else R.string.add_to_cart)
                    b.addToCart.isEnabled = state.inCart || (available && !state.fromSnapshot)
                    b.addToCart.setOnClickListener {
                        if (state.inCart) activity.showCart() else model.addToCart(game)
                    }
                    b.stock.text = if (available) getString(R.string.detail_stock, game.availableStock) else getString(R.string.detail_no_stock)
                    b.stock.setTextColor(b.root.context.getColor(if (available) R.color.green else R.color.muted))
                    b.stock.backgroundTintList = ColorStateList.valueOf(
                        b.root.context.getColor(if (available) R.color.green_soft else R.color.soft),
                    )
                    b.dataTime.text = getString(R.string.detail_saved_at, formatTime(game.savedAt))
                    b.dataTime.isVisible = state.fromSnapshot
                    val description = game.description.ifBlank { getString(R.string.no_description) }
                    if (b.description.text.toString() != description) {
                        b.description.text = description
                        updateDescriptionPreview(b)
                    }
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

    private fun updateDescriptionPreview(binding: FragmentDetailBinding) {
        binding.description.maxLines = if (descriptionExpanded) Int.MAX_VALUE else DESCRIPTION_PREVIEW_LINES
        binding.toggleDescription.setText(
            if (descriptionExpanded) R.string.detail_collapse_description else R.string.detail_expand_description,
        )
        binding.description.doOnLayout { text ->
            val layout = binding.description.layout
            val truncated = layout != null && layout.lineCount > 0 && layout.getEllipsisCount(layout.lineCount - 1) > 0
            binding.toggleDescription.isVisible = text.isVisible && (descriptionExpanded || truncated)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(DESCRIPTION_EXPANDED, descriptionExpanded)
    }

    override fun onDestroyView() { _binding = null; super.onDestroyView() }

    internal companion object {
        const val COVER_TRANSITION = "coverTransition"
        private const val DESCRIPTION_EXPANDED = "descriptionExpanded"
        private const val DESCRIPTION_PREVIEW_LINES = 4
    }
}
