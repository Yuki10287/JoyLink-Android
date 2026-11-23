package com.joylink.android.ui

import android.os.Bundle
import android.view.View
import androidx.core.os.bundleOf
import androidx.core.view.doOnPreDraw
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.joylink.android.R
import com.joylink.android.data.OrderDetails
import com.joylink.android.databinding.FragmentOrderDetailBinding
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class OrderDetailFragment : Fragment(R.layout.fragment_order_detail) {
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val binding = FragmentOrderDetailBinding.bind(view)
        val activity = requireActivity() as MainActivity
        val orders = activity.rentalOrders
        val orderId = requireNotNull(requireArguments().getString(ORDER_ID))
        binding.header.orderScreenTitle.setText(R.string.order_details_title)
        binding.header.orderBack.setOnClickListener { parentFragmentManager.popBackStack() }

        suspend fun load(customerId: String) {
            binding.orderDetailContent.isVisible = false
            binding.orderDetailMessage.showOrderMessage(R.string.orders_loading)
            binding.orderDetailRetry.isVisible = false
            rentalRequest({ error ->
                binding.orderDetailMessage.showOrderMessage(error)
                binding.orderDetailRetry.setText(R.string.orders_retry)
                binding.orderDetailRetry.isVisible = true
            }) {
                val order = orders.order(customerId, orderId)
                if (orders.state.value.customer?.id != customerId) return@rentalRequest
                showOrder(binding, order)
                if (orders.state.value.attempt?.orderId == orderId) {
                    binding.orderDetailContent.doOnPreDraw {
                        viewLifecycleOwner.lifecycleScope.launch {
                            rentalRequest(binding.orderDetailMessage::showOrderMessage) {
                                orders.acknowledgeOrder(customerId, orderId)
                            }
                        }
                    }
                }
            }
        }

        binding.orderDetailRetry.setOnClickListener {
            val customer = orders.state.value.customer
            if (customer == null) activity.openLogin()
            else viewLifecycleOwner.lifecycleScope.launch { load(customer.id) }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                orders.state.map { it.customer?.id }.distinctUntilChanged().collectLatest { id ->
                    if (id == null) {
                        binding.orderDetailContent.isVisible = false
                        binding.orderDetailMessage.showOrderMessage(R.string.account_required)
                        binding.orderDetailRetry.setText(R.string.account_login)
                        binding.orderDetailRetry.isVisible = true
                    } else {
                        load(id)
                    }
                }
            }
        }
    }

    private fun showOrder(binding: FragmentOrderDetailBinding, order: OrderDetails) {
        val summary = order.summary
        binding.orderDetailStatus.setText(orderStatusLabel(summary.status))
        binding.orderDetailNumber.text = getString(R.string.order_number, summary.id)
        binding.orderDetailGames.text = summary.gameNames.joinToString("、")
        binding.orderDetailAmounts.text = listOf(
            getString(R.string.rental_rent, summary.days, getString(R.string.rental_currency, summary.rent)),
            getString(R.string.rental_deposit, getString(R.string.rental_currency, summary.deposit)),
            getString(R.string.order_total, summary.total),
        ).joinToString("\n")
        binding.orderDetailDelivery.text = getString(R.string.order_delivery_address, order.recipient, order.phone, order.address)
        binding.orderDetailDates.text = buildList {
            add(getString(R.string.order_created_at, orderTime(summary.createdAt)))
            if (summary.status == "PENDING_PAYMENT") {
                add(getString(R.string.order_payment_due, orderTime(order.paymentDueAt)))
            }
            order.shippingTracking?.let { add(getString(R.string.order_shipment, it)) }
            order.returnDueAt?.let { add(getString(R.string.order_return_due, orderTime(it))) }
        }.joinToString("\n")
        binding.orderDetailMessage.showOrderMessage(null)
        binding.orderDetailContent.isVisible = true
    }

    internal companion object {
        private const val ORDER_ID = "orderId"

        fun show(orderId: String) = OrderDetailFragment().apply {
            arguments = bundleOf(ORDER_ID to orderId)
        }
    }
}
