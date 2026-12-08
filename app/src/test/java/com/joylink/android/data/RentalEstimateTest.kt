package com.joylink.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RentalEstimateTest {
    @Test
    fun addsOneDepositToTheExactRentalAmount() {
        val estimate = requireNotNull(RentalEstimate.calculate("1.20", "228.00", 3))

        assertEquals("3.60".toBigDecimal(), estimate.rent)
        assertEquals("228.00".toBigDecimal(), estimate.deposit)
        assertEquals("231.60".toBigDecimal(), estimate.total)
    }

    @Test
    fun acceptsZeroDepositAndKeepsTwoDecimalPlaces() {
        val estimate = requireNotNull(RentalEstimate.calculate("2.5000", "0", 30))

        assertEquals("2.50".toBigDecimal(), estimate.dailyRent)
        assertEquals("0.00".toBigDecimal(), estimate.deposit)
        assertEquals("75.00".toBigDecimal(), estimate.total)
    }

    @Test
    fun combinesRentAndDepositsForTheSameDuration() {
        val first = Game("1", "测试卡带", "", "", "", 1, 1, "zh-CN", "1.20", "228.00", 1, 0, 0)
        val second = first.copy(id = "4", dailyRent = "2.50", deposit = "40.00")
        val estimate = requireNotNull(RentalEstimate.calculate(listOf(first, second), 7))

        assertEquals("25.90".toBigDecimal(), estimate.rent)
        assertEquals("268.00".toBigDecimal(), estimate.deposit)
        assertEquals("293.90".toBigDecimal(), estimate.total)
        assertNull(RentalEstimate.calculate(listOf(first, second.copy(deposit = "")), 7))
    }

    @Test
    fun rejectsInvalidDaysAndUnusableCataloguePrices() {
        assertNull(RentalEstimate.calculate("1.20", "228.00", 2))
        assertNull(RentalEstimate.calculate("1.20", "228.00", 31))
        assertNull(RentalEstimate.calculate("1.234", "228.00", 3))
        assertNull(RentalEstimate.calculate("1.20", "-228.00", 3))
        assertNull(RentalEstimate.calculate("1.20", "", 3))
    }
}
