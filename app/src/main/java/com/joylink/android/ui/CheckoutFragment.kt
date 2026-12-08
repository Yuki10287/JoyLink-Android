package com.joylink.android.ui

import android.animation.ValueAnimator
import android.os.Bundle
import android.transition.ChangeBounds
import android.transition.Fade
import android.transition.TransitionManager
import android.transition.TransitionSet
import android.view.View
import androidx.core.view.isVisible
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.joylink.android.R
import com.joylink.android.data.OrderGame
import com.joylink.android.data.RentalEstimate
import com.joylink.android.data.RentalOrdersRepository
import com.joylink.android.databinding.FragmentCheckoutBinding
import kotlinx.coroutines.launch

class CheckoutFragment internal constructor(
    private val ordersOverride: RentalOrdersRepository?,
) : Fragment(R.layout.fragment_checkout) {
    constructor() : this(null)
    private val model: CheckoutViewModel by viewModels {
        rentalViewModelFactory { app, saved ->
            CheckoutViewModel(ordersOverride ?: app.rentalOrders, saved, app.repository.games) { id ->
                app.getString(R.string.checkout_cartridge_without_title, id)
            }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val binding = FragmentCheckoutBinding.bind(view)
        val activity = requireActivity() as MainActivity
        val previewCovers = listOf(binding.checkoutCoverFirst.root, binding.checkoutCoverSecond.root, binding.checkoutCoverThird.root)
        var previewGames = emptyList<OrderGame>()
        var displayedRows = emptyList<OrderGame>()
        binding.header.orderScreenTitle.setText(R.string.checkout_title)
        binding.header.orderBack.setOnClickListener { parentFragmentManager.popBackStack() }
        binding.checkoutTotal.orderFactValue.setTextAppearance(R.style.Text_JoyLink_Price)

        fun renderCartridges(ui: CheckoutUiState) {
            val items = ui.games
            val rentalDays = ui.days
            val gamesExpanded = ui.gamesExpanded
            val multiple = items.size > 1
            binding.checkoutSummary.isVisible = items.isNotEmpty()
            binding.checkoutTerms.text = if (multiple) {
                getString(R.string.checkout_cart_terms, items.size, rentalDays)
            } else {
                getString(R.string.checkout_days, rentalDays)
            }
            binding.checkoutToggleGames.isVisible = multiple
            binding.checkoutToggleGames.setText(
                if (gamesExpanded) R.string.order_collapse_cartridges else R.string.order_expand_cartridges,
            )
            binding.checkoutPreview.isVisible = multiple && !gamesExpanded
            val preview = items.take(previewCovers.size)
            if (preview != previewGames) {
                previewGames = preview
                previewCovers.forEachIndexed { index, cover ->
                    val item = preview.getOrNull(index)
                    cover.isVisible = item != null
                    if (item != null) cover.showSquareCover(item.id, item.coverUrl)
                }
            }
            val hidden = items.size - preview.size
            binding.checkoutMoreGames.isVisible = hidden > 0
            binding.checkoutMoreGames.text = getString(R.string.checkout_more_cartridges, hidden)
            val rows = items.takeIf { gamesExpanded || !multiple }.orEmpty()
            binding.checkoutCartridges.isVisible = rows.isNotEmpty()
            if (rows != displayedRows) {
                displayedRows = rows
                binding.checkoutCartridges.showOrderCartridges(rows)
            }
        }

        fun render(ui: CheckoutUiState) {
            val state = ui.account
            val hasGames = ui.hasGames
            val addresses = ui.addresses
            val selectedAddressId = ui.selectedAddressId
            val submitting = ui.submitting
            val readingAddresses = ui.readingAddresses
            val rent = ui.rent
            val deposit = ui.deposit
            val pending = state.attempt
            val showAddresses = state.customer != null && pending == null && hasGames
            val selected = addresses?.firstOrNull { it.id == selectedAddressId }
            val addressesEmpty = addresses?.isEmpty() == true
            val busy = submitting || readingAddresses
            renderCartridges(ui)
            binding.checkoutAddressSection.isVisible = showAddresses
            binding.checkoutSectionGap.isVisible = showAddresses && binding.checkoutSummary.isVisible
            binding.checkoutRecipient.isVisible = selected != null
            binding.checkoutSelectedAddress.isVisible = selected != null
            if (selected != null) {
                binding.checkoutRecipient.text = getString(R.string.checkout_address_contact, selected.recipient, selected.phone)
                binding.checkoutSelectedAddress.text = selected.address
            }
            binding.checkoutChangeAddress.isVisible = selected != null
            binding.checkoutChangeAddress.isEnabled = !busy
            binding.checkoutAddressState.showOrderMessage(when {
                readingAddresses -> R.string.checkout_addresses_loading
                addresses == null -> R.string.checkout_addresses_unavailable
                addressesEmpty -> R.string.checkout_addresses_empty
                else -> null
            })

            val total = ui.total
            binding.checkoutTotal.showFact(R.string.checkout_estimate_label, total?.let { getString(R.string.rental_currency, it) })
            binding.checkoutFeeDetail.isVisible = total != null && rent != null && deposit != null
            if (rent != null && deposit != null) {
                binding.checkoutFeeDetail.text = getString(R.string.cart_fee_components, rent, deposit)
            }
            binding.checkoutMessage.showOrderMessage(ui.message)
            binding.checkoutHint.showOrderMessage(when {
                state.customer == null -> null
                submitting -> R.string.checkout_submitting
                pending?.orderId != null -> null
                pending != null -> R.string.checkout_pending_hint
                showAddresses && selected != null -> R.string.checkout_submit_hint
                else -> null
            })
            binding.checkoutAction.setText(when {
                state.customer == null -> R.string.checkout_login_continue
                pending?.orderId != null -> R.string.checkout_view_order
                pending != null -> R.string.checkout_retry_pending
                !hasGames -> R.string.checkout_view_orders
                readingAddresses -> R.string.checkout_addresses_loading
                addresses == null -> R.string.orders_retry
                addressesEmpty -> R.string.checkout_add_address
                else -> R.string.checkout_submit
            })
            binding.checkoutAction.isEnabled = !busy &&
                (!showAddresses || addresses == null || addressesEmpty || selected != null)
        }

        binding.checkoutToggleGames.setOnClickListener {
            if (ValueAnimator.areAnimatorsEnabled() && binding.checkoutBody.isLaidOut) {
                TransitionManager.beginDelayedTransition(binding.checkoutBody,
                    TransitionSet().addTransition(ChangeBounds()).addTransition(Fade()).setDuration(170L))
            }
            model.toggleGames()
        }
        binding.checkoutChangeAddress.setOnClickListener {
            val state = model.state.value
            val customer = state.account.customer ?: return@setOnClickListener
            val choices = state.addresses?.takeIf { it.isNotEmpty() } ?: return@setOnClickListener
            val manager = childFragmentManager
            if (!manager.isStateSaved && manager.findFragmentByTag(CheckoutAddressSheet.TAG) == null) {
                CheckoutAddressSheet.show(customer.id, choices, state.selectedAddressId).show(manager, CheckoutAddressSheet.TAG)
            }
        }
        childFragmentManager.setFragmentResultListener(CheckoutAddressSheet.RESULT, viewLifecycleOwner) { _, result ->
            val state = model.state.value
            val customerId = state.account.customer?.id ?: return@setFragmentResultListener
            if (result.getString(CheckoutAddressSheet.CUSTOMER_ID) != customerId ||
                state.account.attempt != null || state.submitting) return@setFragmentResultListener
            val id = result.getString(CheckoutAddressSheet.ADDRESS_ID)
            if (id == null) activity.openShippingAddress(selectForCheckout = true)
            else model.selectAddress(customerId, id)
        }
        binding.checkoutAction.setOnClickListener {
            val state = model.state.value
            if (state.submitting || state.readingAddresses) return@setOnClickListener
            val pending = state.account.attempt
            val orderId = pending?.orderId
            when {
                state.account.customer == null -> activity.openLogin()
                orderId != null -> activity.showOrders(orderId, ordersOverride = model.navigationOrders)
                pending != null -> model.submit()
                !state.hasGames -> activity.showOrders(ordersOverride = model.navigationOrders)
                state.addresses == null -> model.refreshAddresses()
                state.addresses.isEmpty() -> activity.openShippingAddress(selectForCheckout = true)
                else -> model.submit()
            }
        }
        parentFragmentManager.setFragmentResultListener(ShippingAddressFragment.RESULT, viewLifecycleOwner) { _, result ->
            result.getString(ShippingAddressFragment.CUSTOMER_ID)?.let { customerId ->
                model.addressSaved(customerId, result.getString(ShippingAddressFragment.ADDRESS_ID))
            }
        }
        var addressCustomer = model.state.value.account.customer?.id
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.state.collect { state ->
                    if (addressCustomer != state.account.customer?.id) {
                        addressCustomer = state.account.customer?.id
                        (childFragmentManager.findFragmentByTag(CheckoutAddressSheet.TAG) as? DialogFragment)?.dismissAllowingStateLoss()
                    }
                    render(state)
                    state.completedOrder?.takeUnless { parentFragmentManager.isStateSaved }?.let { order ->
                        activity.showOrders(order.summary.id, order, model.navigationOrders)
                        model.orderOpened()
                    }
                }
            }
        }
    }

    internal companion object {
        private const val GAME_ID = "checkoutGameId"
        private const val GAME_IDS = "checkoutGameIds"
        private const val GAME_TITLES = "checkoutGameTitles"
        private const val GAME_COVERS = "checkoutGameCovers"
        private const val CART_ENTRY_KEYS = "checkoutCartEntryKeys"
        private const val GAME_NAME = "checkoutGameName"
        private const val RENTAL_DAYS = "checkoutDays"
        private const val ESTIMATE = "checkoutEstimate"
        private const val RENT = "checkoutRent"
        private const val DEPOSIT = "checkoutDeposit"
        private const val ADDRESS_ID = "checkoutAddressId"
        private const val ADDRESS_CUSTOMER = "checkoutAddressCustomer"
        private const val GAMES_EXPANDED = "checkoutGamesExpanded"

        fun start(
            games: List<OrderGame>,
            estimate: RentalEstimate,
            orders: RentalOrdersRepository? = null,
            cartEntryKeys: List<String> = emptyList(),
        ) = CheckoutFragment(orders).apply {
            arguments = Bundle().apply {
                putStringArrayList(GAME_IDS, ArrayList(games.map { requireNotNull(it.id) }))
                putStringArrayList(GAME_TITLES, ArrayList(games.map { it.name }))
                putStringArrayList(GAME_COVERS, ArrayList(games.map { it.coverUrl.orEmpty() }))
                putStringArrayList(CART_ENTRY_KEYS, ArrayList(cartEntryKeys))
                putInt(RENTAL_DAYS, estimate.days)
                putString(ESTIMATE, estimate.total.toPlainString())
                putString(RENT, estimate.rent.toPlainString())
                putString(DEPOSIT, estimate.deposit.toPlainString())
            }
        }
    }
}
