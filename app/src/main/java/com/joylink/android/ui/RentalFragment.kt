package com.joylink.android.ui

import android.os.Bundle
import android.view.View
import android.view.WindowManager
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.joylink.android.R
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.joylink.android.data.Game
import com.joylink.android.data.OrderGame
import com.joylink.android.data.RentalEstimate
import com.joylink.android.databinding.FragmentRentalBinding
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.map
import java.math.BigDecimal

class RentalFragment : BottomSheetDialogFragment(R.layout.fragment_rental) {
    private val model: JoyLinkViewModel by activityViewModels { JoyLinkViewModel.Factory }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val binding = FragmentRentalBinding.bind(view)
        val activity = requireActivity() as MainActivity
        val args = requireArguments()
        val gameId = args.getString(GAME_ID)
        val cartEntryKeys = args.getStringArrayList(CART_ENTRY_KEYS).orEmpty()
        val cartRental = cartEntryKeys.isNotEmpty()
        val selection = if (gameId != null) {
            model.detail(gameId).map { state ->
                listOfNotNull(state.game?.takeIf { !state.fromSnapshot && it.availableStock > 0 })
            }
        } else {
            model.cart.map { cart ->
                val rows = cart.rows.associateBy { it.entry.key }
                val games = cartEntryKeys.mapNotNull { key -> rows[key]?.takeIf { it.available }?.game }
                games.takeIf { it.size == cartEntryKeys.size }.orEmpty()
            }
        }
        val allowedDays = RentalEstimate.allowedDays
        val draft = gameId?.let(model::rentalDaysDraft) ?: args.getInt(RESTORED_DAYS, allowedDays.first).toString()
        val duration = RentalDaysEditor(binding.rentalDuration, draft)
        var games = emptyList<Game>()
        var estimate: RentalEstimate? = null

        binding.header.orderScreenTitle.setText(R.string.rental_title)
        binding.rentalHandle.isVisible = showsDialog
        binding.header.orderBack.setOnClickListener { if (showsDialog) dismiss() else parentFragmentManager.popBackStack() }
        binding.rentalTotal.orderFactValue.setTextAppearance(R.style.Text_JoyLink_Price)

        fun updateEstimate() {
            val days = duration.days
            val hasGames = games.isNotEmpty()
            estimate = days?.let { RentalEstimate.calculate(games, it) }
            duration.render(hasGames)
            binding.rentalStatus.showOrderMessage(
                R.string.rental_price_unavailable.takeIf { hasGames && days != null && estimate == null },
            )
            binding.rentalAction.isEnabled = estimate != null
            renderEstimate(binding, estimate)
        }

        duration.onValueChanged { value ->
            if (gameId != null) model.saveRentalDaysDraft(gameId, value)
            updateEstimate()
        }
        binding.rentalAction.setOnClickListener { action ->
            val quote = estimate ?: return@setOnClickListener
            action.isEnabled = false
            duration.finishEditing()
            if (showsDialog) dismiss()
            activity.openCheckout(games.map { OrderGame(it.id, it.name, it.coverUrl) }, quote, cartEntryKeys)
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                selection.collect { chosen ->
                    games = chosen
                    binding.rentalGameName.text = if (games.isNotEmpty()) games.joinToString("\n") { it.name }
                    else getString(if (cartRental) R.string.cart_selection_unavailable else R.string.no_game)
                    updateEstimate()
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val sheet = dialog as? BottomSheetDialog ?: return
        sheet.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        sheet.behavior.skipCollapsed = true
        sheet.behavior.state = BottomSheetBehavior.STATE_EXPANDED
    }

    private fun renderEstimate(binding: FragmentRentalBinding, estimate: RentalEstimate?) {
        binding.rentalQuote.isVisible = estimate != null
        if (estimate == null) return

        binding.rentalRent.orderFactLabel.text = getString(R.string.rental_rent_days, estimate.days)
        binding.rentalRent.orderFactValue.text = currency(estimate.rent)
        binding.rentalDeposit.showFact(R.string.order_label_deposit, currency(estimate.deposit))
        binding.rentalTotal.showFact(R.string.order_label_total, currency(estimate.total))
    }

    private fun currency(amount: BigDecimal): String =
        getString(R.string.rental_currency, amount.toPlainString())

    companion object {
        internal const val TAG = "rental-sheet"
        private const val GAME_ID = "gameId"
        private const val CART_ENTRY_KEYS = "cartEntryKeys"
        private const val RESTORED_DAYS = "days"

        internal fun forGame(gameId: String) = RentalFragment().apply {
            arguments = bundleOf(GAME_ID to gameId)
        }

    }
}
