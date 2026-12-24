package com.mersad.gold

import com.mersad.gold.domain.Adjustment
import com.mersad.gold.domain.AdjustmentType
import com.mersad.gold.domain.Completeness
import com.mersad.gold.domain.GoldCalculator
import com.mersad.gold.domain.IssueCode
import com.mersad.gold.domain.M
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GoldCalculatorTest {

    private fun eq(expected: String, actual: java.math.BigDecimal?) {
        assertNotNull(actual)
        assertEquals("expected $expected but was $actual", 0, Fx.bd(expected).compareTo(actual))
    }

    // البند ٨: المثال الحسابي الإلزامي
    @Test
    fun `spec8 example 10g karat21 at 5000 with 500 fees`() {
        val r = GoldCalculator.calculate(Fx.draft())
        eq("50000", r.goldValue)
        eq("3500", r.inferredWorkmanship)
        eq("350", r.workmanshipPerGram)
        eq("7.00", r.workmanshipRatioToGold)
        eq("5400", r.totalCostPerGram)
        eq("10", r.netGoldWeightTotal)
        assertEquals(Completeness.COMPLETE, r.completeness)
        assertTrue(r.definitive)
        assertEquals(GoldCalculator.LABEL_INFERRED, r.inferredLabel)
        assertNull(r.declaredWorkmanship)
    }

    // ١. فاتورة مفصلة بالكامل
    @Test
    fun `case1 fully itemised invoice`() {
        val r = GoldCalculator.calculate(
            Fx.draft(
                adjustments = listOf(
                    Adjustment(AdjustmentType.STAMP, amount = Fx.bd("50")),
                    Adjustment(AdjustmentType.TAX, amount = Fx.bd("450")),
                    Adjustment(AdjustmentType.FEES, amount = Fx.bd("0"))
                ),
                totalDue = "54000",
                declaredWm = "3500",
                declaredWmPerGram = "350"
            )
        )
        assertEquals(Completeness.COMPLETE, r.completeness)
        eq("3500", r.declaredWorkmanship)
        eq("3500", r.inferredWorkmanship)
        eq("0", r.differenceDeclaredVsInferred)
        assertTrue(r.definitive)
    }

    // ٢. فاتورة إجمالية دون تفصيل المصنعية
    @Test
    fun `case2 total only invoice`() {
        val r = GoldCalculator.calculate(Fx.draft(adjustments = emptyList(), totalDue = "54000"))
        assertEquals(Completeness.COMPLETE, r.completeness)
        eq("4000", r.inferredWorkmanship)
        assertEquals(GoldCalculator.LABEL_INFERRED, r.inferredLabel)
    }

    // ٣. فاتورة بها خصم
    @Test
    fun `case3 invoice with discount`() {
        val r = GoldCalculator.calculate(
            Fx.draft(
                adjustments = listOf(Adjustment(AdjustmentType.DISCOUNT, amount = Fx.bd("500"))),
                totalDue = "53500"
            )
        )
        eq("4000", r.inferredWorkmanship)
        assertEquals(Completeness.COMPLETE, r.completeness)
    }

    // ٤. فاتورة بها رسوم إضافية
    @Test
    fun `case4 invoice with extra fees`() {
        val r = GoldCalculator.calculate(
            Fx.draft(adjustments = listOf(Adjustment(AdjustmentType.FEES, amount = Fx.bd("500"))), totalDue = "54000")
        )
        eq("3500", r.inferredWorkmanship)
        eq("350", r.workmanshipPerGram)
    }

    // ٥. فاتورة بها أكثر من قطعة
    @Test
    fun `case5 multiple pieces`() {
        val r = GoldCalculator.calculate(
            Fx.draft(
                items = listOf(
                    Fx.item(gross = "4"),
                    Fx.item(gross = "6")
                ),
                totalDue = "54000"
            )
        )
        eq("10", r.netGoldWeightTotal)
        eq("50000", r.goldValue)
        eq("3500", r.inferredWorkmanship)
    }

    // ٦. فاتورة بأكثر من عيار
    @Test
    fun `case6 mixed karats with documented conversion`() {
        val r = GoldCalculator.calculate(
            Fx.draft(
                items = listOf(
                    Fx.item(karat = 21, gross = "5"),
                    Fx.item(karat = 18, gross = "5")
                ),
                adjustments = emptyList(),
                totalDue = "50000"
            )
        )
        eq("46428.55", r.goldValue)
        eq("3571.45", r.inferredWorkmanship)
        assertTrue(r.issues.any { it.code == IssueCode.REFERENCE_PRICE_CONVERTED })
    }

    // ٧. فاتورة بها فصوص وأحجار
    @Test
    fun `case7 stones are excluded from net weight`() {
        val r = GoldCalculator.calculate(
            Fx.draft(items = listOf(Fx.item(gross = "12", stones = "2")), totalDue = "54000")
        )
        eq("10", r.netGoldWeightTotal)
        eq("50000", r.goldValue)
        eq("3500", r.inferredWorkmanship)
    }

    // ٨. وزن غير واضح
    @Test
    fun `case8 unclear weight gives no definitive result`() {
        val r = GoldCalculator.calculate(
            Fx.draft(items = listOf(Fx.item(gross = null, net = null)), totalDue = "54000")
        )
        assertEquals(Completeness.INSUFFICIENT_DATA, r.completeness)
        assertNull(r.goldValue)
        assertNull(r.inferredWorkmanship)
        assertFalse(r.definitive)
        assertEquals(GoldCalculator.LABEL_UNDETERMINED, r.inferredLabel)
        assertTrue(r.issues.any { it.code == IssueCode.NET_WEIGHT_UNKNOWN })
    }

    // ٩. سعر جرام غير واضح
    @Test
    fun `case9 unclear gram price`() {
        val r = GoldCalculator.calculate(Fx.draft(reference = null))
        assertEquals(Completeness.INSUFFICIENT_DATA, r.completeness)
        assertNull(r.goldValue)
        assertFalse(r.definitive)
        assertTrue(r.issues.any { it.code == IssueCode.REFERENCE_PRICE_MISSING })
    }

    // ١٣. اختلاف المصنعية المعلنة عن المستنتجة
    @Test
    fun `case13 declared differs from inferred`() {
        val r = GoldCalculator.calculate(
            Fx.draft(adjustments = listOf(Adjustment(AdjustmentType.FEES, amount = Fx.bd("500"))), totalDue = "54000", declaredWm = "3400")
        )
        eq("3500", r.inferredWorkmanship)
        eq("3400", r.declaredWorkmanship)
        eq("-100", r.differenceDeclaredVsInferred)
        assertEquals(Completeness.COMPLETE, r.completeness)
    }

    // ١٤. بيانات متعارضة حسابيًا
    @Test
    fun `case14 contradictory totals`() {
        val r = GoldCalculator.calculate(
            Fx.draft(adjustments = listOf(Adjustment(AdjustmentType.FEES, amount = Fx.bd("500"))), totalDue = "45000")
        )
        assertEquals(Completeness.CONTRADICTORY, r.completeness)
        assertFalse(r.definitive)
        assertEquals(GoldCalculator.LABEL_CONTRADICTORY, r.inferredLabel)
        assertTrue(r.issues.any { it.code == IssueCode.NEGATIVE_WORKMANSHIP })
    }

    // بنود غير مفصلة: لا مصنعية مؤكدة
    @Test
    fun `unspecified adjustment downgrades to estimate`() {
        val r = GoldCalculator.calculate(
            Fx.draft(
                adjustments = listOf(Adjustment(AdjustmentType.UNSPECIFIED, label = "بنود أخرى", amount = M.ZERO, known = false)),
                totalDue = "54000"
            )
        )
        assertEquals(Completeness.ESTIMATED_INCOMPLETE, r.completeness)
        assertFalse(r.definitive)
        assertEquals(GoldCalculator.LABEL_INFERRED_ESTIMATE, r.inferredLabel)
    }

    @Test
    fun `unknown amount item does not invent numbers`() {
        val r = GoldCalculator.calculate(
            Fx.draft(adjustments = listOf(Adjustment(AdjustmentType.OTHER, amount = M.ZERO, known = false)), totalDue = "54000")
        )
        // لا تُضاف قيمة مخترعة للرسوم المجهولة
        eq("4000", r.inferredWorkmanship)
        assertEquals(Completeness.ESTIMATED_INCOMPLETE, r.completeness)
    }

    @Test
    fun `missing total gives no inference`() {
        val r = GoldCalculator.calculate(Fx.draft(totalDue = null))
        assertEquals(Completeness.INSUFFICIENT_DATA, r.completeness)
        assertNull(r.inferredWorkmanship)
        eq("50000", r.goldValue)
        assertTrue(r.issues.any { it.code == IssueCode.TOTAL_MISSING })
    }

    @Test
    fun `money math keeps two decimal precision not floating point`() {
        val r = GoldCalculator.calculate(
            Fx.draft(items = listOf(Fx.item(gross = "3.333")), adjustments = emptyList(), totalDue = "16665.00")
        )
        eq("16665", r.goldValue)
        eq("0", r.inferredWorkmanship)
    }

    @Test
    fun `declared per gram inconsistent with declared total is flagged`() {
        val r = GoldCalculator.calculate(
            Fx.draft(declaredWm = "3500", declaredWmPerGram = "500", totalDue = "54000")
        )
        assertTrue(r.issues.any { it.code == IssueCode.DECLARED_VS_PER_GRAM_MISMATCH })
    }
}
