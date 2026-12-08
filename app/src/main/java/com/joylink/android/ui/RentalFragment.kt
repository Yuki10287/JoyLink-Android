package com.joylink.android.ui

import android.os.Bundle
import android.view.View
import androidx.core.os.bundleOf
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.joylink.android.R
import com.joylink.android.data.Game
import com.joylink.android.data.RentalEstimate
import com.joylink.android.databinding.FragmentRentalBinding
import kotlinx.coroutines.launch
import java.math.BigDecimal

class RentalFragment : Fragment(R.layout.fragment_rental) {
    private val model: JoyLinkViewModel by activityViewModels { JoyLinkViewModel.Factory }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val binding = FragmentRentalBinding.bind(view)
        val activity = requireActivity() as MainActivity
        val args = requireArguments()
        val gameId = args.getString(GAME_ID) ?: return
        val allowedDays = RentalEstimate.allowedDays
        var game: Game? = null
        var estimate: RentalEstimate? = null

        binding.header.orderScreenTitle.setText(R.string.rental_title)
        binding.header.orderBack.setOnClickListener { parentFragmentManager.popBackStack() }
        binding.rentalDaysLayout.helperText = getString(R.string.rental_days_range, allowedDays.first, allowedDays.last)
        binding.rentalTotal.orderFactValue.setTextAppearance(R.style.Text_JoyLink_Price)
        binding.rentalDaysInput.setText(args.getInt(RESTORED_DAYS, allowedDays.first).toString())

        fun selectedDays() = binding.rentalDaysInput.text?.toString()?.trim()?.toIntOrNull()

        fun updateEstimate() {
            val days = selectedDays()?.takeIf { it in allowedDays }
            val currentGame = game
            estimate = if (days != null && currentGame != null) {
                RentalEstimate.calculate(currentGame.dailyRent, currentGame.deposit, days)
            } else {
                null
            }
            binding.rentalDaysLayout.error = if (days == null) {
                getString(R.string.rental_invalid_days, allowedDays.first, allowedDays.last)
            } else {
                null
            }
            binding.rentalMinus.isEnabled = currentGame != null && days != null && days > allowedDays.first
            binding.rentalPlus.isEnabled = currentGame != null && days != null && days < allowedDays.last
            binding.rentalDaysInput.isEnabled = currentGame != null
            binding.rentalStatus.showOrderMessage(
                R.string.rental_price_unavailable.takeIf { currentGame != null && days != null && estimate == null },
            )
            binding.rentalAction.isEnabled = estimate != null
            renderEstimate(binding, estimate)
        }

        fun changeDays(offset: Int) {
            val newDays = selectedDays()?.plus(offset)?.takeIf { it in allowedDays } ?: return
            binding.rentalDaysInput.setText(newDays.toString())
        }
        binding.rentalMinus.setOnClickListener { changeDays(-1) }
        binding.rentalPlus.setOnClickListener { changeDays(1) }
        binding.rentalDaysInput.doAfterTextChanged { updateEstimate() }
        binding.rentalAction.setOnClickListener { action ->
            val selection = estimate ?: return@setOnClickListener
            val name = game?.name ?: return@setOnClickListener
            action.isEnabled = false
            binding.rentalDaysInput.clearFocus()
            ViewCompat.getWindowInsetsController(binding.root)?.hide(WindowInsetsCompat.Type.ime())
            activity.openCheckout(gameId, name, selection)
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.detail(gameId).collect { detail ->
                    game = detail.game
                    binding.rentalGameName.text = detail.game?.name ?: getString(R.string.no_game)
                    updateEstimate()
                }
            }
        }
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
        private const val GAME_ID = "gameId"
        private const val RESTORED_DAYS = "days"

        internal fun forGame(gameId: String) = RentalFragment().apply {
            arguments = bundleOf(GAME_ID to gameId)
        }
    }
}
