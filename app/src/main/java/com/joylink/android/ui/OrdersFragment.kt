package com.joylink.android.ui

import android.os.Bundle
import android.view.View
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.joylink.android.R
import com.joylink.android.data.OrderSummary
import com.joylink.android.databinding.FragmentOrdersBinding
import kotlinx.coroutines.launch

class OrdersFragment : Fragment(R.layout.fragment_orders) {
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val binding = FragmentOrdersBinding.bind(view)
        val viewOwner = viewLifecycleOwner
        val activity = requireActivity() as MainActivity
        val orders = activity.rentalOrders
        val adapter = OrderAdapter(activity::openOrder)
        binding.ordersList.layoutManager = LinearLayoutManager(requireContext())
        binding.ordersList.adapter = adapter
        var displayedCustomer: String? = null
        var rows = emptyList<OrderSummary>()
        var currentPage = 0
        var hasMore = false
        var loading = false
        var message: Int? = null

        fun render() {
            if (viewOwner.lifecycle.currentState == Lifecycle.State.DESTROYED) return
            val state = orders.state.value
            val customer = state.customer
            val signedIn = customer != null
            binding.ordersGuest.isVisible = !signedIn
            binding.ordersAccountBar.isVisible = signedIn
            binding.ordersAccountName.text = customer?.name.orEmpty()
            binding.ordersList.isVisible = signedIn && displayedCustomer == customer?.id
            binding.ordersPendingButton.isVisible = signedIn && state.attempt != null
            binding.ordersMoreButton.isVisible = signedIn && hasMore
            binding.ordersMoreButton.isEnabled = !loading
            binding.ordersRefreshButton.isEnabled = !loading
            binding.ordersLogout.isEnabled = !loading
            binding.ordersMessage.showOrderMessage(if (signedIn) message else null)
        }

        fun fetch(reset: Boolean) {
            val customerId = orders.state.value.customer?.id ?: return
            if (loading) return
            val nextPage = if (reset) 1 else currentPage + 1
            loading = true
            message = if (rows.isEmpty()) R.string.orders_loading else null
            render()
            viewOwner.lifecycleScope.launch {
                try {
                    rentalRequest({ message = it }) {
                        val page = orders.listOrders(customerId, nextPage)
                        if (orders.state.value.customer?.id != customerId) return@rentalRequest
                        rows = if (reset) page.orders else (rows + page.orders).distinctBy { it.id }
                        currentPage = nextPage
                        hasMore = page.hasMore
                        message = if (rows.isEmpty()) R.string.orders_empty else null
                        adapter.submitList(rows)
                        if (reset) binding.ordersList.scrollToPosition(0)
                    }
                } finally {
                    loading = false
                    render()
                }
            }
        }

        binding.ordersLogin.setOnClickListener { activity.openLogin() }
        binding.ordersPendingButton.setOnClickListener { activity.openPendingCheckout() }
        binding.ordersRefreshButton.setOnClickListener { fetch(reset = true) }
        binding.ordersMoreButton.setOnClickListener { fetch(reset = false) }
        binding.ordersLogout.setOnClickListener {
            val customerId = orders.state.value.customer?.id ?: return@setOnClickListener
            loading = true
            render()
            viewOwner.lifecycleScope.launch {
                try {
                    rentalRequest({ message = it }) { orders.signOut(customerId) }
                } finally {
                    loading = false
                    render()
                }
            }
        }
        viewOwner.lifecycleScope.launch {
            viewOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                orders.state.collect { state ->
                    val customerId = state.customer?.id
                    if (customerId != displayedCustomer) {
                        displayedCustomer = customerId
                        rows = emptyList()
                        currentPage = 0
                        hasMore = false
                        message = null
                        adapter.submitList(null)
                        if (customerId != null) fetch(reset = true)
                    }
                    render()
                }
            }
        }
        render()
    }
}
