package com.mersad.gold

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.mersad.gold.analyzer.InvoiceAnalyzer
import com.mersad.gold.analyzer.InvoiceAnalyzer.Kind
import com.mersad.gold.analyzer.InvoiceAnalyzer.ReferenceReliability
import com.mersad.gold.analyzer.InvoiceAnalyzer.Severity
import com.mersad.gold.analyzer.InvoiceAnalyzer.Status
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal

/**
 * قواعد السلامة الحسابية (A1) — منقولة من فرع `fix/critical-calculation-and-data-integrity`
 * للمحلل الجديد (مش للـValidationEngine القديم، لأنه هيتشال).
 *
 * القاعدة الحاكمة: أي مدخل غير صالح = **مفيش إجمالي**، ومفيش حالة «مكتمل».
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class IntegrityRulesTest {

    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private fun bd(v: String) = BigDecimal(v)

    private fun item(
        pieces: Int = 1,
        karat: Int = 21,
        gross: String? = "5",
        stonesKnown: Boolean = true,
        stones: String? = "0",
        gramPrice: String? = "5610",
        workmanship: String? = "1200",
        kind: Kind = Kind.WORKED
    ) = InvoiceAnalyzer.ItemInput(
        kind = kind, karat = karat, pieces = pieces,
        grossGrams = gross?.let { bd(it) },
        stonesKnown = stonesKnown, stonesGrams = stones?.let { bd(it) },
        gramPrice = gramPrice?.let { bd(it) }, workmanshipTotal = workmanship?.let { bd(it) }
    )

    private fun assertBlocked(r: InvoiceAnalyzer.ItemResult, reason: String) {
        assertTrue("$reason: لازم خطأ مانع — الرسائل: " + r.issues.map { it.message },
            r.issues.any { it.severity == Severity.ERROR })
        assertNull("$reason: مفيش إجمالي", r.total)
        // وزن ناقص تمامًا = «غير قابل للتحليل»، وباقي الأخطاء = «يحتاج مراجعة». الاتنين ممنوعين يبقوا «مكتمل».
        assertTrue("$reason: الحالة لازم تكون مراجعة أو غير قابلة للتحليل — كانت " + r.status,
            r.status == Status.NEEDS_REVIEW || r.status == Status.NOT_ANALYZABLE)
    }

    // ١) عدد قطع صفر أو سالب
    @Test
    fun zero_pieces_is_blocked() {
        assertBlocked(InvoiceAnalyzer.analyzeItem(ctx, item(pieces = 0)), "صفر قطع")
    }

    @Test
    fun negative_pieces_is_blocked() {
        assertBlocked(InvoiceAnalyzer.analyzeItem(ctx, item(pieces = -2)), "قطع بالسالب")
    }

    // ٢) وزن سالب أو صفر
    @Test
    fun zero_weight_is_blocked() {
        assertBlocked(InvoiceAnalyzer.analyzeItem(ctx, item(gross = "0")), "وزن صفر")
    }

    @Test
    fun negative_weight_is_blocked() {
        assertBlocked(InvoiceAnalyzer.analyzeItem(ctx, item(gross = "-5")), "وزن بالسالب")
    }

    // ٣) وزن فوق الحد
    @Test
    fun an_impossible_weight_is_blocked_not_just_warned() {
        assertBlocked(InvoiceAnalyzer.analyzeItem(ctx, item(gross = "250000")), "وزن مستحيل")
    }

    @Test
    fun a_big_but_possible_bar_is_not_blocked() {
        val r = InvoiceAnalyzer.analyzeItem(
            ctx,
            item(kind = Kind.BAR, karat = 24, gross = "1000", gramPrice = "6411", workmanship = "20")
        )
        assertNotNull("سبيكة ١ كجم حالة حقيقية", r.total)
        assertTrue(r.issues.none { it.severity == Severity.ERROR })
    }

    // ٤) الفصوص
    @Test
    fun negative_stones_are_blocked() {
        assertBlocked(InvoiceAnalyzer.analyzeItem(ctx, item(stones = "-1")), "فصوص بالسالب")
    }

    @Test
    fun stones_equal_to_the_gross_weight_are_blocked() {
        assertBlocked(InvoiceAnalyzer.analyzeItem(ctx, item(gross = "5", stones = "5")), "فصوص = الإجمالي")
    }

    @Test
    fun stones_greater_than_the_gross_weight_are_blocked() {
        assertBlocked(InvoiceAnalyzer.analyzeItem(ctx, item(gross = "5", stones = "7")), "فصوص > الإجمالي")
    }

    @Test
    fun stones_known_but_empty_is_blocked() {
        assertBlocked(InvoiceAnalyzer.analyzeItem(ctx, item(stonesKnown = true, stones = null)), "فصوص مؤكدة بدون وزن")
    }

    // ٥) الصافي = الإجمالي − الفصوص بالظبط (مفيش صافي بديل صامت)
    @Test
    fun the_net_weight_is_derived_from_gross_minus_stones_with_no_silent_override() {
        val r = InvoiceAnalyzer.analyzeItem(ctx, item(gross = "12", stones = "2"))
        assertEquals(bd("10"), r.netGrams)
        assertEquals(bd("10").multiply(bd("5610")).setScale(2), r.metalValue)
    }

    @Test
    fun a_fractional_weight_keeps_full_precision() {
        val r = InvoiceAnalyzer.analyzeItem(ctx, item(gross = "4.125", stones = "0.125", gramPrice = "5610"))
        assertEquals(bd("4.000"), r.netGrams)
    }

    // ٦) عيار مش في الجدول
    @Test
    fun a_karat_outside_the_table_is_blocked() {
        listOf(22, 20, 16, 14).forEach { k ->
            assertBlocked(InvoiceAnalyzer.analyzeItem(ctx, item(karat = k)), "عيار $k")
        }
    }

    @Test
    fun the_three_supported_karats_and_silver_are_not_blocked() {
        listOf(18, 21, 24).forEach { k ->
            val r = InvoiceAnalyzer.analyzeItem(ctx, item(karat = k))
            assertTrue("عيار $k مدعوم: " + r.issues.map { it.message }, r.total != null)
        }
        val silver = InvoiceAnalyzer.analyzeItem(ctx, item(kind = Kind.SILVER, karat = 0, gramPrice = "77"))
        assertTrue("الفضة مدعومة: " + silver.issues.map { it.message }, silver.total != null)
    }

    // ٧) منع النتيجة النهائية لما السعر غير متحقق أو المدخلات غلط
    @Test
    fun an_unverified_price_never_gives_a_complete_result() {
        val r = InvoiceAnalyzer.analyze(
            ctx, listOf(item()), bd("23814"), InvoiceAnalyzer.Mode.BUY, ReferenceReliability.ESTIMATED
        )
        assertTrue("مفيش «مكتمل» بسعر غير متحقق", r.status != Status.COMPLETE)
    }

    @Test
    fun one_bad_item_blocks_the_whole_invoice_total() {
        val inv = InvoiceAnalyzer.analyze(
            ctx,
            listOf(item(), item(gross = "-3")),
            bd("23814"),
            InvoiceAnalyzer.Mode.BUY
        )
        assertEquals(Status.NEEDS_REVIEW, inv.status)
        assertTrue(inv.issues.any { it.severity == Severity.ERROR })
    }

    // ٨) التقريب: ٨ خانات وسيطة، ومنزلتين للمبلغ
    @Test
    fun intermediate_division_keeps_eight_decimals() {
        assertEquals(8, InvoiceAnalyzer.INTERMEDIATE_SCALE)
        // مصنعية ١٠٠٠ على ٣ جم = 333.33333333 لكل جرام قبل أي تقريب مالي
        val perGram = bd("1000").divide(bd("3"), InvoiceAnalyzer.INTERMEDIATE_SCALE, java.math.RoundingMode.HALF_UP)
        assertEquals(bd("333.33333333"), perGram)
        val r = InvoiceAnalyzer.analyzeItem(ctx, item(gross = "3", stones = "0", gramPrice = "5610", workmanship = "1000"))
        assertEquals("المبلغ النهائي بمنزلتين", 2, r.total!!.scale())
    }
}
