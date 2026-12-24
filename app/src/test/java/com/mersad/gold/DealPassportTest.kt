package com.mersad.gold

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.mersad.gold.analyzer.InvoiceAnalyzer
import com.mersad.gold.domain.DealPassport
import com.mersad.gold.domain.DealPassportBuilder
import com.mersad.gold.domain.Emphasis
import com.mersad.gold.domain.PassportMeta
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal

/**
 * جواز الصفقة: مستند ثابت بكل مخرجات التحليل، ومفيش رقم مخترع فيه.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DealPassportTest {

    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private fun bd(v: String) = BigDecimal(v)

    private val meta = PassportMeta(
        merchantName = "مجوهرات النور",
        invoiceNumber = "12345",
        invoiceDate = "18/12/2026",
        notes = "خاتم هدية",
        appVersion = "3.0.0 (11)"
    )

    private fun buyResult() = InvoiceAnalyzer.analyze(
        ctx,
        listOf(
            InvoiceAnalyzer.ItemInput(
                name = "خاتم نصف جنيه", karat = 21, grossGrams = bd("4"),
                stonesKnown = true, stonesGrams = bd("0"),
                gramPrice = bd("5610"), workmanshipTotal = bd("1200")
            )
        ),
        statedInvoiceTotal = bd("23646")
    )

    private fun allRows(p: DealPassport) = p.sections.flatMap { it.rows }

    @Test
    fun passport_carries_the_invoice_meta_as_written() {
        val p = DealPassportBuilder.build(InvoiceAnalyzer.Mode.BUY, buyResult(), meta, "2026-12-24T19:00:00")
        val values = p.meta.associate { it.label to it.value }
        assertEquals("مجوهرات النور", values["اسم المحل"])
        assertEquals("12345", values["رقم الفاتورة"])
        assertEquals("18/12/2026", values["تاريخ الفاتورة"])
        assertEquals("3.0.0 (11)", values["نسخة التطبيق"])
        assertEquals("2026-12-24T19:00:00", values["وقت إصدار الجواز"])
    }

    @Test
    fun every_analysis_output_reaches_the_passport() {
        val p = DealPassportBuilder.build(InvoiceAnalyzer.Mode.BUY, buyResult(), meta, "t")
        val labels = allRows(p).map { it.label }
        listOf(
            "الوزن الصافي للذهب", "سعر الجرام المستخدم", "قيمة الذهب", "المصنعية",
            "الدمغة", "الضريبة", "الكاش باك المحتمل", "الخصم", "إجمالي الصنف", "حالة الصنف"
        ).forEach { assertTrue("ناقص في الجواز: $it — الموجود: $labels", labels.contains(it)) }
        // المقارنة بتيجي من مسارين حسب العيار: نطاق السوق المنشور (١٨) أو جدول المرجعية (٢١/٢٤).
        assertTrue("لازم يبقى فيه مقارنة مرجعية بأحد المسارين",
            labels.contains("المرجعية للجرام") || labels.contains("نطاق السوق المنشور للمصنعية"))
        val totals = p.sections.first { it.title == "الإجماليات" }.rows.map { it.label }
        listOf("قيمة الذهب", "المصنعية", "الدمغة", "الضريبة", "المطلوب دفعه", "المكتوب في الفاتورة", "الفرق بين المحسوب والمكتوب")
            .forEach { assertTrue("ناقص في الإجماليات: $it", totals.contains(it)) }
    }

    @Test
    fun missing_numbers_are_a_dash_not_a_guess() {
        val result = InvoiceAnalyzer.analyze(
            ctx,
            listOf(InvoiceAnalyzer.ItemInput(karat = 21, grossGrams = bd("5"), stonesKnown = true, stonesGrams = bd("0"))),
            mode = InvoiceAnalyzer.Mode.BUY
        )
        val p = DealPassportBuilder.build(InvoiceAnalyzer.Mode.BUY, result, PassportMeta(), "t")
        val itemSection = p.sections.first { it.title.startsWith("الصنف") }
        val rows = itemSection.rows.associate { it.label to it.value }
        assertEquals("—", rows["سعر الجرام المستخدم"])
        assertEquals("—", rows["قيمة الذهب"])
        assertEquals("—", rows["إجمالي الصنف"])
        val totalRow = itemSection.rows.first { it.label == "إجمالي الصنف" }
        val totals = p.sections.first { it.title == "الإجماليات" }.rows.associate { it.label to it.value }
        assertEquals("—", totals["المطلوب دفعه"])
        assertEquals("—", totals["قيمة الذهب"])
        assertEquals(Emphasis.BAD, totalRow.emphasis)
    }

    @Test
    fun sale_passport_does_not_show_workmanship_hallmark_or_vat() {
        val result = InvoiceAnalyzer.analyze(
            ctx,
            listOf(InvoiceAnalyzer.ItemInput(
                name = "خاتم", karat = 21, grossGrams = bd("5"),
                stonesKnown = true, stonesGrams = bd("0.2"),
                gramPrice = bd("5000"), workmanshipTotal = bd("900")
            )),
            mode = InvoiceAnalyzer.Mode.SELL
        )
        val p = DealPassportBuilder.build(InvoiceAnalyzer.Mode.SELL, result, PassportMeta(), "t")
        val labels = allRows(p).map { it.label }
        assertFalse(labels.contains("المصنعية"))
        assertFalse(labels.contains("الدمغة"))
        assertFalse(labels.contains("الضريبة"))
        assertTrue(labels.contains("سعر عرض المحل للجرام"))
        assertTrue(p.notes.any { it.contains("وضع البيع") })
        assertTrue(p.title.contains("بيع"))
    }

    @Test
    fun errors_are_listed_with_a_clear_marker() {
        val result = InvoiceAnalyzer.analyze(
            ctx,
            listOf(InvoiceAnalyzer.ItemInput(karat = 22, grossGrams = bd("5"), stonesKnown = true, stonesGrams = bd("0"), gramPrice = bd("5000"))),
            mode = InvoiceAnalyzer.Mode.BUY
        )
        val p = DealPassportBuilder.build(InvoiceAnalyzer.Mode.BUY, result, PassportMeta(), "t")
        val warnings = p.sections.firstOrNull { it.title == "الملاحظات والتحذيرات" }
        assertNotNull("لازم قسم تحذيرات", warnings)
        assertTrue(warnings!!.notes.any { it.contains("خطأ") && it.contains("عيار غير مدعوم") })
    }

    @Test
    fun conclusion_matches_the_analysis_status() {
        val result = buyResult()
        val p = DealPassportBuilder.build(InvoiceAnalyzer.Mode.BUY, result, PassportMeta(), "t")
        assertEquals(DealPassportBuilder.conclusion(result.status), p.conclusion)
        assertEquals(result.status.label, p.statusLine)
    }

    @Test
    fun a_passport_survives_saving_and_reading_back_unchanged() {
        val original = DealPassportBuilder.build(InvoiceAnalyzer.Mode.BUY, buyResult(), meta, "2026-12-24T19:00:00")
        val restored = DealPassport.deserialize(original.serialize())
        assertNotNull(restored)
        assertEquals(original, restored)
    }

    @Test
    fun pipes_and_newlines_in_user_notes_do_not_break_the_saved_passport() {
        val tricky = PassportMeta(merchantName = "نور | فرع 2", notes = "سطر أول\nسطر تاني")
        val original = DealPassportBuilder.build(InvoiceAnalyzer.Mode.BUY, buyResult(), tricky, "t")
        val restored = DealPassport.deserialize(original.serialize())
        assertNotNull(restored)
        assertEquals("نور | فرع 2", restored!!.meta.first { it.label == "اسم المحل" }.value)
        assertEquals("سطر أول\nسطر تاني", restored.meta.first { it.label == "ملاحظات المستخدم" }.value)
        assertEquals(original, restored)
    }

    @Test
    fun junk_or_empty_storage_gives_no_passport_instead_of_a_broken_one() {
        assertNull(DealPassport.deserialize(null))
        assertNull(DealPassport.deserialize(""))
        assertNull(DealPassport.deserialize("أي كلام مش جواز"))
    }

    @Test
    fun share_text_reads_like_a_document() {
        val p = DealPassportBuilder.build(InvoiceAnalyzer.Mode.BUY, buyResult(), meta, "2026-12-24T19:00:00")
        val t = p.shareText()
        assertTrue(t.contains("جواز صفقة"))
        assertTrue(t.contains("مجوهرات النور"))
        assertTrue(t.contains("وقت الإصدار"))
        assertTrue(t.contains("الإجماليات"))
        assertTrue(t.contains(p.conclusion))
        assertTrue("لازم يقول إنها لقطة ثابتة", t.contains("لقطة ثابتة"))
    }

    @Test
    fun the_number_of_pieces_is_recorded_and_does_not_change_the_math() {
        fun analyzeWith(pieces: Int) = InvoiceAnalyzer.analyze(
            ctx,
            listOf(InvoiceAnalyzer.ItemInput(
                name = "خاتم", karat = 21, pieces = pieces, grossGrams = bd("4"),
                stonesKnown = true, stonesGrams = bd("0"), gramPrice = bd("5610"), workmanshipTotal = bd("1200")
            ))
        )
        val one = analyzeWith(1)
        val three = analyzeWith(3)
        assertEquals("عدد القطع بيوصف، مش بيضاعف الوزن المدخل", one.payable, three.payable)

        val p = DealPassportBuilder.build(InvoiceAnalyzer.Mode.BUY, three, PassportMeta(), "t")
        val rows = p.sections.first { it.title.startsWith("الصنف") }.rows.associate { it.label to it.value }
        assertEquals("3", rows["عدد القطع"])
    }

    @Test
    fun the_cashback_is_never_subtracted_from_the_payable_total() {
        val result = InvoiceAnalyzer.analyze(
            ctx,
            listOf(InvoiceAnalyzer.ItemInput(
                name = "خاتم", karat = 21, grossGrams = bd("5"), stonesKnown = true, stonesGrams = bd("0"),
                gramPrice = bd("5610"), workmanshipTotal = bd("1200"),
                cashbackPackaging = InvoiceAnalyzer.CashbackPackaging.WITH_BOX
            )),
            mode = InvoiceAnalyzer.Mode.BUY
        )
        val p = DealPassportBuilder.build(InvoiceAnalyzer.Mode.BUY, result, PassportMeta(), "t")
        val totals = p.sections.first { it.title == "الإجماليات" }.rows.associate { it.label to it.value }
        assertEquals(DealPassportBuilder.money(result.payable), totals["المطلوب دفعه"])
        assertTrue(totals.containsKey("الكاش باك المحتمل (منفصل، مش مخصوم)"))
    }
}
