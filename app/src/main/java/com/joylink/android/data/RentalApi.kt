package com.joylink.android.data

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.CookieManager
import java.net.CookiePolicy
import java.net.HttpURLConnection
import java.net.URI

internal class RentalApiException(val status: Int, val code: String) : IOException()

internal class RentalApi(
    private val connect: (URI) -> HttpURLConnection = { it.toURL().openConnection() as HttpURLConnection },
) {
    private val cookies = CookieManager(null, CookiePolicy.ACCEPT_ORIGINAL_SERVER)

    fun signIn(username: String, password: String): CustomerAccount {
        clearSession()
        refreshCsrf()
        val credentials = JSONObject().put("username", username).put("password", password)
        val customer = account(request("POST", "/auth/login", credentials, csrf = true).getJSONObject("data"), username)
        refreshCsrf()
        return customer
    }

    fun register(input: Registration): CustomerAccount {
        refreshCsrf()
        val body = JSONObject()
            .put("username", input.username)
            .put("password", input.password)
            .put("email", input.email)
        if (input.nickname.isNotBlank()) body.put("nickname", input.nickname)
        return account(write("POST", "/auth/register", body).getJSONObject("data"), input.username)
    }

    fun profile(): CustomerAccount = account(request("GET", "/account").getJSONObject("data"))

    fun updateProfile(nickname: String, email: String): CustomerAccount {
        val body = JSONObject().put("nickname", nickname).put("email", email)
        return account(write("PUT", "/account/profile", body).getJSONObject("data"))
    }

    fun changePassword(current: String, replacement: String) {
        val body = JSONObject().put("currentPassword", current).put("newPassword", replacement)
        write("PUT", "/account/password", body)
    }

    fun signOut() {
        write("POST", "/auth/logout")
    }

    fun clearSession() {
        cookies.cookieStore.removeAll()
    }

    fun addresses(): List<ShippingAddress> =
        request("GET", "/account/addresses").getJSONArray("data").objects(::address)

    fun address(id: String): ShippingAddress =
        address(request("GET", addressPath(id)).getJSONObject("data"))

    fun addAddress(draft: AddressDraft): ShippingAddress =
        address(write("POST", "/account/addresses", addressBody(draft)).getJSONObject("data"))

    fun updateAddress(id: String, draft: AddressDraft): ShippingAddress =
        address(write("PUT", addressPath(id), addressBody(draft)).getJSONObject("data"))

    fun setDefaultAddress(id: String): ShippingAddress =
        address(write("PUT", "${addressPath(id)}/default").getJSONObject("data"))

    fun deleteAddress(id: String) {
        write("DELETE", addressPath(id))
    }

    fun saveConfirmation(attempt: CheckoutAttempt): String? {
        val data = write("PUT", "/checkout-confirmations/${attempt.key}", checkout(attempt.request))
            .getJSONObject("data")
        if (data.getString("confirmationKey") != attempt.key) throw IOException("Invalid confirmation response")
        return data.nullableString("orderId")
    }

    fun createOrder(attempt: CheckoutAttempt): OrderDetails {
        val body = JSONObject()
            .put("confirmationKey", attempt.key)
            .put("content", checkout(attempt.request))
        return orderDetails(write("POST", "/orders", body).getJSONObject("data"))
    }

    fun orders(page: Int, status: OrderStatusFilter = OrderStatusFilter.ALL, overdueOnly: Boolean = false): OrdersPage {
        val path = buildString {
            append("/orders?page=$page&pageSize=$ORDERS_PAGE_SIZE")
            if (status != OrderStatusFilter.ALL) append("&status=").append(status.name)
            if (overdueOnly) append("&overdue=true")
        }
        val data = request("GET", path).getJSONObject("data")
        val rows = data.getJSONArray("list").objects { orderSummary(it, "games") }
        if (data.getInt("page") != page) throw IOException("Invalid orders page")
        return OrdersPage(rows, rows.isNotEmpty() && page.toLong() * ORDERS_PAGE_SIZE < data.getLong("total"))
    }

    fun order(id: String): OrderDetails =
        orderDetails(request("GET", orderPath(id)).getJSONObject("data"))

    fun updateOrder(id: String, action: OrderAction, tracking: String?): OrderDetails {
        val body = if (action == OrderAction.RETURN) {
            JSONObject().put("tracking", requireNotNull(tracking?.let(::normalizeReturnTracking)))
        } else {
            require(tracking == null)
            null
        }
        return orderDetails(write("POST", "${orderPath(id)}/${action.endpoint}", body).getJSONObject("data"))
    }

    private fun orderPath(id: String): String {
        require(id.isNotEmpty() && id.all { it in '0'..'9' })
        return "/orders/$id"
    }

    private fun addressPath(id: String): String {
        require(id.isNotEmpty() && id.all { it in '0'..'9' })
        return "/account/addresses/$id"
    }

    private fun refreshCsrf() {
        request("GET", "/auth/csrf")
    }

    private fun write(method: String, path: String, body: JSONObject? = null): JSONObject {
        try {
            return request(method, path, body, csrf = true)
        } catch (failure: RentalApiException) {
            if (failure.code != "CSRF_TOKEN_INVALID") throw failure
        }
        refreshCsrf()
        return request(method, path, body, csrf = true)
    }

    private fun request(method: String, path: String, body: JSONObject? = null, csrf: Boolean = false): JSONObject {
        val uri = URI.create("${CatalogApi.BASE_URL}/api$path")
        val connection = connect(uri)
        try {
            connection.requestMethod = method
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.connectTimeout = 10_000
            connection.readTimeout = 15_000
            connection.setRequestProperty("Accept", "application/json")
            for ((name, values) in cookies.get(uri, emptyMap())) {
                connection.setRequestProperty(name, values.joinToString("; "))
            }
            if (csrf) {
                val token = cookies.cookieStore.get(uri).firstOrNull { it.name == "XSRF-TOKEN" && !it.hasExpired() }
                    ?: throw RentalApiException(403, "CSRF_TOKEN_INVALID")
                connection.setRequestProperty("X-XSRF-TOKEN", token.value)
            }
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }

            val status = connection.responseCode
            cookies.put(uri, connection.headerFields.filterKeys { it != null })
            val success = status in 200..299
            val stream = if (success) connection.inputStream else connection.errorStream
            val payload = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            val envelope = try {
                JSONObject(payload)
            } catch (invalid: JSONException) {
                if (success) throw invalid
                throw RentalApiException(status, "")
            }
            val code = envelope.optString("code")
            if (!success || code != "SUCCESS") throw RentalApiException(status, code)
            return envelope
        } finally {
            connection.disconnect()
        }
    }

    private fun checkout(request: CheckoutRequest) = JSONObject()
        .put("gameIds", JSONArray(request.gameIds))
        .put("rentalDays", request.days)
        .put("addressId", request.addressId)

    private fun account(json: JSONObject, fallbackUsername: String = ""): CustomerAccount {
        if (json.getString("role") != "CUSTOMER") throw RentalApiException(403, "CUSTOMER_REQUIRED")
        val username = json.optString("username").ifBlank { fallbackUsername }
        return CustomerAccount(json.getString("id"), json.optString("nickname").ifBlank { username }, username, json.optString("email"))
    }

    private fun addressBody(draft: AddressDraft) = JSONObject()
        .put("recipientName", draft.recipient)
        .put("phone", draft.phone)
        .put("addressText", draft.address)
        .apply { draft.isDefault?.let { put("isDefault", it) } }

    private fun address(json: JSONObject) = ShippingAddress(
        id = json.getString("id"),
        recipient = json.getString("recipientName"),
        phone = json.getString("phone"),
        address = json.getString("addressText"),
        isDefault = json.getBoolean("isDefault"),
    )

    private fun orderSummary(json: JSONObject, gamesField: String) = OrderSummary(
        id = json.getString("id"),
        status = json.getString("status"),
        games = json.getJSONArray(gamesField).objects { game ->
            OrderGame(game.nullableString("gameId"), game.getString("gameName"), game.nullableString("coverUrl"))
        },
        days = json.getInt("rentalDays"),
        rent = json.getString("rentAmount"),
        deposit = json.getString("depositAmount"),
        total = json.getString("totalAmount"),
        createdAt = json.getString("createdAt"),
    )

    private fun orderDetailSummary(json: JSONObject): OrderSummary {
        // Order items are the rental snapshot; current artwork is returned separately in games.
        // Join by ID, since the two arrays need not have the same order.
        val covers = json.optJSONArray("games")?.objects { game ->
            game.nullableString("gameId") to game.nullableString("coverUrl")
        }.orEmpty().filter { it.first != null }.toMap()
        val summary = orderSummary(json, "items")
        return summary.copy(games = summary.games.map { game ->
            game.copy(coverUrl = covers[game.id]?.takeIf { it.isNotBlank() } ?: game.coverUrl)
        })
    }

    private fun orderDetails(json: JSONObject) = OrderDetails(
        summary = orderDetailSummary(json),
        customerId = json.getString("customerId"),
        recipient = json.getString("recipientName"),
        phone = json.getString("phone"),
        address = json.getString("addressText"),
        paymentDueAt = json.getString("paymentDueAt"),
        shippingTracking = json.nullableString("shippingTracking"),
        returnDueAt = json.nullableString("returnDueAt"),
        returnTracking = json.nullableString("returnTracking"),
        cancelReason = json.nullableString("cancelReason"),
        refundAmount = json.nullableString("refundAmount"),
    )

    private fun JSONObject.nullableString(key: String) = if (isNull(key)) null else getString(key)

    private fun <T> JSONArray.objects(decode: (JSONObject) -> T): List<T> =
        List(length()) { index -> decode(getJSONObject(index)) }

    private companion object {
        const val ORDERS_PAGE_SIZE = 20
    }
}
