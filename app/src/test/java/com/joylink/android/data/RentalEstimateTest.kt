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
    fun rejectsInvalidDaysAndUnusableCataloguePrices() {
        assertNull(RentalEstimate.calculate("1.20", "228.00", 2))
        assertNull(RentalEstimate.calculate("1.20", "228.00", 31))
        assertNull(RentalEstimate.calculate("1.234", "228.00", 3))
        assertNull(RentalEstimate.calculate("1.20", "-228.00", 3))
        assertNull(RentalEstimate.calculate("1.20", "", 3))
    }
}
