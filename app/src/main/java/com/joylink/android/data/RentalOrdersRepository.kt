package com.joylink.android.data

import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.util.UUID

internal class RentalOrdersRepository(
    private val preferences: SharedPreferences,
    private val api: RentalApi = RentalApi(),
) {
    private val requests = Mutex()
    private val accountState = MutableStateFlow(RentalAccountState())
    val state = accountState.asStateFlow()

    suspend fun signIn(username: String, password: String) = serialized {
        try {
            val customer = api.signIn(username, password)
            accountState.value = RentalAccountState(customer, readAttempt(customer.id))
        } catch (failure: IOException) {
            resetSession()
            throw failure
        } catch (failure: JSONException) {
            resetSession()
            throw failure
        }
    }

    suspend fun signOut(customerId: String) = forCustomer(customerId) {
        try {
            api.signOut()
        } finally {
            resetSession()
        }
    }

    suspend fun addresses(customerId: String): List<ShippingAddress> = forCustomer(customerId, api::addresses)

    suspend fun addAddress(customerId: String, draft: AddressDraft): ShippingAddress = forCustomer(customerId) {
        api.addresses().firstOrNull {
            it.recipient == draft.recipient && it.phone == draft.phone && it.address == draft.address
        } ?: api.addAddress(draft)
    }

    suspend fun listOrders(customerId: String, page: Int): OrdersPage = forCustomer(customerId) {
        api.orders(page)
    }

    suspend fun order(customerId: String, orderId: String): OrderDetails = forCustomer(customerId) {
        api.order(orderId).also { checkOrder(customerId, it, orderId) }
    }

    suspend fun updateOrder(
        customerId: String,
        orderId: String,
        action: OrderAction,
        tracking: String? = null,
    ): OrderDetails = forCustomer(customerId) {
        api.updateOrder(orderId, action, tracking).also { checkOrder(customerId, it, orderId) }
    }

    suspend fun placeOrder(customerId: String, input: CheckoutRequest, gameName: String): OrderDetails =
        forCustomer(customerId) {
            if (accountState.value.attempt != null) throw RentalApiException(409, "PENDING_CHECKOUT")
            val attempt = CheckoutAttempt(UUID.randomUUID().toString(), input, gameName)
            saveAttempt(customerId, attempt)
            completeAttempt(customerId, attempt)
        }

    suspend fun resumeOrder(customerId: String): OrderDetails = forCustomer(customerId) {
        val attempt = accountState.value.attempt ?: throw RentalApiException(404, "RESOURCE_NOT_FOUND")
        completeAttempt(customerId, attempt)
    }

    suspend fun acknowledgeOrder(customerId: String, orderId: String) = forCustomer(customerId) {
        if (accountState.value.attempt?.orderId == orderId) saveAttempt(customerId, null)
    }

    private fun completeAttempt(customerId: String, attempt: CheckoutAttempt): OrderDetails {
        val existingOrderId = attempt.orderId ?: api.saveConfirmation(attempt)
        val order = if (existingOrderId != null) {
            api.order(existingOrderId)
        } else {
            try {
                api.createOrder(attempt)
            } catch (failure: RentalApiException) {
                if (failure.code in rejectedOrderCodes) saveAttempt(customerId, null)
                throw failure
            }
        }
        checkOrder(customerId, order, existingOrderId)
        saveAttempt(customerId, attempt.copy(orderId = order.summary.id))
        return order
    }

    private fun checkOrder(customerId: String, order: OrderDetails, expectedId: String?) {
        if (order.customerId != customerId) throw IOException("Order ownership differs from session")
        if (expectedId != null && order.summary.id != expectedId) throw IOException("Order ID differs from request")
    }

    private suspend fun <T> forCustomer(customerId: String, action: () -> T): T = serialized {
        if (accountState.value.customer?.id != customerId) {
            throw RentalApiException(401, "AUTHENTICATION_REQUIRED")
        }
        try {
            action()
        } catch (failure: RentalApiException) {
            if (failure.status == 401 || failure.code == "CSRF_TOKEN_INVALID") resetSession()
            throw failure
        }
    }

    private suspend fun <T> serialized(action: () -> T): T = withContext(Dispatchers.IO) {
        requests.withLock { action() }
    }

    private fun resetSession() {
        api.clearSession()
        accountState.value = RentalAccountState()
    }

    private fun saveAttempt(customerId: String, attempt: CheckoutAttempt?) {
        val editor = preferences.edit()
        if (attempt == null) {
            editor.remove(customerId)
        } else {
            val json = JSONObject()
                .put("key", attempt.key)
                .put("gameId", attempt.request.gameId)
                .put("days", attempt.request.days)
                .put("addressId", attempt.request.addressId)
                .put("gameName", attempt.gameName)
                .put("orderId", attempt.orderId ?: JSONObject.NULL)
            editor.putString(customerId, json.toString())
        }
        if (!editor.commit()) throw RentalApiException(0, "CHECKOUT_STORAGE_ERROR")
        accountState.value = accountState.value.copy(attempt = attempt)
    }

    private fun readAttempt(customerId: String): CheckoutAttempt? {
        val raw = preferences.getString(customerId, null) ?: return null
        val json = JSONObject(raw)
        val key = UUID.fromString(json.getString("key")).toString()
        return CheckoutAttempt(
            key,
            CheckoutRequest(json.getString("gameId"), json.getInt("days"), json.getString("addressId")),
            json.getString("gameName"),
            if (json.isNull("orderId")) null else json.getString("orderId"),
        )
    }

    private companion object {
        val rejectedOrderCodes = setOf(
            "GAME_NOT_RENTABLE", "INSUFFICIENT_STOCK", "RESOURCE_NOT_FOUND", "INVALID_REQUEST", "VALIDATION_FAILED",
        )
    }
}
