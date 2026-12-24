package com.mersad.gold

import com.mersad.gold.domain.MarketComparisonEngine
import com.mersad.gold.domain.MarketSample
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MarketComparisonTest {

    private val day: LocalDate = LocalDate.of(2026, 12, 18)

    private fun sample(wm: String, karat: Int = 21, weight: String = "10", daysAgo: Long = 30, region: String = "القاهرة") =
        MarketSample(
            karat = karat,
            netWeight = Fx.bd(weight),
            workType = "خاتم",
            designComplexity = "بسيط",
            region = region,
            transactionDate = day.minusDays(daysAgo),
            workmanshipPerGram = Fx.bd(wm)
        )

    @Test
    fun `fewer than five samples means insufficient data`() {
        val samples = listOf(sample("300"), sample("320"), sample("340"), sample("360"))
        val c = MarketComparisonEngine.compare(
            Fx.bd("350"), 21, Fx.bd("10"), "خاتم", "بسيط", "القاهرة", day, samples
        )
        assertFalse(c.available)
        assertEquals(MarketComparisonEngine.MSG_INSUFFICIENT, c.verdict)
        assertEquals(4, c.sampleCount)
    }

    @Test
    fun `five or more similar samples give average range and count`() {
        val samples = listOf(sample("300"), sample("320"), sample("340"), sample("360"), sample("380"))
        val c = MarketComparisonEngine.compare(
            Fx.bd("350"), 21, Fx.bd("10"), "خاتم", "بسيط", "القاهرة", day, samples
        )
        assertTrue(c.available)
        assertNotNull(c.average)
        assertEquals(0, Fx.bd("340").compareTo(c.average))
        assertEquals(0, Fx.bd("300").compareTo(c.min))
        assertEquals(0, Fx.bd("380").compareTo(c.max))
        assertEquals(5, c.sampleCount)
        assertEquals(MarketComparisonEngine.VERDICT_WITHIN, c.verdict)
        assertEquals("القاهرة", c.region)
        assertNotNull(c.lastUpdated)
    }

    @Test
    fun `above average is described objectively`() {
        val samples = listOf(sample("300"), sample("310"), sample("320"), sample("330"), sample("340"))
        val c = MarketComparisonEngine.compare(
            Fx.bd("450"), 21, Fx.bd("10"), "خاتم", "بسيط", "القاهرة", day, samples
        )
        assertTrue(c.available)
        assertEquals(MarketComparisonEngine.VERDICT_REVIEW, c.verdict)
        assertFalse(c.verdict.contains("غش"))
    }

    @Test
    fun `different karat and far weights are not compared`() {
        val samples = listOf(
            sample("300", karat = 18),
            sample("320", karat = 18),
            sample("340", karat = 18),
            sample("360", karat = 18),
            sample("380", karat = 18)
        )
        val c = MarketComparisonEngine.compare(
            Fx.bd("350"), 21, Fx.bd("10"), "خاتم", "بسيط", "القاهرة", day, samples
        )
        assertFalse(c.available)
    }

    @Test
    fun `old samples outside the window are excluded`() {
        val samples = listOf(
            sample("300", daysAgo = 400),
            sample("320", daysAgo = 500),
            sample("340", daysAgo = 600),
            sample("360", daysAgo = 700),
            sample("380", daysAgo = 800)
        )
        val c = MarketComparisonEngine.compare(
            Fx.bd("350"), 21, Fx.bd("10"), "خاتم", "بسيط", "القاهرة", day, samples
        )
        assertFalse(c.available)
    }
}
