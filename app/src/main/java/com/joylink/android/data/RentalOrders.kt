package com.joylink.android.data

internal data class CustomerAccount(val id: String, val name: String)

internal data class AddressDraft(val recipient: String, val phone: String, val address: String)

internal data class ShippingAddress(
    val id: String,
    val recipient: String,
    val phone: String,
    val address: String,
    val isDefault: Boolean,
)

internal data class CheckoutRequest(val gameId: String, val days: Int, val addressId: String)

internal data class CheckoutAttempt(
    val key: String,
    val request: CheckoutRequest,
    val gameName: String,
    val orderId: String? = null,
)

internal data class RentalAccountState(
    val customer: CustomerAccount? = null,
    val attempt: CheckoutAttempt? = null,
)

internal data class OrderSummary(
    val id: String,
    val status: String,
    val gameNames: List<String>,
    val days: Int,
    val rent: String,
    val deposit: String,
    val total: String,
    val createdAt: String,
)

internal data class OrderDetails(
    val summary: OrderSummary,
    val customerId: String,
    val recipient: String,
    val phone: String,
    val address: String,
    val paymentDueAt: String,
    val shippingTracking: String?,
    val returnDueAt: String?,
)

internal data class OrdersPage(val orders: List<OrderSummary>, val hasMore: Boolean)
