package com.joylink.android.ui

import android.os.Bundle
import android.view.View
import androidx.core.os.bundleOf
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
import java.math.BigDecimal
import kotlinx.coroutines.launch

class RentalFragment : Fragment(R.layout.fragment_rental) {
    private val model: JoyLinkViewModel by activityViewModels { JoyLinkViewModel.Factory }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val binding = FragmentRentalBinding.bind(view)
        binding.back.setOnClickListener { parentFragmentManager.popBackStack() }

        val args = requireArguments()
        val gameName = args.getString(GAME_NAME)
        if (gameName != null) {
            showConfirmation(binding, gameName, args)
        } else {
            showEditor(binding, requireNotNull(args.getString(GAME_ID)))
        }
    }

    private fun showEditor(binding: FragmentRentalBinding, gameId: String) {
        var game: Game? = null
        var estimate: RentalEstimate? = null

        fun updateEstimate() {
            val days = binding.rentalDaysInput.text?.toString()?.trim()?.toIntOrNull()
                ?.takeIf { it in RentalEstimate.allowedDays }
            val currentGame = game
            estimate = if (days != null && currentGame != null) {
                RentalEstimate.calculate(currentGame.dailyRent, currentGame.deposit, days)
            } else {
                null
            }
            binding.rentalDaysLayout.error = if (days == null) {
                val allowedDays = RentalEstimate.allowedDays
                getString(R.string.rental_invalid_days, allowedDays.first, allowedDays.last)
            } else {
                null
            }
            binding.rentalStatus.isVisible = currentGame != null && days != null && estimate == null
            binding.rentalAction.isEnabled = estimate != null
            renderEstimate(binding, estimate)
        }

        binding.rentalDaysInput.setText(RentalEstimate.allowedDays.first.toString())
        binding.rentalDaysInput.doAfterTextChanged { updateEstimate() }
        binding.rentalAction.setOnClickListener { action ->
            val selection = estimate ?: return@setOnClickListener
            val name = game?.name ?: return@setOnClickListener
            action.isEnabled = false
            (requireActivity() as MainActivity).confirmRental(gameId, name, selection)
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.detail(gameId).collect { detail ->
                    game = detail.game
                    binding.rentalGameName.text = detail.game?.name ?: getString(R.string.no_game)
                    binding.rentalDaysInput.isEnabled = detail.game != null
                    updateEstimate()
                }
            }
        }
    }

    private fun showConfirmation(binding: FragmentRentalBinding, gameName: String, args: Bundle) {
        val estimate = RentalEstimate.calculate(
            dailyRent = args.getString(DAILY_RENT).orEmpty(),
            deposit = args.getString(DEPOSIT).orEmpty(),
            days = args.getInt(DAYS),
        )
        binding.rentalTitle.setText(R.string.rental_confirm_title)
        binding.rentalGameName.text = gameName
        binding.rentalDaysLayout.isVisible = false
        binding.rentalStatus.isVisible = estimate == null
        binding.rentalAction.setText(R.string.rental_edit_days)
        binding.rentalAction.isEnabled = true
        binding.rentalAction.setOnClickListener { parentFragmentManager.popBackStack() }
        val gameId = args.getString(GAME_ID)
        if (gameId != null && estimate != null) {
            binding.rentalCheckout.isVisible = true
            binding.rentalCheckout.setOnClickListener {
                (requireActivity() as MainActivity).openCheckout(gameId, gameName, estimate)
            }
        }
        renderEstimate(binding, estimate)
    }

    private fun renderEstimate(binding: FragmentRentalBinding, estimate: RentalEstimate?) {
        binding.rentalQuote.isVisible = estimate != null
        binding.rentalUnitPrice.isVisible = estimate != null
        if (estimate == null) return

        binding.rentalUnitPrice.text = getString(R.string.rental_unit_price, currency(estimate.dailyRent))
        binding.rentalRent.text = getString(R.string.rental_rent, estimate.days, currency(estimate.rent))
        binding.rentalDeposit.text = getString(R.string.rental_deposit, currency(estimate.deposit))
        binding.rentalTotal.text = getString(R.string.rental_total, currency(estimate.total))
    }

    private fun currency(amount: BigDecimal): String =
        getString(R.string.rental_currency, amount.toPlainString())

    companion object {
        private const val GAME_ID = "gameId"
        private const val GAME_NAME = "gameName"
        private const val DAYS = "days"
        private const val DAILY_RENT = "dailyRent"
        private const val DEPOSIT = "deposit"

        internal fun editor(gameId: String) = RentalFragment().apply {
            arguments = bundleOf(GAME_ID to gameId)
        }

        internal fun confirmation(gameId: String, gameName: String, estimate: RentalEstimate) = RentalFragment().apply {
            arguments = bundleOf(
                GAME_ID to gameId,
                GAME_NAME to gameName,
                DAYS to estimate.days,
                DAILY_RENT to estimate.dailyRent.toPlainString(),
                DEPOSIT to estimate.deposit.toPlainString(),
            )
        }
    }
}
