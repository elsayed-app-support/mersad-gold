package com.mersad.gold

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.mersad.gold.analyzer.InvoiceMath
import com.mersad.gold.analyzer.InvoiceMath.Kind
import com.mersad.gold.analyzer.ReferenceTables
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal

/**
 * جداول BTC: بتتقرأ من ملف التطبيق، والأرقام متطابقة مع الصور اللي بعتها المالك.
 * وبتتأكد إن الدمغة مابتتحسبش مرتين لما المرجعية شاملة الدمغة.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BtcTablesTest {

    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private fun bd(v: String) = BigDecimal(v)

    @Test
    fun gold24_bar_weights_and_cashback_match_the_image() {
        val hundred = ReferenceTables.candidates(ctx, 24, bd("100"))
        assertTrue("لازم يلاقي سبيكة ١٠٠ جم", hundred.isNotEmpty())
        val row = hundred.first()
        assertEquals(bd("75"), row.workmanshipPerGram)
        assertEquals(bd("28.5"), row.cashbackWithBox)
        assertEquals(bd("10"), row.cashbackWithoutBox)
    }

    @Test
    fun the_116_65_bar_has_its_own_lower_cashback() {
        val row = ReferenceTables.candidates(ctx, 24, bd("116.65")).first()
        assertEquals(bd("65"), row.workmanshipPerGram)
        assertEquals("كاش باك السبيكة الكبيرة مختلفة", bd("17"), row.cashbackWithBox)
        assertEquals(bd("10"), row.cashbackWithoutBox)
    }

    @Test
    fun gold21_quarter_pound_row() {
        val row = ReferenceTables.candidates(ctx, 21, bd("2")).first()
        assertEquals(bd("85"), row.workmanshipPerGram)
        assertEquals(bd("24"), row.cashbackWithBox)
        assertEquals(bd("10"), row.cashbackWithoutBox)
    }

    @Test
    fun silver_row_is_read_with_its_single_cashback_column() {
        val row = ReferenceTables.candidates(ctx, 0, bd("116.65")).first()
        assertEquals(bd("10.5"), row.workmanshipPerGram)
        assertEquals(bd("1"), row.cashbackSingle)
    }

    @Test
    fun every_row_has_a_positive_workmanship() {
        ReferenceTables.tables(ctx).forEach { (karat, table) ->
            table.rows.forEach { row ->
                assertTrue("عيار $karat / ${row.name}", row.workmanshipPerGram > BigDecimal.ZERO)
            }
        }
    }

    @Test
    fun hallmark_inclusive_reference_does_not_double_count_hallmark() {
        // سبيكة ١٠٠ جم عيار ٢٤: مصنعية ٧٥ ج/جم (شاملة الدمغة) = ٧٥٠٠ ج
        // التاجر خد ٧٠٠٠ مصنعية + دمغة ١٥٠ ج (١٠٠ جم أو أقل = ١.٥٠ ج/جم) = ٧١٥٠ → أقل من المرجعية
        val r = InvoiceMath.line(
            InvoiceMath.Line(
                "سبيكة ١٠٠ جم", Kind.BAR, 24, bd("100"), null, bd("6411"), bd("7000"),
                refsPerGram = mapOf("btc" to bd("75")),
                referenceIncludesHallmark = true
            )
        )
        assertEquals(bd("150.00"), r.hallmark)
        assertEquals(bd("7500.00"), r.governingReference)
        assertEquals("المقارنة لازم تكون ٧٠٠٠+١٥٠ − ٧٥٠٠", bd("-350.00"), r.workmanshipDiff)
        assertTrue(r.referenceIncludesHallmark)
        assertTrue(r.warnings.any { it.contains("شاملة الدمغة") })
    }

    @Test
    fun lookup_by_name_finds_coins() {
        val row = ReferenceTables.byName(ctx, 21, "جنيه تعليقة")
        assertNotNull(row)
        assertEquals(bd("100"), row!!.workmanshipPerGram)
    }

    @Test
    fun tables_carry_their_printed_period() {
        val t = ReferenceTables.tables(ctx)
        assertEquals("2025 / 2026", t[24]?.periodLabel)
        assertEquals("2025 / 2026", t[21]?.periodLabel)
        assertEquals("2025", t[0]?.periodLabel)
        assertFalse(t[24]!!.needsUpdate)
    }

    @Test
    fun a_reference_older_than_a_year_is_marked_as_needing_update() {
        val old = ReferenceTables.Table(
            label = "قديم", karat = 21, rows = emptyList(),
            periodLabel = "2024", captured = "2024-01-01"
        )
        assertTrue(old.needsUpdate)
    }

    @Test
    fun a_line_with_an_outdated_reference_is_flagged() {
        val r = InvoiceMath.line(
            InvoiceMath.Line(
                "خاتم", Kind.WORKED, 21, bd("7"), null, bd("5610"), bd("700"),
                refsPerGram = mapOf("btc" to bd("65")),
                referenceIncludesHallmark = true,
                referencePeriod = "2025",
                referenceNeedsUpdate = true
            )
        )
        assertTrue(r.referenceNeedsUpdate)
        assertTrue(r.warnings.any { it.contains("محتاجة تحديث") })
    }

    @Test
    fun mixing_reference_periods_in_one_invoice_is_detected() {
        val inv = InvoiceMath.invoice(
            listOf(
                InvoiceMath.Line("خاتم", Kind.WORKED, 21, bd("7"), null, bd("5610"), bd("700"),
                    refsPerGram = mapOf("btc" to bd("65")), referencePeriod = "2025 / 2026"),
                InvoiceMath.Line("سبيكة", Kind.BAR, 24, bd("10"), null, bd("6411"), bd("820"),
                    refsPerGram = mapOf("btc" to bd("82")), referencePeriod = "2025")
            )
        )
        assertTrue(inv.mixesPeriods)
        assertEquals(2, inv.periods.size)
    }

    @Test
    fun karat_18_has_no_published_table_so_no_reference() {
        assertNull(ReferenceTables.tables(ctx)[18])
        assertTrue(ReferenceTables.candidates(ctx, 18, bd("7")).isEmpty())
    }
}
