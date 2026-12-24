package com.mersad.gold

import com.mersad.gold.domain.ValidationEngine
import com.mersad.gold.ocr.InvoiceTextParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InvoiceTextParserTest {

    private val invoice = """
        محل الذهب والجواهر
        فاتورة رقم 12345
        التاريخ 18/12/2026
        عيار 21
        الوزن الإجمالي ١٢ جم
        وزن الأحجار ٢ جم
        سعر الجرام 5000
        قيمة الذهب 50000
        المصنعية 3500
        الدمغة 50
        الضرائب 450
        خصم 200
        الإجمالي المستحق 53800
    """.trimIndent()

    @Test
    fun `extracts the standard arabic invoice fields`() {
        val r = InvoiceTextParser.parse(invoice)
        assertEquals("21", r.value("karat"))
        assertEquals("12", r.value("grossWeight"))
        assertEquals("2", r.value("stoneWeight"))
        assertEquals("5000", r.value("gramPrice"))
        assertEquals("3500", r.value("workmanshipTotal"))
        assertEquals("50", r.value("stamp"))
        assertEquals("450", r.value("tax"))
        assertEquals("200", r.value("discount"))
        assertEquals("53800", r.value("totalDue"))
        assertEquals("12345", r.value("invoiceNumber"))
        assertEquals("18/12/2026", r.value("issuedAt"))
    }

    @Test
    fun `every extracted field requires review`() {
        val r = InvoiceTextParser.parse(invoice)
        assertTrue(r.fields.isNotEmpty())
        assertTrue(r.fields.all { it.needsReview })
    }

    @Test
    fun `merchant is a low confidence guess`() {
        val r = InvoiceTextParser.parse(invoice)
        val m = r.field("merchant")
        assertNotNull(m)
        assertTrue(m!!.confidence <= 0.6)
        assertTrue(m.value.contains("الذهب"))
    }

    @Test
    fun `arabic indic digits are normalised`() {
        val r = InvoiceTextParser.parse("عيار ٢١\nالوزن الصافي ١٠٫٥ جم\nالإجمالي ٥٤٠٠٠")
        assertEquals("21", r.value("karat"))
        assertEquals("10.5", r.value("netWeight"))
        assertEquals("54000", r.value("totalDue"))
    }

    @Test
    fun `no explicit total falls back to largest number with a warning`() {
        val r = InvoiceTextParser.parse("محل الجواهر\nعيار 21\nالوزن 10 جم\nمصنعية 3500")
        val total = r.field("totalDue")
        assertNotNull(total)
        assertTrue(total!!.confidence < 0.6)
        assertTrue(r.warnings.any { it.contains("أكبر رقم") })
    }

    @Test
    fun `empty text reports that nothing was extracted`() {
        val r = InvoiceTextParser.parse("")
        assertTrue(r.fields.isEmpty())
        assertTrue(r.warnings.any { it.contains("لم يُستخرج") })
    }

    // ١٢. بيانات OCR خاطئة
    @Test
    fun `case12 wrong ocr numbers are caught by validation and low confidence`() {
        val badText = "محل الجواهر\nعيار 21\nالوزن الإجمالي 1000 جم\nالإجمالي 54000"
        val parsed = InvoiceTextParser.parse(badText)
        val draft = Fx.draft(items = listOf(Fx.item(gross = parsed.value("grossWeight"))))
        val issues = ValidationEngine.validateDraft(draft)
        assertTrue(issues.any { it.code.name == "WEIGHT_IMPLAUSIBLE" })

        val lowConfidence = ValidationEngine.lowConfidenceFields(
            listOf(
                com.mersad.gold.domain.ExtractedField("totalDue", "الإجمالي", "54000", "", 0.35)
            )
        )
        assertTrue(lowConfidence.isNotEmpty())
    }
}
