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
 * فواتير مرجعية ثابتة (زي ما اتطلب): النتيجة الحسابية معروفة مقدمًا،
 * وأي تعديل في المحرك لازم يعدي على نفس المجموعة.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class InvoiceAnalyzerTest {

    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private fun bd(v: String) = BigDecimal(v)

    @Test
    fun single_ring_matching_a_published_row_is_complete() {
        val r = InvoiceAnalyzer.analyzeItem(
            ctx,
            InvoiceAnalyzer.ItemInput(
                name = "خاتم نصف جنيه", kind = Kind.WORKED, karat = 21,
                grossGrams = bd("4"), stonesKnown = true, stonesGrams = bd("0"), gramPrice = bd("5610"),
                workmanshipTotal = bd("1200")
            )
        )
        assertEquals(bd("22440.00"), r.metalValue)
        assertEquals(bd("6.00"), r.hallmark)
        assertEquals(bd("168.00"), r.vat)
        assertEquals(bd("23814.00"), r.total)
        assertEquals(bd("130"), r.referencePerGram)
        assertEquals(Status.COMPLETE, r.status)
    }

    @Test
    fun a_ring_at_a_weight_without_a_published_row_is_partial_and_says_why() {
        val r = InvoiceAnalyzer.analyzeItem(
            ctx,
            InvoiceAnalyzer.ItemInput(
                stonesKnown = true, stonesGrams = bd("0"),name = "خاتم", karat = 21, grossGrams = bd("5"),
                gramPrice = bd("5610"), workmanshipTotal = bd("1200"))
        )
        assertEquals(Status.PARTIAL, r.status)
        assertTrue(r.issues.any { it.message.contains("أقرب وزن") })
    }

    @Test
    fun unknown_stones_gives_a_warning_not_a_guess() {
        val r = InvoiceAnalyzer.analyzeItem(
            ctx,
            InvoiceAnalyzer.ItemInput(karat = 21, grossGrams = bd("5"), stonesKnown = false, gramPrice = bd("5610"), workmanshipTotal = bd("1200"))
        )
        assertTrue(r.issues.any { it.message.contains("الفصوص مش واضحة") })
        assertEquals(bd("5"), r.netGrams)
    }

    @Test
    fun known_stones_are_subtracted_before_everything() {
        val r = InvoiceAnalyzer.analyzeItem(
            ctx,
            InvoiceAnalyzer.ItemInput(
                karat = 21, grossGrams = bd("5"), stonesKnown = true, stonesGrams = bd("0.2"),
                gramPrice = bd("5610"), workmanshipTotal = bd("1200")
            )
        )
        assertEquals(bd("4.8"), r.netGrams)
        assertEquals(bd("26928.00"), r.metalValue)   // ٤.٨ × ٥٦١٠
    }

    @Test
    fun workmanship_per_gram_is_multiplied_by_net_gold_weight() {
        val r = InvoiceAnalyzer.analyzeItem(
            ctx,
            InvoiceAnalyzer.ItemInput(
                stonesKnown = true, stonesGrams = bd("0"),karat = 21, grossGrams = bd("4.8"), gramPrice = bd("5610"), workmanshipPerGram = bd("250"))
        )
        assertEquals(bd("1200.00"), r.workmanship)
    }

    @Test
    fun missing_gram_price_means_not_analyzable() {
        val r = InvoiceAnalyzer.analyzeItem(
            ctx,
            InvoiceAnalyzer.ItemInput(
                stonesKnown = true, stonesGrams = bd("0"),karat = 21, grossGrams = bd("5"), workmanshipTotal = bd("1200"))
        )
        assertEquals(Status.NOT_ANALYZABLE, r.status)
        assertNull(r.metalValue)
        assertTrue(r.issues.any { it.message.contains("سعر الجرام مش موجود") })
    }

    @Test
    fun stones_heavier_than_piece_is_an_error_not_a_silent_fix() {
        val r = InvoiceAnalyzer.analyzeItem(
            ctx,
            InvoiceAnalyzer.ItemInput(karat = 21, grossGrams = bd("5"), stonesKnown = true, stonesGrams = bd("6"),
                gramPrice = bd("5610"), workmanshipTotal = bd("500"))
        )
        assertEquals(Status.NEEDS_REVIEW, r.status)
        assertTrue(r.issues.any { it.severity == Severity.ERROR && it.message.contains("وزن الفصوص") })
    }

    @Test
    fun karat_18_is_judged_against_the_published_market_range() {
        val r = InvoiceAnalyzer.analyzeItem(
            ctx,
            InvoiceAnalyzer.ItemInput(
                stonesKnown = true, stonesGrams = bd("0"),karat = 18, grossGrams = bd("5"), gramPrice = bd("4809"), workmanshipTotal = bd("1250"))
        )
        assertEquals(bd("150"), r.rangeMin)
        assertEquals(bd("400"), r.rangeMax)
        assertEquals(InvoiceAnalyzer.RangeVerdict.IN_RANGE, r.rangeVerdict)
        assertEquals(bd("96.64"), r.officialAverage)
        assertTrue(r.issues.any { it.message.contains("متوسط محاسبي") })
        assertEquals(Status.COMPLETE, r.status)
    }

    @Test
    fun karat_18_below_and_above_the_range() {
        val low = InvoiceAnalyzer.analyzeItem(ctx, InvoiceAnalyzer.ItemInput(
                stonesKnown = true, stonesGrams = bd("0"),karat = 18, grossGrams = bd("5"), gramPrice = bd("4809"), workmanshipTotal = bd("400")))
        assertEquals(InvoiceAnalyzer.RangeVerdict.BELOW, low.rangeVerdict)
        val high = InvoiceAnalyzer.analyzeItem(ctx, InvoiceAnalyzer.ItemInput(
                stonesKnown = true, stonesGrams = bd("0"),karat = 18, grossGrams = bd("5"), gramPrice = bd("4809"), workmanshipTotal = bd("3000")))
        assertEquals(InvoiceAnalyzer.RangeVerdict.ABOVE, high.rangeVerdict)
    }

    @Test
    fun karat_18_has_no_reference_but_the_item_is_still_analyzed() {
        val r = InvoiceAnalyzer.analyzeItem(
            ctx,
            InvoiceAnalyzer.ItemInput(
                stonesKnown = true, stonesGrams = bd("0"),karat = 18, grossGrams = bd("5"), gramPrice = bd("4809"), workmanshipTotal = bd("900"))
        )
        assertNull("مفيش صف BTC لعيار ١٨", r.referenceTotal)
        assertEquals(bd("24045.00"), r.metalValue)
    }

    @Test
    fun reference_comes_from_the_same_karat_and_type_only() {
        val r = InvoiceAnalyzer.analyzeItem(
            ctx,
            InvoiceAnalyzer.ItemInput(
                stonesKnown = true, stonesGrams = bd("0"),name = "ربع جنيه", karat = 21, grossGrams = bd("2"),
                gramPrice = bd("5610"), workmanshipTotal = bd("200"))
        )
        assertEquals(bd("85"), r.referencePerGram)
        assertEquals(bd("170.00"), r.referenceTotal)
        assertEquals(bd("30.00"), r.referenceDiff)
    }

    @Test
    fun discount_is_subtracted_and_shown_separately() {
        val r = InvoiceAnalyzer.analyzeItem(
            ctx,
            InvoiceAnalyzer.ItemInput(
                stonesKnown = true, stonesGrams = bd("0"),karat = 21, grossGrams = bd("5"), gramPrice = bd("5610"),
                workmanshipTotal = bd("1200"), discount = bd("500"))
        )
        assertEquals(bd("500"), r.discount)
        assertEquals(bd("28925.50"), r.total)
    }

    @Test
    fun multi_item_invoice_sums_and_flags_a_total_mismatch() {
        val inv = InvoiceAnalyzer.analyze(
            ctx,
            listOf(
                InvoiceAnalyzer.ItemInput(
                stonesKnown = true, stonesGrams = bd("0"),karat = 21, grossGrams = bd("5"), gramPrice = bd("5610"), workmanshipTotal = bd("1200")),
                InvoiceAnalyzer.ItemInput(
                stonesKnown = true, stonesGrams = bd("0"),kind = Kind.BAR, karat = 24, grossGrams = bd("10"), gramPrice = bd("6411"), workmanshipTotal = bd("820"))
            ),
            statedInvoiceTotal = bd("1000")
        )
        assertEquals(2, inv.items.size)
        assertTrue(inv.issues.any { it.message.contains("مش مطابق لإجمالي الفاتورة") })
        assertEquals(Status.NEEDS_REVIEW, inv.status)
    }

    @Test
    fun changing_one_item_does_not_change_the_other() {
        val a = InvoiceAnalyzer.analyzeItem(ctx, InvoiceAnalyzer.ItemInput(
                stonesKnown = true, stonesGrams = bd("0"),karat = 21, grossGrams = bd("5"), gramPrice = bd("5610"), workmanshipTotal = bd("1200")))
        InvoiceAnalyzer.analyzeItem(ctx, InvoiceAnalyzer.ItemInput(
                stonesKnown = true, stonesGrams = bd("0"),karat = 24, grossGrams = bd("10"), gramPrice = bd("6411"), workmanshipTotal = bd("820")))
        val aAgain = InvoiceAnalyzer.analyzeItem(ctx, InvoiceAnalyzer.ItemInput(
                stonesKnown = true, stonesGrams = bd("0"),karat = 21, grossGrams = bd("5"), gramPrice = bd("5610"), workmanshipTotal = bd("1200")))
        assertEquals(a.total, aAgain.total)
    }

    @Test
    fun unsupported_karat_is_rejected() {
        val r = InvoiceAnalyzer.analyzeItem(
            ctx,
            InvoiceAnalyzer.ItemInput(
                stonesKnown = true, stonesGrams = bd("0"),karat = 22, grossGrams = bd("5"), gramPrice = bd("5610"), workmanshipTotal = bd("500"))
        )
        assertTrue(r.issues.any { it.message.contains("عيار غير مدعوم") })
    }

    @Test
    fun sale_mode_uses_shop_offer_price_and_does_not_add_workmanship_or_tax() {
        val result = InvoiceAnalyzer.analyze(
            ctx,
            listOf(InvoiceAnalyzer.ItemInput(
                name = "خاتم", karat = 21, grossGrams = bd("5"),
                stonesKnown = true, stonesGrams = bd("0.2"),
                gramPrice = bd("5000"), workmanshipTotal = bd("900"),
                discount = bd("100")
            )),
            mode = InvoiceAnalyzer.Mode.SELL
        )
        val item = result.items.single()
        assertEquals(bd("4.8"), item.netGrams)
        assertEquals(bd("24000.00"), item.metalValue)
        assertNull(item.workmanship)
        assertNull(item.hallmark)
        assertNull(item.vat)
        assertEquals(bd("23900.00"), item.total)
        assertEquals(Status.COMPLETE, item.status)
    }

    @Test
    fun sale_mode_warns_when_stone_weight_is_unknown_but_still_computes() {
        val result = InvoiceAnalyzer.analyze(
            ctx,
            listOf(InvoiceAnalyzer.ItemInput(
                karat = 21, grossGrams = bd("5"), stonesKnown = false,
                gramPrice = bd("5000")
            )),
            mode = InvoiceAnalyzer.Mode.SELL
        )
        val item = result.items.single()
        assertEquals(bd("5"), item.netGrams)
        assertEquals(bd("25000.00"), item.total)
        assertTrue(item.issues.any { it.message.contains("الفصوص مش واضحة") })
    }

    @Test
    fun cashback_is_only_calculated_after_box_condition_is_selected() {
        val pending = InvoiceAnalyzer.analyzeItem(
            ctx,
            InvoiceAnalyzer.ItemInput(
                stonesKnown = true, stonesGrams = bd("0"),
                name = "خاتم نصف جنيه", karat = 21, grossGrams = bd("4"),
                gramPrice = bd("5610"), workmanshipTotal = bd("1200")
            )
        )
        assertNull(pending.cashback)
        assertTrue(pending.cashbackCondition?.contains("حدد حالة العلبة") == true)

        val confirmed = InvoiceAnalyzer.analyzeItem(
            ctx,
            InvoiceAnalyzer.ItemInput(
                stonesKnown = true, stonesGrams = bd("0"),
                name = "خاتم نصف جنيه", karat = 21, grossGrams = bd("4"),
                gramPrice = bd("5610"), workmanshipTotal = bd("1200"),
                cashbackPackaging = InvoiceAnalyzer.CashbackPackaging.WITH_BOX
            )
        )
        assertEquals(bd("32.00"), confirmed.cashback)
        assertTrue(confirmed.cashbackCondition?.contains("العلبة") == true)
    }
}
