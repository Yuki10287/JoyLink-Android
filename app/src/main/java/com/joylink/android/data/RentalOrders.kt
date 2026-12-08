package com.joylink.android.data

internal data class CustomerAccount(val id: String, val name: String, val username: String, val email: String)

internal class Registration(val username: String, val password: String, val email: String, val nickname: String)

internal data class AddressDraft(val recipient: String, val phone: String, val address: String, val isDefault: Boolean? = null)

internal data class ShippingAddress(
    val id: String,
    val recipient: String,
    val phone: String,
    val address: String,
    val isDefault: Boolean,
)

internal data class CheckoutRequest(val gameIds: List<String>, val days: Int, val addressId: String)

internal data class CheckoutAttempt(
    val key: String,
    val request: CheckoutRequest,
    val gameName: String,
    val orderId: String? = null,
    val cartEntryKeys: List<String> = emptyList(),
    val games: List<OrderGame> = emptyList(),
)

internal data class RentalAccountState(
    val customer: CustomerAccount? = null,
    val attempt: CheckoutAttempt? = null,
)

internal data class OrderGame(val id: String?, val name: String, val coverUrl: String?)

internal data class OrderSummary(
    val id: String,
    val status: String,
    val games: List<OrderGame>,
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
    val returnTracking: String?,
    val cancelReason: String?,
    val refundAmount: String?,
)

internal enum class OrderAction(val endpoint: String, private vararg val allowedStatuses: String) {
    PAY("payment", "PENDING_PAYMENT"),
    CANCEL("cancellation", "PENDING_PAYMENT", "PENDING_SHIPMENT"),
    RECEIVE("receipt", "SHIPPED"),
    RETURN("return", "RENTING");

    fun isAvailable(status: String): Boolean = status in allowedStatuses
}

internal fun normalizeReturnTracking(input: String): String? = input.trim().takeIf { it.length in 1..255 }

internal enum class OrderStatusFilter {
    ALL, PENDING_PAYMENT, PENDING_SHIPMENT, SHIPPED, RENTING, RETURNING, COMPLETED, CANCELLED;

    fun includes(status: String): Boolean = this == ALL || name == status
}

internal data class OrdersPage(val orders: List<OrderSummary>, val hasMore: Boolean)
