package com.joylink.android.data

import java.io.Serializable
import java.math.BigDecimal

internal enum class PlayerRange(val min: Int, val max: Int) {
    SINGLE(1, 1), ONE_TO_TWO(1, 2), ONE_TO_FOUR(1, 4), ONE_TO_EIGHT(1, 8), TWO(2, 2), TWO_TO_EIGHT(2, 8),
}

internal enum class StockFilter { ALL, AVAILABLE, SOLD_OUT }

internal data class CatalogFilters(
    val categories: Set<String> = emptySet(),
    val languages: Set<String> = emptySet(),
    val playerRanges: Set<PlayerRange> = emptySet(),
    val stock: StockFilter = StockFilter.ALL,
) : Serializable {
    val count get() = categories.size + languages.size + playerRanges.size + if (stock == StockFilter.ALL) 0 else 1

    fun includes(game: Game): Boolean =
        (categories.isEmpty() || game.categoryName in categories) &&
            (languages.isEmpty() || game.languages.split(',').any { it in languages }) &&
            (playerRanges.isEmpty() || playerRanges.any { it.min == game.minPlayers && it.max == game.maxPlayers }) &&
            when (stock) {
                StockFilter.ALL -> true
                StockFilter.AVAILABLE -> game.availableStock > 0
                StockFilter.SOLD_OUT -> game.availableStock == 0
            }
}

internal enum class CatalogSort {
    DEFAULT, DAILY_RENT_ASC, DAILY_RENT_DESC, DEPOSIT_ASC, DEPOSIT_DESC;

    fun order(games: List<Game>): List<Game> {
        if (this == DEFAULT) return games
        val byRent = this == DAILY_RENT_ASC || this == DAILY_RENT_DESC
        val descending = this == DAILY_RENT_DESC || this == DEPOSIT_DESC
        return games.sortedWith(compareBy<Game, BigDecimal?>(nullsLast(naturalOrder())) { game ->
            val price = (if (byRent) game.dailyRent else game.deposit).toBigDecimalOrNull()
            if (descending) price?.negate() else price
        }.thenBy { it.id.toLongOrNull() ?: Long.MAX_VALUE }.thenBy { it.id })
    }
}
