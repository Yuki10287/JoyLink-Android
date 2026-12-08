package com.joylink.android.data

import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.util.UUID

internal class RentalOrdersRepository(
    private val preferences: SharedPreferences,
    private val api: RentalApi = RentalApi(),
    private val cart: RentalCart? = null,
) {
    private val requests = Mutex()
    private val accountState = MutableStateFlow(RentalAccountState())
    val state = accountState.asStateFlow()

    suspend fun register(input: Registration): CustomerAccount = serialized {
        if (accountState.value.customer != null) throw RentalApiException(409, "ACCOUNT_ALREADY_SIGNED_IN")
        api.register(input)
    }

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

    suspend fun refreshProfile(customerId: String): CustomerAccount = forCustomer(customerId) {
        storeProfile(customerId, api.profile())
    }

    suspend fun updateProfile(customerId: String, nickname: String, email: String): CustomerAccount = forCustomer(customerId) {
        storeProfile(customerId, api.updateProfile(nickname, email))
    }

    suspend fun changePassword(customerId: String, current: String, replacement: String) = forCustomer(customerId) {
        api.changePassword(current, replacement)
        resetSession()
    }

    suspend fun addresses(customerId: String): List<ShippingAddress> = forCustomer(customerId, api::addresses)

    suspend fun address(customerId: String, addressId: String): ShippingAddress = forCustomer(customerId) {
        api.address(addressId).also { if (it.id != addressId) throw IOException("Address ID differs from request") }
    }

    suspend fun addAddress(customerId: String, draft: AddressDraft): ShippingAddress = forCustomer(customerId) {
        val saved = api.addresses().firstOrNull {
            it.recipient == draft.recipient && it.phone == draft.phone && it.address == draft.address
        }
        when {
            saved == null -> api.addAddress(draft)
            draft.isDefault == true && !saved.isDefault -> api.setDefaultAddress(saved.id)
            else -> saved
        }
    }

    suspend fun updateAddress(customerId: String, addressId: String, draft: AddressDraft): ShippingAddress = forCustomer(customerId) {
        api.updateAddress(addressId, draft)
    }

    suspend fun deleteAddress(customerId: String, addressId: String) = forCustomer(customerId) {
        api.deleteAddress(addressId)
    }

    suspend fun changeDefaultAddress(customerId: String, addressId: String, isDefault: Boolean): ShippingAddress = forCustomer(customerId) {
        if (isDefault) api.setDefaultAddress(addressId) else {
            val current = api.address(addressId)
            if (current.isDefault) api.updateAddress(addressId, AddressDraft(current.recipient, current.phone, current.address, false))
            else current
        }
    }

    suspend fun listOrders(
        customerId: String,
        page: Int,
        status: OrderStatusFilter = OrderStatusFilter.ALL,
        overdueOnly: Boolean = false,
    ): OrdersPage = forCustomer(customerId) {
        api.orders(page, status, overdueOnly)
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

    suspend fun placeOrder(
        customerId: String,
        input: CheckoutRequest,
        gameName: String,
        cartEntryKeys: List<String> = emptyList(),
        games: List<OrderGame> = emptyList(),
    ): OrderDetails = forCustomer(customerId) {
        if (accountState.value.attempt != null) throw RentalApiException(409, "PENDING_CHECKOUT")
        if (input.gameIds.isEmpty() || input.gameIds.distinct().size != input.gameIds.size) {
            throw RentalApiException(400, "INVALID_REQUEST")
        }
        val attempt = CheckoutAttempt(UUID.randomUUID().toString(), input, gameName, cartEntryKeys = cartEntryKeys, games = games)
        saveAttempt(customerId, attempt)
        completeAttempt(customerId, attempt)
    }

    suspend fun resumeOrder(customerId: String): OrderDetails = forCustomer(customerId) {
        val attempt = accountState.value.attempt ?: throw RentalApiException(404, "RESOURCE_NOT_FOUND")
        completeAttempt(customerId, attempt)
    }

    suspend fun acknowledgeOrder(customerId: String, orderId: String) = forCustomer(customerId) {
        val attempt = accountState.value.attempt
        if (attempt?.orderId == orderId) {
            clearOrderedCartEntries(attempt)
            saveAttempt(customerId, null)
        }
    }

    private suspend fun completeAttempt(customerId: String, attempt: CheckoutAttempt): OrderDetails {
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
        clearOrderedCartEntries(attempt)
        return order
    }

    private suspend fun clearOrderedCartEntries(attempt: CheckoutAttempt) {
        if (attempt.cartEntryKeys.isNotEmpty()) cart?.remove(attempt.cartEntryKeys)
    }

    private fun checkOrder(customerId: String, order: OrderDetails, expectedId: String?) {
        if (order.customerId != customerId) throw IOException("Order ownership differs from session")
        if (expectedId != null && order.summary.id != expectedId) throw IOException("Order ID differs from request")
    }

    private fun storeProfile(customerId: String, profile: CustomerAccount): CustomerAccount {
        if (profile.id != customerId) throw IOException("Profile ownership differs from session")
        accountState.value = accountState.value.copy(customer = profile)
        return profile
    }

    private suspend fun <T> forCustomer(customerId: String, action: suspend () -> T): T = serialized {
        if (accountState.value.customer?.id != customerId) {
            throw RentalApiException(401, "AUTHENTICATION_REQUIRED")
        }
        try {
            action()
        } catch (failure: RentalApiException) {
            val unauthorized = failure.status == 401 && failure.code != "CURRENT_PASSWORD_INCORRECT"
            if (unauthorized || failure.code == "CSRF_TOKEN_INVALID") resetSession()
            throw failure
        }
    }

    private suspend fun <T> serialized(action: suspend () -> T): T = withContext(Dispatchers.IO) {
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
                .put("gameIds", JSONArray(attempt.request.gameIds))
                .put("days", attempt.request.days)
                .put("addressId", attempt.request.addressId)
                .put("gameName", attempt.gameName)
                .put("orderId", attempt.orderId ?: JSONObject.NULL)
                .put("cartEntryKeys", JSONArray(attempt.cartEntryKeys))
                .put("games", JSONArray(attempt.games.map { game ->
                    JSONObject().put("id", game.id).put("name", game.name).put("coverUrl", game.coverUrl)
                }))
            editor.putString(customerId, json.toString())
        }
        if (!editor.commit()) throw RentalApiException(0, "CHECKOUT_STORAGE_ERROR")
        accountState.value = accountState.value.copy(attempt = attempt)
    }

    private fun readAttempt(customerId: String): CheckoutAttempt? {
        val raw = preferences.getString(customerId, null) ?: return null
        val json = JSONObject(raw)
        val key = UUID.fromString(json.getString("key")).toString()
        val gameIds = json.optJSONArray("gameIds")?.strings() ?: listOf(json.getString("gameId"))
        val games = json.optJSONArray("games")?.let { savedGames ->
            List(savedGames.length()) { index ->
                val game = savedGames.getJSONObject(index)
                OrderGame(
                    game.optString("id").takeIf { it.isNotBlank() },
                    game.getString("name"),
                    game.optString("coverUrl").takeIf { it.isNotBlank() },
                )
            }
        }.orEmpty()
        return CheckoutAttempt(
            key,
            CheckoutRequest(gameIds, json.getInt("days"), json.getString("addressId")),
            json.getString("gameName"),
            if (json.isNull("orderId")) null else json.getString("orderId"),
            json.optJSONArray("cartEntryKeys")?.strings().orEmpty(),
            games,
        )
    }

    private fun JSONArray.strings() = List(length()) { getString(it) }

    private companion object {
        val rejectedOrderCodes = setOf(
            "GAME_NOT_RENTABLE", "INSUFFICIENT_STOCK", "RESOURCE_NOT_FOUND", "INVALID_REQUEST", "VALIDATION_FAILED",
        )
    }
}
