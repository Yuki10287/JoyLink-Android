package com.joylink.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogOptionsTest {
    private val game = Game("2", "卡带", "", "冒险", "", 1, 4, "en-US,zh-CN", "2.00", "20", 1, 0, 0)

    @Test
    fun matchesAnyChoiceWithinEachGroupAndEverySelectedGroup() {
        val filters = CatalogFilters(
            categories = setOf("冒险", "派对"),
            languages = setOf("zh-CN", "ja-JP"),
            playerRanges = setOf(PlayerRange.SINGLE, PlayerRange.ONE_TO_FOUR),
            stock = StockFilter.AVAILABLE,
        )
        assertTrue(filters.includes(game))
        assertTrue(filters.includes(game.copy(categoryName = "派对", minPlayers = 1, maxPlayers = 1, languages = "ja-JP")))
        assertFalse(filters.includes(game.copy(languages = "en-US")))
        assertFalse(filters.includes(game.copy(maxPlayers = 2)))
        assertFalse(filters.includes(game.copy(availableStock = 0)))
    }

    @Test
    fun sortsPricesNumericallyAndBreaksEqualPricesByGameId() {
        val expensive = game.copy(id = "8", dailyRent = "10.00", deposit = "3.00")
        val equal = game.copy(id = "10", dailyRent = "2.0", deposit = "29.00")
        val rows = listOf(equal, expensive, game)
        assertEquals(listOf("2", "10", "8"), CatalogSort.DAILY_RENT_ASC.order(rows).map { it.id })
        assertEquals(listOf("8", "2", "10"), CatalogSort.DAILY_RENT_DESC.order(rows).map { it.id })
        assertEquals(listOf("8", "2", "10"), CatalogSort.DEPOSIT_ASC.order(rows).map { it.id })
    }
}
