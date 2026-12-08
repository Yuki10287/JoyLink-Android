package com.joylink.android.data

import java.math.BigDecimal

internal class RentalEstimate private constructor(
    val days: Int,
    val dailyRent: BigDecimal,
    val deposit: BigDecimal,
) {
    val rent: BigDecimal = dailyRent.multiply(BigDecimal.valueOf(days.toLong()))
    val total: BigDecimal = rent.add(deposit)

    companion object {
        val allowedDays = 3..30
        private val pricePattern = Regex("[0-9]+(?:[.][0-9]+)?")

        fun calculate(dailyRent: String, deposit: String, days: Int): RentalEstimate? {
            if (days !in allowedDays) return null
            val dailyAmount = parsePrice(dailyRent) ?: return null
            val depositAmount = parsePrice(deposit) ?: return null
            return RentalEstimate(days, dailyAmount, depositAmount)
        }

        fun calculate(games: List<Game>, days: Int): RentalEstimate? {
            if (games.isEmpty() || days !in allowedDays) return null
            var dailyRent = BigDecimal.ZERO
            var deposit = BigDecimal.ZERO
            for (game in games) {
                dailyRent = dailyRent.add(parsePrice(game.dailyRent) ?: return null)
                deposit = deposit.add(parsePrice(game.deposit) ?: return null)
            }
            return RentalEstimate(days, dailyRent, deposit)
        }

        private fun parsePrice(text: String): BigDecimal? {
            val value = text.trim()
            if (!pricePattern.matches(value)) return null
            val amount = value.toBigDecimal()
            if (amount.stripTrailingZeros().scale() > 2) return null
            return amount.setScale(2)
        }
    }
}
