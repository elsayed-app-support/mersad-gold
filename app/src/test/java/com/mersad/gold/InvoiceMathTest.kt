package com.mersad.gold

import com.mersad.gold.analyzer.InvoiceMath
import com.mersad.gold.analyzer.InvoiceMath.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/**
 * حساب الفاتورة: الدمغة والضريبة والمرجعية والكاش باك.
 * الأرقام هنا مش من السوق — دي حسابات على أرقام ثابتة عشان نتأكد إن القواعد بتتنفذ.
 */
class InvoiceMathTest {

    private fun bd(v: String) = BigDecimal(v)

    // ---------- الدمغة ----------
    @Test
    fun worked_gold_hallmark_is_one_fifty_per_gram_for_every_karat() {
        listOf(24, 21, 18).forEach { k ->
            assertEquals("عيار $k", bd("1.50"), InvoiceMath.hallmarkPerGram(Kind.WORKED, bd("7")))
        }
    }

    @Test
    fun bar_over_hundred_grams_pays_two_piastres_per_gram() {
        assertEquals(bd("0.02"), InvoiceMath.hallmarkPerGram(Kind.BAR, bd("250")))
        assertEquals(bd("5.00"), InvoiceMath.line(
            InvoiceMath.Line("سبيكة ٢٥٠", Kind.BAR, 24, bd("250"), null, bd("6411"), null)
        ).hallmark)
    }

    @Test
    fun bar_of_hundred_grams_or_less_is_treated_as_worked() {
        assertEquals(bd("1.50"), InvoiceMath.hallmarkPerGram(Kind.BAR, bd("100")))
        assertEquals(bd("1.50"), InvoiceMath.hallmarkPerGram(Kind.BAR, bd("5")))
    }

    @Test
    fun scrap_has_no_official_hallmark_line() {
        assertNull(InvoiceMath.hallmarkPerGram(Kind.SCRAP, bd("10")))
    }

    // ---------- الضريبة ----------
    @Test
    fun vat_is_fourteen_percent_of_workmanship_only() {
        val r = InvoiceMath.line(
            InvoiceMath.Line("خاتم", Kind.WORKED, 21, bd("7"), null, bd("5610"), bd("700"))
        )
        assertEquals(bd("98.00"), r.vat)
        // المعدن مش عليه ضريبة
        assertEquals(bd("39270.00"), r.metalValue)
    }

    // ---------- الفصوص ----------
    @Test
    fun stones_are_removed_before_gold_value_and_workmanship_reference() {
        val r = InvoiceMath.line(
            InvoiceMath.Line(
                "خاتم بفصوص", Kind.WORKED, 21, bd("10"), bd("2"), bd("5610"), bd("800"),
                refsPerGram = mapOf("gc" to bd("65"))
            )
        )
        assertEquals(bd("8"), r.goldGrams)
        assertEquals(bd("44880.00"), r.metalValue)   // ٨ × ٥٦١٠
        assertEquals(bd("520.00"), r.governingReference) // ٨ × ٦٥
    }

    @Test
    fun stones_heavier_than_the_piece_is_flagged() {
        val r = InvoiceMath.line(
            InvoiceMath.Line("خطأ", Kind.WORKED, 21, bd("5"), bd("6"), bd("5610"), null)
        )
        assertTrue(r.warnings.any { it.contains("وزن الفصوص") })
    }

    // ---------- المرجعية ----------
    @Test
    fun more_than_one_reference_judges_on_the_lowest() {
        val r = InvoiceMath.line(
            InvoiceMath.Line(
                "خاتم ٧ جم", Kind.WORKED, 21, bd("7"), null, bd("5610"), bd("700"),
                refsPerGram = mapOf("golden_circle" to bd("65"), "gold_era" to bd("75"))
            )
        )
        assertEquals(2, r.references.size)
        assertEquals("الحكم على الأقل", bd("455.00"), r.governingReference)  // ٧ × ٦٥
        assertEquals(bd("245.00"), r.workmanshipDiff)                        // ٧٠٠ − ٤٥٥
        assertEquals(bd("53.8"), r.diffPercent)
    }

    @Test
    fun a_line_without_reference_has_no_verdict() {
        val r = InvoiceMath.line(
            InvoiceMath.Line("قطعة نادرة", Kind.WORKED, 18, bd("4"), null, bd("4809"), bd("900"))
        )
        assertFalse(r.hasReference)
        assertNull(r.workmanshipDiff)
        assertTrue(r.warnings.contains("مفيش مرجعية للنوع ده"))
    }

    // ---------- الكاش باك ----------
    @Test
    fun cashback_shown_but_not_counted_when_condition_missing() {
        val cb = InvoiceMath.Cashback(
            label = "جولد إيرا", perGram = bd("28"),
            condition = "محتاج الغلاف الأصلي", conditionMet = false
        )
        val r = InvoiceMath.line(
            InvoiceMath.Line("سبيكة ١٠ جم", Kind.BAR, 24, bd("10"), null, bd("6411"), bd("650"),
                cashback = cb)
        )
        assertEquals(bd("280.00"), r.cashbackValue)
        assertFalse("مش داخل في الإجمالي", r.cashbackCounted)
        assertTrue(r.warnings.any { it.contains("كاش باك مش محسوب") })
    }

    @Test
    fun cashback_is_subtracted_when_the_condition_is_met() {
        val cb = InvoiceMath.Cashback(
            label = "جولد إيرا", perGram = bd("28"),
            condition = "الغلاف والفاتورة", conditionMet = true
        )
        val r = InvoiceMath.line(
            InvoiceMath.Line("سبيكة ١٠ جم", Kind.BAR, 24, bd("10"), null, bd("6411"), bd("650"),
                cashback = cb)
        )
        assertTrue(r.cashbackCounted)
        // المعدن ٦٤١١٠ + مصنعية ٦٥٠ + دمغة (١.٥٠ × ١٠ جم = ١٥) + ضريبة ٩١ − كاش باك ٢٨٠
        val expected = bd("64110").add(bd("650")).add(bd("15.00")).add(bd("91.00")).subtract(bd("280"))
        assertEquals(expected.setScale(2), r.total)
    }

    // ---------- فاتورة متنوعة ----------
    @Test
    fun mixed_invoice_sums_every_line() {
        val inv = InvoiceMath.invoice(
            listOf(
                InvoiceMath.Line("سبيكة ٥ جم", Kind.BAR, 24, bd("5"), null, bd("6411"), bd("550"),
                    refsPerGram = mapOf("golden_circle" to bd("65"), "gold_era" to bd("77"))),
                InvoiceMath.Line("ربع جنيه", Kind.COIN, 21, bd("2"), null, bd("5610"), bd("160"),
                    refsPerGram = mapOf("golden_circle" to bd("65"), "gold_era" to bd("80"))),
                InvoiceMath.Line("خاتم ٧ جم", Kind.WORKED, 21, bd("7"), null, bd("5610"), bd("900"))
            )
        )
        assertEquals(3, inv.lines.size)
        // المرجعي: ٥×٦٥=٣٢٥ · ٢×٦٥=١٣٠ · الخاتم من غير مرجعية
        assertEquals(bd("455.00"), inv.reference)
        assertEquals(bd("1610"), inv.charged)
        assertEquals(bd("1155.00"), inv.diff)
        assertEquals(1, inv.linesWithoutReference)
    }
}
