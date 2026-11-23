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
        val profile = request("POST", "/auth/login", credentials, csrf = true).getJSONObject("data")
        if (profile.getString("role") != "CUSTOMER") throw RentalApiException(403, "CUSTOMER_REQUIRED")
        refreshCsrf()
        return CustomerAccount(
            id = profile.getString("id"),
            name = profile.optString("nickname").ifBlank { profile.getString("username") },
        )
    }

    fun signOut() {
        write("POST", "/auth/logout")
    }

    fun clearSession() {
        cookies.cookieStore.removeAll()
    }

    fun addresses(): List<ShippingAddress> =
        request("GET", "/account/addresses").getJSONArray("data").objects(::address)

    fun addAddress(draft: AddressDraft): ShippingAddress {
        val body = JSONObject()
            .put("recipientName", draft.recipient)
            .put("phone", draft.phone)
            .put("addressText", draft.address)
        return address(write("POST", "/account/addresses", body).getJSONObject("data"))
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

    fun orders(page: Int): OrdersPage {
        val data = request("GET", "/orders?page=$page&pageSize=$ORDERS_PAGE_SIZE").getJSONObject("data")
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
        .put("gameIds", JSONArray().put(request.gameId))
        .put("rentalDays", request.days)
        .put("addressId", request.addressId)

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

    private fun orderDetails(json: JSONObject) = OrderDetails(
        summary = orderSummary(json, "items"),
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
