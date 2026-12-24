package com.mersad.gold

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.mersad.gold.analyzer.InvoiceAnalyzer
import com.mersad.gold.analyzer.InvoiceAnalyzer.ReferenceReliability
import com.mersad.gold.analyzer.InvoiceAnalyzer.Status
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal

/**
 * A3 — موثوقية المرجعية لازم تبان في النتيجة، مش تتساوى مع المرجعية المؤكدة.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReliabilityTest {

    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private fun bd(v: String) = BigDecimal(v)

    private fun ring() = listOf(
        InvoiceAnalyzer.ItemInput(
            name = "خاتم", karat = 21, grossGrams = bd("4"),
            stonesKnown = true, stonesGrams = bd("0"),
            gramPrice = bd("5610"), workmanshipTotal = bd("1200")
        )
    )

    @Test
    fun a_verified_reference_can_still_be_complete() {
        val r = InvoiceAnalyzer.analyze(ctx, ring(), bd("23814"), InvoiceAnalyzer.Mode.BUY, ReferenceReliability.VERIFIED)
        assertEquals(Status.COMPLETE, r.status)
        assertTrue(r.issues.none { it.message.contains("الأسعار المرجعية") })
    }

    @Test
    fun an_unconfirmed_reference_cannot_be_complete() {
        val r = InvoiceAnalyzer.analyze(ctx, ring(), bd("23814"), InvoiceAnalyzer.Mode.BUY, ReferenceReliability.ESTIMATED)
        assertEquals("النتيجة مبتفضلش مكتملة بمرجعية غير مؤكدة", Status.PARTIAL, r.status)
        assertTrue(r.issues.any { it.message.contains("غير مؤكدة") && it.message.contains("تقديرية") })
    }

    @Test
    fun a_stale_reference_is_a_warning_not_a_silent_pass() {
        val r = InvoiceAnalyzer.analyze(ctx, ring(), bd("23814"), InvoiceAnalyzer.Mode.BUY, ReferenceReliability.STALE)
        assertEquals(Status.PARTIAL, r.status)
        val issue = r.issues.firstOrNull { it.message.contains("قديمة") }
        assertTrue("لازم يبان كتحذير", issue != null && issue.severity == InvoiceAnalyzer.Severity.WARNING)
    }

    @Test
    fun an_error_still_wins_over_a_verified_reference() {
        val bad = listOf(InvoiceAnalyzer.ItemInput(karat = 21, grossGrams = bd("5"), stonesKnown = true, stonesGrams = bd("0"), gramPrice = bd("56")))
        val r = InvoiceAnalyzer.analyze(ctx, bad, null, InvoiceAnalyzer.Mode.BUY, ReferenceReliability.VERIFIED)
        assertEquals(Status.NEEDS_REVIEW, r.status)
    }

    @Test
    fun the_passport_carries_the_reliability_line() {
        val r = InvoiceAnalyzer.analyze(ctx, ring(), bd("23814"), InvoiceAnalyzer.Mode.BUY, ReferenceReliability.ESTIMATED)
        val p = com.mersad.gold.domain.DealPassportBuilder.build(
            InvoiceAnalyzer.Mode.BUY, r, com.mersad.gold.domain.PassportMeta(), "t"
        )
        val warnings = p.sections.firstOrNull { it.title == "الملاحظات والتحذيرات" }
        assertTrue("التحذير لازم يظهر في الجواز", warnings!!.notes.any { it.contains("غير مؤكدة") })
        assertEquals(Status.PARTIAL.label, p.statusLine)
    }
}
