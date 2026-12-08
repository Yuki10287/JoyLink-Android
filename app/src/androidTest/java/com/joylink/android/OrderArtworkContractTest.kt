package com.joylink.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.joylink.android.data.RentalApi
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OrderArtworkContractTest {
    @Test
    fun joinsActualBackendArtworkByIdWithoutChangingTheRentalSnapshot() = runBlocking {
        val fixture = RentalHttpFixture()
        val items = JSONArray().put(item("9999", "Rented title"))
            .put(item("10000", "Second title")).put(item(null, "Deleted title"))
        val games = JSONArray().put(item("10000", "Second current title", "/media/games/second.jpg"))
            .put(item("9999", "Renamed title", "/media/games/new-catalogue-title.jpg"))
            .put(item(null, "Another deleted title", "/media/games/unrelated.jpg"))
        fixture.expect("GET", "/api/orders/72") { succeed(order().put("items", items).put("games", games)) }
        val details = RentalApi(fixture::connect).order("72")
        assertEquals(listOf("9999", "10000", null), details.summary.games.map { it.id })
        assertEquals("Rented title", details.summary.games[0].name)
        assertEquals("/media/games/new-catalogue-title.jpg", details.summary.games[0].coverUrl)
        assertEquals("/media/games/second.jpg", details.summary.games[1].coverUrl)
        assertNull(details.summary.games[2].coverUrl)
        fixture.assertConsumed()
    }

    @Test
    fun acceptsLegacyItemArtworkWhenTheSeparateGamesFieldIsAbsent() = runBlocking {
        val fixture = RentalHttpFixture()
        fixture.expect("GET", "/api/orders/72") {
            succeed(order().put("items", JSONArray().put(item("9999", "Legacy title", "/media/games/legacy.jpg"))))
        }
        assertEquals("/media/games/legacy.jpg", RentalApi(fixture::connect).order("72").summary.games.single().coverUrl)
        fixture.assertConsumed()
    }

    private fun item(id: String?, name: String, cover: String? = null) = JSONObject()
        .put("gameId", id ?: JSONObject.NULL).put("gameName", name).put("dailyRent", "3.00").put("deposit", "40.00")
        .apply { if (cover != null) put("coverUrl", cover) }
    private fun order() = JSONObject().put("id", "72").put("customerId", "9")
        .put("status", "PENDING_PAYMENT").put("rentalDays", 7)
        .put("rentAmount", "21.00").put("depositAmount", "40.00").put("totalAmount", "61.00")
        .put("createdAt", "2026-12-08T15:00:00").put("paymentDueAt", "2026-12-08T15:05:00")
        .put("recipientName", "Test recipient").put("phone", "13800000000").put("addressText", "Test address")
}
