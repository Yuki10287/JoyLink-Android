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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.joylink.android.R
import com.joylink.android.data.CheckoutAttempt
import com.joylink.android.data.CheckoutRequest
import com.joylink.android.data.Game
import com.joylink.android.data.OrderDetails
import com.joylink.android.data.OrderGame
import com.joylink.android.data.RentalEstimate
import com.joylink.android.data.RentalOrdersRepository
import com.joylink.android.data.ShippingAddress
import com.joylink.android.databinding.FragmentCheckoutBinding
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class CheckoutFragment internal constructor(
    private val ordersOverride: RentalOrdersRepository?,
) : Fragment(R.layout.fragment_checkout) {
    constructor() : this(null)

    private var selectedAddressId: String? = null
    private var addressCustomer: String? = null
    private var gamesExpanded = false

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        if (savedInstanceState != null) {
            selectedAddressId = savedInstanceState.getString(ADDRESS_ID)
            addressCustomer = savedInstanceState.getString(ADDRESS_CUSTOMER)
            gamesExpanded = savedInstanceState.getBoolean(GAMES_EXPANDED)
        }
        val binding = FragmentCheckoutBinding.bind(view)
        val viewOwner = viewLifecycleOwner
        val activity = requireActivity() as MainActivity
        val orders = ordersOverride ?: activity.rentalOrders
        val args = arguments
        val gameIds = args?.getStringArrayList(GAME_IDS) ?: listOfNotNull(args?.getString(GAME_ID))
        val cartEntryKeys = args?.getStringArrayList(CART_ENTRY_KEYS).orEmpty()
        val savedTitles = args?.getStringArrayList(GAME_TITLES).orEmpty()
        val savedCovers = args?.getStringArrayList(GAME_COVERS).orEmpty()
        val bookedGames = gameIds.mapIndexedNotNull { index, id ->
            savedTitles.getOrNull(index)?.let { OrderGame(id, it, savedCovers.getOrNull(index)) }
        }
        val legacyName = args?.getString(GAME_NAME)
        val days = args?.getInt(RENTAL_DAYS) ?: 0
        val estimate = args?.getString(ESTIMATE).orEmpty()
        val rent = args?.getString(RENT)
        val deposit = args?.getString(DEPOSIT)
        val hasGames = gameIds.isNotEmpty()
        val previewCovers = listOf(binding.checkoutCoverFirst.root, binding.checkoutCoverSecond.root, binding.checkoutCoverThird.root)
        var catalogue = emptyMap<String, Game>()
        var previewGames = emptyList<OrderGame>()
        var displayedRows = emptyList<OrderGame>()
        var addresses: List<ShippingAddress>? = null
        var addressLoad: Job? = null
        var submitting = false
        var readingAddresses = false
        var addressesFailed = false
        var message: Int? = null

        binding.header.orderScreenTitle.setText(R.string.checkout_title)
        binding.header.orderBack.setOnClickListener { parentFragmentManager.popBackStack() }
        binding.checkoutTotal.orderFactValue.setTextAppearance(R.style.Text_JoyLink_Price)

        fun cartridges(pending: CheckoutAttempt?): List<OrderGame> {
            val ids = pending?.request?.gameIds ?: gameIds
            val snapshots = when {
                pending == null -> bookedGames
                pending.games.isNotEmpty() -> pending.games
                ids == gameIds -> bookedGames
                else -> emptyList()
            }.associateBy { it.id }
            val singleName = (pending?.gameName ?: legacyName)?.takeIf { ids.size == 1 && it.isNotBlank() }
            return ids.map { id ->
                val snapshot = snapshots[id]
                val catalogGame = catalogue[id]
                OrderGame(
                    id,
                    snapshot?.name ?: singleName ?: catalogGame?.name ?: getString(R.string.checkout_cartridge_without_title, id),
                    snapshot?.coverUrl?.takeIf { it.isNotBlank() } ?: catalogGame?.coverUrl,
                )
            }
        }

        fun renderCartridges(pending: CheckoutAttempt?) {
            val items = cartridges(pending)
            val rentalDays = pending?.request?.days ?: days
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

        fun render() {
            if (viewOwner.lifecycle.currentState == Lifecycle.State.DESTROYED) return
            val state = orders.state.value
            val pending = state.attempt
            val showAddresses = state.customer != null && pending == null && hasGames
            val selected = addresses?.firstOrNull { it.id == selectedAddressId }
            val addressesEmpty = addresses?.isEmpty() == true
            val busy = submitting || readingAddresses
            renderCartridges(pending)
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

            val total = estimate.takeIf { hasGames && pending == null && it.isNotBlank() }
            binding.checkoutTotal.showFact(R.string.checkout_estimate_label, total?.let { getString(R.string.rental_currency, it) })
            binding.checkoutFeeDetail.isVisible = total != null && rent != null && deposit != null
            if (rent != null && deposit != null) {
                binding.checkoutFeeDetail.text = getString(R.string.cart_fee_components, rent, deposit)
            }
            binding.checkoutMessage.showOrderMessage(message)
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

        fun loadAddresses(customerId: String) {
            if (submitting || readingAddresses) return
            readingAddresses = true
            addressesFailed = false
            message = null
            render()
            addressLoad = viewOwner.lifecycleScope.launch {
                try {
                    rentalRequest({ error ->
                        if (addressCustomer == customerId) {
                            message = error
                            addressesFailed = true
                        }
                    }) {
                        val list = orders.addresses(customerId)
                        if (orders.state.value.customer?.id == customerId) {
                            addresses = list
                            selectedAddressId = (list.firstOrNull { it.id == selectedAddressId }
                                ?: list.firstOrNull { it.isDefault }
                                ?: list.firstOrNull())?.id
                        }
                    }
                } finally {
                    if (addressCustomer == customerId) {
                        readingAddresses = false
                        render()
                    }
                }
            }
        }

        fun submit(request: suspend () -> OrderDetails) {
            submitting = true
            message = null
            render()
            viewOwner.lifecycleScope.launch {
                try {
                    rentalRequest({ message = it }) {
                        val order = request()
                        if (viewOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                            activity.showOrders(order.summary.id, order, ordersOverride)
                        }
                    }
                } finally {
                    submitting = false
                    render()
                }
            }
        }

        binding.checkoutToggleGames.setOnClickListener {
            if (ValueAnimator.areAnimatorsEnabled() && binding.checkoutBody.isLaidOut) {
                TransitionManager.beginDelayedTransition(
                    binding.checkoutBody, TransitionSet().addTransition(ChangeBounds()).addTransition(Fade()).setDuration(170L),
                )
            }
            gamesExpanded = !gamesExpanded
            render()
        }
        binding.checkoutChangeAddress.setOnClickListener {
            val customer = orders.state.value.customer ?: return@setOnClickListener
            val choices = addresses?.takeIf { it.isNotEmpty() } ?: return@setOnClickListener
            val manager = childFragmentManager
            if (addressCustomer == customer.id && !manager.isStateSaved &&
                manager.findFragmentByTag(CheckoutAddressSheet.TAG) == null
            ) {
                CheckoutAddressSheet.show(customer.id, choices, selectedAddressId).show(manager, CheckoutAddressSheet.TAG)
            }
        }
        childFragmentManager.setFragmentResultListener(CheckoutAddressSheet.RESULT, viewOwner) { _, result ->
            val customerId = orders.state.value.customer?.id ?: return@setFragmentResultListener
            if (result.getString(CheckoutAddressSheet.CUSTOMER_ID) != customerId ||
                orders.state.value.attempt != null || submitting
            ) return@setFragmentResultListener
            val id = result.getString(CheckoutAddressSheet.ADDRESS_ID)
            if (id == null) {
                activity.openShippingAddress(selectForCheckout = true)
            } else if (addresses == null || addresses?.any { it.id == id } == true) {
                selectedAddressId = id
                render()
            }
        }
        binding.checkoutAction.setOnClickListener {
            if (submitting || readingAddresses) return@setOnClickListener
            val state = orders.state.value
            val customer = state.customer
            val pending = state.attempt
            val orderId = pending?.orderId
            val addressId = selectedAddressId
            when {
                customer == null -> activity.openLogin()
                orderId != null -> activity.showOrders(orderId, ordersOverride = ordersOverride)
                pending != null -> submit { orders.resumeOrder(customer.id) }
                !hasGames -> activity.showOrders(ordersOverride = ordersOverride)
                addressCustomer != customer.id -> Unit
                addresses == null -> loadAddresses(customer.id)
                addresses?.isEmpty() == true -> activity.openShippingAddress(selectForCheckout = true)
                addressId != null && days in RentalEstimate.allowedDays && addresses?.any { it.id == addressId } == true -> {
                    val games = cartridges(null)
                    submit {
                        orders.placeOrder(
                            customer.id, CheckoutRequest(gameIds, days, addressId),
                            legacyName ?: games.joinToString("、") { it.name }, cartEntryKeys, games,
                        )
                    }
                }
            }
        }

        parentFragmentManager.setFragmentResultListener(ShippingAddressFragment.RESULT, viewOwner) { _, result ->
            val id = result.getString(ShippingAddressFragment.CUSTOMER_ID)
            if (id != null && id == orders.state.value.customer?.id) {
                addressCustomer = id
                selectedAddressId = result.getString(ShippingAddressFragment.ADDRESS_ID)
                addressesFailed = false
                loadAddresses(id)
            }
        }
        viewOwner.lifecycleScope.launch {
            viewOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    activity.model.repository.games.collect { games ->
                        catalogue = games.associateBy { it.id }
                        render()
                    }
                }
                orders.state.collect { state ->
                    val customerId = state.customer?.id
                    if (addressCustomer != customerId) {
                        addressCustomer = customerId
                        addressLoad?.cancel()
                        readingAddresses = false
                        selectedAddressId = null
                        addresses = null
                        addressesFailed = false
                        message = null
                        (childFragmentManager.findFragmentByTag(CheckoutAddressSheet.TAG) as? DialogFragment)
                            ?.dismissAllowingStateLoss()
                    }
                    if (customerId != null && hasGames && state.attempt == null && addresses == null && !addressesFailed) {
                        loadAddresses(customerId)
                    }
                    render()
                }
            }
        }
        render()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(ADDRESS_ID, selectedAddressId)
        outState.putString(ADDRESS_CUSTOMER, addressCustomer)
        outState.putBoolean(GAMES_EXPANDED, gamesExpanded)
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
