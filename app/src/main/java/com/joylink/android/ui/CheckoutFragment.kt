package com.joylink.android.ui

import android.os.Bundle
import android.view.View
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.radiobutton.MaterialRadioButton
import com.joylink.android.R
import com.joylink.android.data.CheckoutRequest
import com.joylink.android.data.OrderDetails
import com.joylink.android.data.RentalEstimate
import com.joylink.android.data.RentalOrdersRepository
import com.joylink.android.data.ShippingAddress
import com.joylink.android.databinding.FragmentCheckoutBinding
import kotlinx.coroutines.launch

class CheckoutFragment internal constructor(
    private val ordersOverride: RentalOrdersRepository?,
) : Fragment(R.layout.fragment_checkout) {
    constructor() : this(null)

    private var selectedAddressId: String? = null
    private var addressCustomer: String? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        if (savedInstanceState != null) {
            selectedAddressId = savedInstanceState.getString(ADDRESS_ID)
            addressCustomer = savedInstanceState.getString(ADDRESS_CUSTOMER)
        }
        val binding = FragmentCheckoutBinding.bind(view)
        val viewOwner = viewLifecycleOwner
        val activity = requireActivity() as MainActivity
        val orders = ordersOverride ?: activity.rentalOrders
        val gameId = arguments?.getString(GAME_ID)
        val gameName = arguments?.getString(GAME_NAME)
        val days = arguments?.getInt(RENTAL_DAYS) ?: 0
        val estimate = arguments?.getString(ESTIMATE).orEmpty()
        var addresses: List<ShippingAddress>? = null
        var busy = false
        var readingAddresses = false
        var addressesFailed = false
        var message: Int? = null

        binding.header.orderScreenTitle.setText(R.string.checkout_title)
        binding.header.orderBack.setOnClickListener { parentFragmentManager.popBackStack() }
        binding.checkoutTotal.orderFactValue.setTextAppearance(R.style.Text_JoyLink_Price)
        binding.checkoutAddAddressButton.setOnClickListener { activity.openShippingAddress() }

        fun render() {
            if (viewOwner.lifecycle.currentState == Lifecycle.State.DESTROYED) return
            val state = orders.state.value
            val pending = state.attempt
            val showAddresses = state.customer != null && pending == null && gameId != null
            val rentalDays = pending?.request?.days ?: days.takeIf { gameId != null }
            val addressesEmpty = addresses?.isEmpty() == true
            binding.checkoutSummary.isVisible = gameId != null || pending != null
            binding.checkoutAddressSection.isVisible = showAddresses
            binding.checkoutGame.text = pending?.gameName ?: gameName.orEmpty()
            binding.checkoutGame.isVisible = binding.checkoutGame.text.isNotBlank()
            binding.checkoutTerms.text = rentalDays?.let { getString(R.string.checkout_days, it) }.orEmpty()
            binding.checkoutTerms.isVisible = rentalDays != null
            val total = estimate.takeIf { gameId != null && pending == null && it.isNotBlank() }
            binding.checkoutTotal.showFact(R.string.checkout_estimate_label, total?.let { getString(R.string.rental_currency, it) })
            binding.checkoutAddressState.showOrderMessage(when {
                readingAddresses -> R.string.checkout_addresses_loading
                addresses == null -> R.string.checkout_addresses_unavailable
                addressesEmpty -> R.string.checkout_addresses_empty
                else -> null
            })
            binding.checkoutAddAddressButton.isVisible = !addresses.isNullOrEmpty()
            binding.checkoutAddAddressButton.isEnabled = !busy
            for (index in 0 until binding.checkoutAddresses.childCount) {
                binding.checkoutAddresses.getChildAt(index).isEnabled = !busy
            }
            binding.checkoutMessage.showOrderMessage(message)
            binding.checkoutHint.showOrderMessage(when {
                state.customer == null -> null
                busy && !readingAddresses -> R.string.checkout_submitting
                pending?.orderId != null -> null
                pending != null -> R.string.checkout_pending_hint
                showAddresses && !addresses.isNullOrEmpty() && selectedAddressId != null -> R.string.checkout_submit_hint
                else -> null
            })
            binding.checkoutAction.setText(when {
                state.customer == null -> R.string.checkout_login
                pending?.orderId != null -> R.string.checkout_view_order
                pending != null -> R.string.checkout_retry_pending
                gameId == null -> R.string.checkout_view_orders
                addresses == null -> R.string.orders_retry
                addressesEmpty -> R.string.checkout_add_address
                else -> R.string.checkout_submit
            })
            binding.screenActions.isVisible = !readingAddresses
            binding.checkoutAction.isEnabled = !busy &&
                (!showAddresses || addresses == null || addressesEmpty || selectedAddressId != null)
        }

        fun showAddresses(list: List<ShippingAddress>) {
            val radio = binding.checkoutAddresses
            radio.setOnCheckedChangeListener(null)
            radio.clearCheck()
            radio.removeAllViews()
            val selected = list.firstOrNull { it.id == selectedAddressId }
                ?: list.firstOrNull { it.isDefault }
                ?: list.firstOrNull()
            selectedAddressId = selected?.id
            val ids = mutableMapOf<Int, String>()
            for (address in list) {
                val choice = (layoutInflater.inflate(R.layout.item_checkout_address, radio, false) as MaterialRadioButton).apply {
                    id = View.generateViewId()
                    text = getString(R.string.order_delivery_address, address.recipient, address.phone, address.address)
                }
                ids[choice.id] = address.id
                radio.addView(choice)
                if (address.id == selectedAddressId) radio.check(choice.id)
            }
            radio.setOnCheckedChangeListener { _, checked ->
                selectedAddressId = ids[checked]
                render()
            }
        }

        fun loadAddresses(customerId: String) {
            if (busy) return
            busy = true
            readingAddresses = true
            addressesFailed = false
            message = null
            render()
            viewOwner.lifecycleScope.launch {
                try {
                    rentalRequest({ error ->
                        message = error
                        addressesFailed = true
                    }) {
                        val list = orders.addresses(customerId)
                        if (orders.state.value.customer?.id == customerId) {
                            addresses = list
                            showAddresses(list)
                        }
                    }
                } finally {
                    busy = false
                    readingAddresses = false
                    render()
                }
            }
        }

        fun submit(request: suspend () -> OrderDetails) {
            busy = true
            message = null
            render()
            viewOwner.lifecycleScope.launch {
                try {
                    rentalRequest({ message = it }) {
                        val order = request()
                        if (viewOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                            activity.showCompletedOrder(order.summary.id)
                        }
                    }
                } finally {
                    busy = false
                    render()
                }
            }
        }

        binding.checkoutAction.setOnClickListener {
            if (busy) return@setOnClickListener
            val state = orders.state.value
            val customer = state.customer
            val pending = state.attempt
            val orderId = pending?.orderId
            val addressId = selectedAddressId
            when {
                customer == null -> activity.openLogin()
                orderId != null -> activity.showCompletedOrder(orderId)
                pending != null -> submit { orders.resumeOrder(customer.id) }
                gameId == null -> activity.showOrders()
                addresses == null -> loadAddresses(customer.id)
                addresses?.isEmpty() == true -> activity.openShippingAddress()
                addressId != null && days in RentalEstimate.allowedDays -> submit {
                    orders.placeOrder(customer.id, CheckoutRequest(gameId, days, addressId), gameName.orEmpty())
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
                orders.state.collect { state ->
                    val customerId = state.customer?.id
                    if (addressCustomer != customerId) {
                        addressCustomer = customerId
                        showAddresses(emptyList())
                        addresses = null
                        addressesFailed = false
                        message = null
                    }
                    if (customerId != null && gameId != null && state.attempt == null && addresses == null && !addressesFailed) {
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
    }

    internal companion object {
        private const val GAME_ID = "checkoutGameId"
        private const val GAME_NAME = "checkoutGameName"
        private const val RENTAL_DAYS = "checkoutDays"
        private const val ESTIMATE = "checkoutEstimate"
        private const val ADDRESS_ID = "checkoutAddressId"
        private const val ADDRESS_CUSTOMER = "checkoutAddressCustomer"

        fun start(
            gameId: String,
            gameName: String,
            estimate: RentalEstimate,
            orders: RentalOrdersRepository? = null,
        ) = CheckoutFragment(orders).apply {
            arguments = bundleOf(
                GAME_ID to gameId,
                GAME_NAME to gameName,
                RENTAL_DAYS to estimate.days,
                ESTIMATE to estimate.total.toPlainString(),
            )
        }
    }
}
