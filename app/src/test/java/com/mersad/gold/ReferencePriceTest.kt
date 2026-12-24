package com.mersad.gold

import com.mersad.gold.domain.Completeness
import com.mersad.gold.domain.GoldCalculator
import com.mersad.gold.domain.IssueCode
import com.mersad.gold.domain.ReferencePriceResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReferencePriceTest {

    // ١١. سعر مرجعي تاريخي غير متاح
    @Test
    fun `case11 no snapshots means price unavailable`() {
        val res = ReferencePriceResolver.resolve(emptyList(), 21, Fx.AT)
        assertFalse(res.available)
        assertNull(res.snapshot)
        assertEquals(ReferencePriceResolver.REASON_NO_SNAPSHOTS, res.reason)
    }

    // ١٥. محاولة إعادة تحليل فاتورة قديمة باستخدام سعر اليوم
    @Test
    fun `case15 todays price is never used for an old invoice`() {
        val oldInvoiceTime = Fx.AT.minusDays(30)
        val snapshots = listOf(Fx.ref21("6200", at = Fx.AT))
        val res = ReferencePriceResolver.resolve(snapshots, 21, oldInvoiceTime)
        assertFalse(res.available)
        assertTrue(res.onlyNewerPricesExist)
        assertEquals(ReferencePriceResolver.REASON_ONLY_NEWER, res.reason)

        val r = GoldCalculator.calculate(Fx.draft(reference = res.snapshot, issuedAt = oldInvoiceTime))
        assertEquals(Completeness.INSUFFICIENT_DATA, r.completeness)
        assertNull(r.goldValue)
        assertFalse(r.definitive)
    }

    @Test
    fun `matching snapshot at same time is used`() {
        val res = ReferencePriceResolver.resolve(listOf(Fx.ref21("5000")), 21, Fx.AT.plusHours(2))
        assertTrue(res.available)
        assertNotNull(res.snapshot)
        assertEquals("5000", res.snapshot!!.pricePerGram.toPlainString())
    }

    @Test
    fun `snapshot older than the window is rejected`() {
        val res = ReferencePriceResolver.resolve(listOf(Fx.ref21("5000")), 21, Fx.AT.plusHours(48), maxAgeHours = 24)
        assertFalse(res.available)
    }

    @Test
    fun `cross karat conversion is documented not silent`() {
        val snapshots = listOf(Fx.ref21("5000"))
        val res = ReferencePriceResolver.resolve(snapshots, 18, Fx.AT)
        assertTrue(res.available)
        assertEquals(21, res.convertedFromKarat)
        assertNotNull(res.reason)
        assertTrue(res.reason!!.contains("تحويل"))
    }

    // ١٠. تاريخ معاملة غير محدد
    @Test
    fun `case10 unknown transaction time blocks reference resolution`() {
        val draft = Fx.draft(issuedAt = null, reference = null)
        val (result, resolution) = GoldCalculator.resolveAndCalculate(draft, listOf(Fx.ref21()))
        assertNull(resolution)
        assertEquals(Completeness.INSUFFICIENT_DATA, result.completeness)
        assertTrue(result.issues.any { it.code == IssueCode.REFERENCE_PRICE_MISSING })
    }

    @Test
    fun `resolveAndCalculate picks historical snapshot and computes`() {
        val snapshots = listOf(
            Fx.ref21("4800", at = Fx.AT.minusDays(2)),
            Fx.ref21("5000", at = Fx.AT.minusHours(1)),
            Fx.ref21("6200", at = Fx.AT.plusDays(3))
        )
        val (result, resolution) = GoldCalculator.resolveAndCalculate(Fx.draft(reference = null), snapshots)
        assertNotNull(resolution)
        assertTrue(resolution!!.available)
        assertEquals("5000", resolution.snapshot!!.pricePerGram.toPlainString())
        assertEquals(Completeness.COMPLETE, result.completeness)
        assertEquals(0, Fx.bd("3500").compareTo(result.inferredWorkmanship))
    }
}
