package com.mersad.gold

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.mersad.gold.analyzer.InvoiceAnalyzer
import com.mersad.gold.analyzer.InvoiceAnalyzer.Kind
import com.mersad.gold.analyzer.InvoiceAnalyzer.Severity
import com.mersad.gold.analyzer.InvoiceAnalyzer.Status
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal

/**
 * A1 — فحص معقولية الأرقام في المحلل الجديد (منقول من `ValidationEngine` قبل إزالته):
 * رقم غلط من القراءة مش المفروض يطلع منه إجمالي.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AnalyzerPlausibilityTest {

    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private fun bd(v: String) = BigDecimal(v)

    private fun item(
        karat: Int = 21,
        gross: String = "5",
        gramPrice: String? = "5610",
        workmanship: String? = "1200",
        kind: Kind = Kind.WORKED
    ) = InvoiceAnalyzer.ItemInput(
        kind = kind, karat = karat, grossGrams = bd(gross),
        stonesKnown = true, stonesGrams = bd("0"),
        gramPrice = gramPrice?.let { bd(it) },
        workmanshipTotal = workmanship?.let { bd(it) }
    )

    @Test
    fun a_gram_price_below_the_plausible_range_blocks_the_total() {
        val r = InvoiceAnalyzer.analyzeItem(ctx, item(gramPrice = "5"))
        assertTrue(r.issues.any { it.severity == Severity.ERROR && it.message.contains("خارج المدى المعقول") })
        assertNull("مفيش إجمالي من رقم غلط", r.total)
        assertEquals(Status.NEEDS_REVIEW, r.status)
    }

    @Test
    fun a_gram_price_above_the_plausible_range_blocks_the_total() {
        val r = InvoiceAnalyzer.analyzeItem(ctx, item(gramPrice = "561000"))
        assertTrue(r.issues.any { it.severity == Severity.ERROR && it.message.contains("خارج المدى المعقول") })
        assertNull(r.total)
    }

    @Test
    fun a_normal_gram_price_is_not_flagged() {
        listOf("5610", "100", "100000").forEach { p ->
            val r = InvoiceAnalyzer.analyzeItem(ctx, item(gramPrice = p))
            assertTrue("سعر $p مش المفروض يتحذّر منه: " + r.issues.map { it.message },
                r.issues.none { it.message.contains("خارج المدى المعقول") })
        }
    }

    @Test
    fun an_implausible_worked_weight_is_a_clear_warning() {
        val r = InvoiceAnalyzer.analyzeItem(ctx, item(gross = "1000"))
        assertTrue(r.issues.any { it.severity == Severity.WARNING && it.message.contains("كبير على قطعة مشغول واحدة") })
    }

    @Test
    fun a_large_bar_is_not_treated_as_a_typo() {
        val r = InvoiceAnalyzer.analyzeItem(ctx, item(kind = Kind.BAR, karat = 24, gross = "1000", gramPrice = "6411", workmanship = "20"))
        assertTrue("السبائك الكبيرة طبيعية: " + r.issues.map { it.message },
            r.issues.none { it.message.contains("كبير على قطعة مشغول واحدة") })
    }

    /**
     * A7 — محسوم ومثبّت: الوزن اللي بيدخله المستخدم هو **إجمالي السطر**،
     * و«عدد القطع» بيوصف السطر وما بيضاعفش الوزن. الفواتير الحقيقية بتكتب الوزن الإجمالي
     * في عمود والقطع في عمود تاني، فده التعريف المتسق معاها.
     */
    @Test
    fun a7_weight_is_the_line_total_and_pieces_only_describe_it() {
        val threePieces = InvoiceAnalyzer.analyzeItem(
            ctx,
            InvoiceAnalyzer.ItemInput(karat = 21, pieces = 3, grossGrams = bd("12"),
                stonesKnown = true, stonesGrams = bd("0"), gramPrice = bd("5610"), workmanshipTotal = bd("1200"))
        )
        val onePiece = InvoiceAnalyzer.analyzeItem(
            ctx,
            InvoiceAnalyzer.ItemInput(karat = 21, pieces = 1, grossGrams = bd("12"),
                stonesKnown = true, stonesGrams = bd("0"), gramPrice = bd("5610"), workmanshipTotal = bd("1200"))
        )
        assertEquals("الوزن ١٢ جم = إجمالي السطر، مش ١٢ × ٣", bd("12"), threePieces.netGrams)
        assertEquals(onePiece.netGrams, threePieces.netGrams)
        assertEquals(onePiece.total, threePieces.total)
    }

    @Test
    fun the_whole_invoice_goes_to_review_when_one_item_has_a_bad_price() {
        val result = InvoiceAnalyzer.analyze(
            ctx,
            listOf(item(gramPrice = "5610"), item(gramPrice = "56")),
            mode = InvoiceAnalyzer.Mode.BUY
        )
        assertEquals(Status.NEEDS_REVIEW, result.status)
        assertTrue(result.issues.any { it.severity == Severity.ERROR })
    }
}
