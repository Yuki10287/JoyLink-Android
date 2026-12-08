package com.joylink.android.ui

import android.os.Bundle
import android.view.View
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.joylink.android.R
import com.joylink.android.data.OrderGame
import com.joylink.android.data.RentalEstimate
import com.joylink.android.databinding.FragmentCartBinding
import kotlinx.coroutines.launch

class CartFragment : Fragment(R.layout.fragment_cart) {
    private val model: JoyLinkViewModel by activityViewModels { JoyLinkViewModel.Factory }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val binding = FragmentCartBinding.bind(view)
        val activity = requireActivity() as MainActivity
        val adapter = CartAdapter(activity::openGame, model::selectCartEntry, model::removeCartEntry)
        val duration = RentalDaysEditor(binding.cartDuration, model.cartDaysDraft, showRange = false)
        var cart = CartState()
        var selection = emptyList<CartRow>()
        var estimate: RentalEstimate? = null

        binding.cartItems.layoutManager = LinearLayoutManager(requireContext())
        binding.cartItems.adapter = adapter
        binding.cartDiscover.setOnClickListener { activity.showCatalog() }

        fun renderEstimate() {
            val days = duration.days
            val quote = days?.let { RentalEstimate.calculate(selection.mapNotNull { row -> row.game }, it) }
            estimate = quote
            duration.render(selection.isNotEmpty())
            binding.cartSelected.text = getString(R.string.cart_selected, selection.size)
            val unavailable = selection.isNotEmpty() && days != null && quote == null
            binding.cartFees.isVisible = quote != null || unavailable
            binding.cartFees.text = if (quote != null) {
                getString(R.string.cart_fee_components, quote.rent.toPlainString(), quote.deposit.toPlainString())
            } else {
                getString(R.string.rental_price_unavailable)
            }
            binding.cartTotal.isVisible = quote != null
            binding.cartTotal.text = quote?.let { getString(R.string.cart_estimated_total, it.total.toPlainString()) }
            binding.cartRent.isEnabled = quote != null && !cart.updating
        }

        duration.onValueChanged { draft ->
            model.cartDaysDraft = draft
            renderEstimate()
        }
        binding.cartRent.setOnClickListener { action ->
            val quote = estimate ?: return@setOnClickListener
            if (!model.isCurrentCart(cart)) return@setOnClickListener
            action.isEnabled = false
            duration.finishEditing()
            activity.openCheckout(
                selection.map { OrderGame(it.entry.gameId, it.game?.name ?: it.entry.name, it.game?.coverUrl) },
                quote,
                selection.map { it.entry.key },
            )
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.cart.collect { state ->
                    cart = state
                    selection = state.selection
                    adapter.submitList(state.rows)
                    binding.cartEmpty.isVisible = state.rows.isEmpty()
                    binding.screenActions.isVisible = state.rows.isNotEmpty()
                    renderEstimate()
                }
            }
        }
    }
}
