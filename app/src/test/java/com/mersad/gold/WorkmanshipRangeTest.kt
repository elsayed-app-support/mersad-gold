package com.mersad.gold

import com.mersad.gold.analyzer.WorkmanshipRanges
import com.mersad.gold.analyzer.WorkmanshipRanges.PieceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/**
 * قرار المالك النهائي (٢٦ ديسمبر ٢٠٢٦): المصنعية بتتقارن بنطاق سوق **ج/جم شامل الدمغة**
 * للمشغولات، والبراند العالمي بنسبة من قيمة الذهب. السبائك والعملات بجدول BTC المنشور.
 */
class WorkmanshipRangeTest {

    private fun bd(v: String) = BigDecimal(v)

    @Test
    fun a_worked_piece_inside_the_range_has_no_difference() {
        // مشغول ٢١ شعبي/سادة ١٠٠–٢٠٠، والمقارنة شاملة الدمغة (١٥٠ + ١.٥٠ = ١٥١.٥٠)
        val c = WorkmanshipRanges.check(PieceType.CLASSIC_21, bd("150"), bd("1.50"), bd("5"))!!
        assertEquals(WorkmanshipRanges.INSIDE, c.verdict)
        assertNull("داخل النطاق مفيش فرق", c.diffTotal)
        assertEquals("الدمغة داخلة في المقارنة", 0, bd("151.50").compareTo(c.perGram))
    }

    @Test
    fun above_the_range_reports_the_difference_to_the_nearest_bound() {
        // ٣٠٠ ج/جم على ١٠٠–٢٠٠ → فوق الحد بـ١٠٠/جم × ٥ جم = ٥٠٠ ج
        val c = WorkmanshipRanges.check(PieceType.CLASSIC_21, bd("300"), BigDecimal.ZERO, bd("5"))!!
        assertEquals(WorkmanshipRanges.ABOVE, c.verdict)
        assertEquals(0, bd("100").compareTo(c.diffPerGram))
        assertEquals(0, bd("500").compareTo(c.diffTotal))
        assertEquals(0, bd("200").compareTo(c.nearestBound))
    }

    @Test
    fun below_the_range_reports_a_negative_difference() {
        // ٨٠ ج/جم على مشغول مودرن (١٨٠–٣٥٠) → تحت الحد بـ١٠٠/جم × ٢ جم = ٢٠٠ ج
        val c = WorkmanshipRanges.check(PieceType.MODERN_21, bd("80"), null, bd("2"))!!
        assertEquals(WorkmanshipRanges.BELOW, c.verdict)
        assertEquals(0, bd("-100").compareTo(c.diffPerGram))
        assertEquals(0, bd("-200").compareTo(c.diffTotal))
    }

    @Test
    fun the_stamp_can_push_a_value_out_of_the_range() {
        // ١٩٩ + دمغة ١.٥٠ = ٢٠٠.٥٠ → فوق نطاق ١٠٠–٢٠٠، ومن غير دمغة داخل
        val withStamp = WorkmanshipRanges.check(PieceType.CLASSIC_21, bd("199"), bd("1.50"), bd("1"))!!
        assertEquals(WorkmanshipRanges.ABOVE, withStamp.verdict)
        val without = WorkmanshipRanges.check(PieceType.CLASSIC_21, bd("199"), BigDecimal.ZERO, bd("1"))!!
        assertEquals(WorkmanshipRanges.INSIDE, without.verdict)
    }

    @Test
    fun the_italian_range_is_two_fifty_to_four_fifty() {
        val high = WorkmanshipRanges.check(PieceType.ITALIAN, bd("900"), null, bd("1"))!!
        assertEquals(WorkmanshipRanges.ABOVE, high.verdict)
        assertEquals(0, bd("450").compareTo(high.diffPerGram))
        assertEquals(WorkmanshipRanges.INSIDE, WorkmanshipRanges.check(PieceType.ITALIAN, bd("300"), null, bd("1"))!!.verdict)
        assertEquals(WorkmanshipRanges.BELOW, WorkmanshipRanges.check(PieceType.ITALIAN, bd("200"), null, bd("1"))!!.verdict)
    }

    @Test
    fun the_seven_categories_carry_the_owners_ranges() {
        assertEquals("٧ فئات (٦ ج/جم + براند بالنسبة)", 7, PieceType.values().size)
        assertEquals(WorkmanshipRanges.INSIDE, WorkmanshipRanges.check(PieceType.SCRAP, bd("50"), null, bd("2"))!!.verdict)
        assertEquals(WorkmanshipRanges.ABOVE, WorkmanshipRanges.check(PieceType.EGYPT_LUX, bd("400"), null, bd("1"))!!.verdict)
        assertEquals(WorkmanshipRanges.ABOVE, WorkmanshipRanges.check(PieceType.WORKED_18, bd("600"), null, bd("1"))!!.verdict)
    }

    @Test
    fun a_world_brand_is_compared_as_a_percentage_of_the_gold_value() {
        // مصنعية ٤,٠٠٠ على قيمة ذهب ٢٠,٠٠٠ = ٢٠٪ → داخل ١٥–٣٥٪
        val inside = WorkmanshipRanges.checkPercent(PieceType.WORLD_BRAND, bd("4000"), bd("20000"))!!
        assertEquals(WorkmanshipRanges.INSIDE, inside.verdict)
        assertEquals(0, bd("20").compareTo(inside.perGram))
        // ١٠,٠٠٠ على ٢٠,٠٠٠ = ٥٠٪ → فوق ٣٥٪ بـ٣,٠٠٠ ج
        val above = WorkmanshipRanges.checkPercent(PieceType.WORLD_BRAND, bd("10000"), bd("20000"))!!
        assertEquals(WorkmanshipRanges.ABOVE, above.verdict)
        assertEquals(0, bd("3000").compareTo(above.diffTotal))
        assertNull(WorkmanshipRanges.checkPercent(PieceType.CLASSIC_21, bd("4000"), bd("20000")))
    }

    @Test
    fun no_verdict_without_a_piece_type_or_workmanship() {
        assertNull("من غير نوع مفيش حكم", WorkmanshipRanges.check(null, bd("100"), null, bd("5")))
        assertNull(WorkmanshipRanges.check(PieceType.CLASSIC_21, null, null, bd("5")))
    }

    @Test
    fun every_range_has_a_readable_label() {
        PieceType.values().forEach {
            assertTrue("نطاق ${it.label} مش مقروء: ${it.rangeLabel}",
                it.rangeLabel.startsWith("من") && (it.rangeLabel.contains("ج/جم") || it.rangeLabel.contains("٪")))
        }
    }
}
