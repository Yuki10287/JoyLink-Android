package com.joylink.android

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.joylink.android.data.*
import com.joylink.android.ui.CheckoutViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.net.CookieManager
import java.net.URI
import java.security.MessageDigest
import java.security.cert.X509Certificate
import java.util.UUID
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/** Opt-in integration test. Only the emulator's host loopback and an explicitly pinned certificate are accepted. */
@RunWith(AndroidJUnit4::class)
class LocalBackendFlowTest {
    @Test fun realBackendCompletesMultiCartridgeRentalAndPaidCancellation() = runBlocking {
        val arguments = InstrumentationRegistry.getArguments()
        val base = arguments.getString("localBackend")
        assumeTrue("Requires an isolated local backend", base != null)
        require(Regex("https://10\\.0\\.2\\.2:[0-9]{1,5}").matches(requireNotNull(base)))
        val pin = requireNotNull(arguments.getString("localBackendPin"))
        require(Regex("[0-9a-f]{64}").matches(pin))
        val local = LocalConnection(base, pin)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val name = "local-backend-${UUID.randomUUID()}"
        val preferences = context.getSharedPreferences(name, Context.MODE_PRIVATE)
        val cartName = "$name-cart"
        val cart = RentalCart(context.getSharedPreferences(cartName, Context.MODE_PRIVATE))
        val firstSession = RentalOrdersRepository(preferences, RentalApi(local::connect), cart)
        val store = ViewModelStore()
        try {
            val username = "e2e_c_" + java.lang.Long.toHexString(System.nanoTime())
            val account = firstSession.register(Registration(username, "LocalTest123!", "customer@example.test", "Local customer"))
            val customer = account.id
            firstSession.signIn(username, "LocalTest123!")
            assertEquals(customer, firstSession.state.value.customer?.id)
            firstSession.updateProfile(customer, "Updated local customer", "updated@example.test")
            assertEquals("Updated local customer", firstSession.refreshProfile(customer).name)
            firstSession.changePassword(customer, "LocalTest123!", "ChangedTest123!")
            assertNull(firstSession.state.value.customer)
            firstSession.signIn(username, "ChangedTest123!")
            val defaultAddress = firstSession.addAddress(customer, AddressDraft("Local recipient", "13800000000", "Default delivery address", true))
            val selectedAddress = firstSession.addAddress(customer, AddressDraft("Other recipient", "13900000000", "Selected delivery address", false))
            firstSession.updateAddress(customer, selectedAddress.id, AddressDraft("Edited recipient", "13900000000", "Updated selected delivery", false))
            firstSession.changeDefaultAddress(customer, selectedAddress.id, true)
            firstSession.changeDefaultAddress(customer, defaultAddress.id, true)
            val removed = firstSession.addAddress(customer, AddressDraft("Temporary recipient", "13700000000", "Temporary address", false))
            firstSession.deleteAddress(customer, removed.id)
            assertEquals(2, firstSession.addresses(customer).size)
            firstSession.signOut(customer)

            for (id in listOf("1", "2", "99")) cart.add(game(id))
            val submittedKeys = cart.entries.value.filter { it.gameId != "99" }.map { it.key }
            val restoredSession = RentalOrdersRepository(preferences, RentalApi(local::connect), cart)
            val saved = SavedStateHandle(mapOf(
                "checkoutGameIds" to arrayListOf("1", "2"), "checkoutDays" to 7,
                "checkoutCartEntryKeys" to ArrayList(submittedKeys),
                "checkoutAddressCustomer" to customer, "checkoutAddressId" to selectedAddress.id,
            ))
            lateinit var checkout: CheckoutViewModel
            instrumentation.runOnMainSync {
                checkout = CheckoutViewModel(restoredSession, saved, MutableStateFlow(listOf(game("1"), game("2")))) { it }
                store.put("checkout", checkout)
            }
            assertNull(checkout.state.value.selectedAddressId)
            restoredSession.signIn(username, "ChangedTest123!")
            awaitState { checkout.state.value.addresses != null && !checkout.state.value.readingAddresses }
            assertEquals(selectedAddress.id, checkout.state.value.selectedAddressId)
            instrumentation.runOnMainSync { checkout.submit() }
            awaitState { !checkout.state.value.submitting }
            val created = requireNotNull(checkout.state.value.completedOrder) { "Checkout failed: ${checkout.state.value.message}" }
            val orderId = created.summary.id
            assertEquals("PENDING_PAYMENT", created.summary.status)
            assertEquals(listOf("1", "2"), created.summary.games.map { it.id })
            assertEquals("Updated selected delivery", created.address)
            assertEquals(0, "171.50".toBigDecimal().compareTo(created.summary.total.toBigDecimal()))
            assertEquals(listOf("99"), cart.entries.value.map { it.gameId })
            assertEquals(orderId, restoredSession.resumeOrder(customer).summary.id)
            assertEquals(1, restoredSession.listOrders(customer, 1).orders.size)
            restoredSession.acknowledgeOrder(customer, orderId)
            assertNull(restoredSession.state.value.attempt)
            assertEquals("PENDING_SHIPMENT", restoredSession.updateOrder(customer, orderId, OrderAction.PAY).summary.status)

            val admin = AdminSession(local)
            admin.signIn()
            assertEquals(1, admin.get("/games/1").getInt("availableStock"))
            assertEquals("SHIPPED", admin.post("/admin/orders/$orderId/shipment", JSONObject().put("tracking", "LOCAL-OUT-123")).getString("status"))
            val received = restoredSession.updateOrder(customer, orderId, OrderAction.RECEIVE)
            assertEquals("RENTING", received.summary.status)
            assertNotNull(received.returnDueAt)
            assertEquals("LOCAL-OUT-123", received.shippingTracking)
            val returning = restoredSession.updateOrder(customer, orderId, OrderAction.RETURN, "  LOCAL-RETURN-123  ")
            assertEquals("RETURNING", returning.summary.status)
            assertEquals("LOCAL-RETURN-123", returning.returnTracking)
            assertEquals("COMPLETED", admin.post("/admin/orders/$orderId/return-completion").getString("status"))
            val completed = restoredSession.order(customer, orderId)
            assertEquals("COMPLETED", completed.summary.status)
            assertEquals(0, "140.00".toBigDecimal().compareTo(requireNotNull(completed.refundAmount).toBigDecimal()))
            assertEquals(2, admin.get("/games/1").getInt("availableStock"))
            assertEquals(2, admin.get("/games/2").getInt("availableStock"))

            val second = restoredSession.placeOrder(customer, CheckoutRequest(listOf("1"), 7, selectedAddress.id), "Local cancellation")
            restoredSession.acknowledgeOrder(customer, second.summary.id)
            restoredSession.updateOrder(customer, second.summary.id, OrderAction.PAY)
            val cancelled = restoredSession.updateOrder(customer, second.summary.id, OrderAction.CANCEL)
            assertEquals("CANCELLED", cancelled.summary.status)
            assertEquals(0, "61.00".toBigDecimal().compareTo(requireNotNull(cancelled.refundAmount).toBigDecimal()))
            assertEquals(2, admin.get("/games/1").getInt("availableStock"))
            assertEquals(listOf(orderId), restoredSession.listOrders(customer, 1, OrderStatusFilter.COMPLETED).orders.map { it.id })
            assertEquals(listOf(second.summary.id), restoredSession.listOrders(customer, 1, OrderStatusFilter.CANCELLED).orders.map { it.id })
            restoredSession.signOut(customer)
            val evidence = JSONObject().put("environment", "isolated local Spring Boot and MySQL; local mail stub")
                .put("completedOrderId", orderId).put("completedStatus", completed.summary.status).put("depositRefund", completed.refundAmount)
                .put("cancelledOrderId", second.summary.id).put("cancelledStatus", cancelled.summary.status).put("fullRefund", cancelled.refundAmount)
                .put("selectedAddressRestored", true).put("duplicateOrders", false).put("unsubmittedCartPreserved", true)
                .put("inventoryRestored", true)
            File(context.getExternalFilesDir(null), "local-backend-flow.json").writeText(evidence.toString(2))
        } finally {
            instrumentation.runOnMainSync { store.clear() }
            context.deleteSharedPreferences(name)
            context.deleteSharedPreferences(cartName)
        }
    }

    private fun game(id: String) = Game(id, "Local test cartridge $id", "", "Local test category", "", 1, 1, "zh-CN", "3.00", "40.00", 2, 0, 0)

    private fun awaitState(ready: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 15000
        do {
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            if (ready()) return
            Thread.sleep(25)
        } while (System.currentTimeMillis() < deadline)
        assertTrue("Expected local backend state did not arrive", ready())
    }

    private class LocalConnection(private val base: String, pin: String) {
        private val ssl = SSLContext.getInstance("TLS").apply {
            init(null, arrayOf<TrustManager>(object : X509TrustManager {
                override fun getAcceptedIssuers() = emptyArray<X509Certificate>()
                override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) = error("Not a client certificate endpoint")
                override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
                    val certificate = chain.first()
                    certificate.checkValidity()
                    val actual = MessageDigest.getInstance("SHA-256").digest(certificate.encoded).joinToString("") { "%02x".format(it) }
                    check(actual == pin) { "Local server certificate differs from the test configuration" }
                }
            }), null)
        }
        fun connect(uri: URI): HttpsURLConnection {
            val target = URI(base + uri.rawPath + (uri.rawQuery?.let { "?$it" } ?: ""))
            return (target.toURL().openConnection() as HttpsURLConnection).apply {
                sslSocketFactory = ssl.socketFactory
                hostnameVerifier = javax.net.ssl.HostnameVerifier { hostname, _ -> hostname == "10.0.2.2" }
                connectTimeout = 10000
                readTimeout = 15000
                instanceFollowRedirects = false
            }
        }
    }

    private class AdminSession(private val local: LocalConnection) {
        private val cookies = CookieManager()
        fun signIn() {
            request("GET", "/auth/csrf")
            assertEquals("ADMIN", post("/auth/login", JSONObject().put("username", "local_e2e_admin").put("password", "LocalTest123!")).getString("role"))
            request("GET", "/auth/csrf")
        }
        fun get(path: String) = request("GET", path).getJSONObject("data")
        fun post(path: String, body: JSONObject = JSONObject()) = request("POST", path, body).getJSONObject("data")
        private fun request(method: String, path: String, body: JSONObject? = null): JSONObject {
            val uri = URI("https://local.test/api$path")
            val connection = local.connect(uri)
            try {
                connection.requestMethod = method
                cookies.get(uri, emptyMap()).forEach { (name, values) -> connection.setRequestProperty(name, values.joinToString("; ")) }
                if (method != "GET") cookies.cookieStore.cookies.firstOrNull { it.name == "XSRF-TOKEN" }?.let { connection.setRequestProperty("X-XSRF-TOKEN", it.value) }
                if (body != null) {
                    connection.doOutput = true
                    connection.setRequestProperty("Content-Type", "application/json")
                    connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                }
                val code = connection.responseCode
                cookies.put(uri, connection.headerFields)
                val response = (if (code in 200..299) connection.inputStream else connection.errorStream).bufferedReader().use { it.readText() }
                assertTrue("Local admin $method $path failed with $code: $response", code in 200..299)
                return JSONObject(response)
            } finally { connection.disconnect() }
        }
    }
}
