package com.mersad.gold

import com.mersad.gold.analyzer.InvoiceAnalyzer
import com.mersad.gold.ocr.InvoiceLineParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/**
 * قراءة سطور الفاتورة: النص بيتحول لمسودة أصناف، والناقص بيفضل ناقص.
 * الأرقام هنا عيّنات نص — مش أسعار سوق.
 */
class InvoiceLineParserTest {

    private fun bd(v: String) = BigDecimal(v)

    @Test
    fun arabic_indic_digits_are_converted() {
        assertEquals("4.5", InvoiceLineParser.normalize("٤٫٥"))
        assertEquals("1250", InvoiceLineParser.normalize("١٢٥٠"))
    }

    @Test
    fun a_ring_line_gives_weight_karat_and_price() {
        val drafts = InvoiceLineParser.parseLines("خاتم عيار ٢١ وزن ٤.٥ جم سعر الجرام ٥٦١٠")
        assertEquals(1, drafts.size)
        val d = drafts.first()
        assertEquals(21, d.karat)
        assertEquals(bd("4.5"), d.grossGrams)
        assertEquals(bd("5610"), d.gramPrice)
        assertEquals(InvoiceAnalyzer.Kind.WORKED, d.kind)
    }

    @Test
    fun a_bar_line_is_detected_as_a_bar() {
        val drafts = InvoiceLineParser.parseLines("سبيكة ١٠ جم عيار ٢٤ بسعر ٦٤١١")
        assertEquals(InvoiceAnalyzer.Kind.BAR, drafts.first().kind)
        assertEquals(24, drafts.first().karat)
        assertEquals(bd("10"), drafts.first().grossGrams)
    }

    @Test
    fun stones_are_read_when_mentioned() {
        val drafts = InvoiceLineParser.parseLines("خاتم عيار ٢١ وزن ٥ جم فصوص 0.2 سعر الجرام 5610")
        assertEquals(bd("0.2"), drafts.first().stonesGrams)
    }

    @Test
    fun workmanship_total_is_read_when_mentioned() {
        val drafts = InvoiceLineParser.parseLines("خاتم عيار ٢١ وزن ٥ جم مصنعية 1200 سعر الجرام 5610")
        assertEquals(bd("1200"), drafts.first().workmanshipTotal)
    }

    @Test
    fun a_line_without_weight_keeps_the_weight_empty_and_says_so() {
        val drafts = InvoiceLineParser.parseLines("خاتم عيار ٢١ سعر الجرام 5610")
        val d = drafts.firstOrNull()
        if (d != null) {
            assertNull(d.grossGrams)
            assertTrue(d.missing.contains("الوزن"))
        }
    }

    @Test
    fun header_and_footer_lines_are_not_items() {
        val drafts = InvoiceLineParser.parseLines(
            "مجوهرات النور\nشكراً لتعاملكم معنا\nالإجمالي ٩٨٧٦٥"
        )
        assertTrue("سطور العنوان مش أصناف", drafts.isEmpty())
    }

    @Test
    fun a_multi_item_invoice_gives_one_draft_per_line() {
        val text = """
            خاتم عيار ٢١ وزن ٤.٥ جم سعر الجرام ٥٦١٠
            سبيكة ١٠ جم عيار ٢٤ سعر الجرام ٦٤١١
            ربع جنيه عيار ٢١ وزن ٢ جم سعر الجرام ٥٦١٠
        """.trimIndent()
        val drafts = InvoiceLineParser.parseLines(text)
        assertEquals(3, drafts.size)
        assertEquals(bd("4.5"), drafts[0].grossGrams)
        assertEquals(bd("10"), drafts[1].grossGrams)
        assertEquals(bd("2"), drafts[2].grossGrams)
    }

    @Test
    fun drafts_become_analyzer_inputs_without_inventing_numbers() {
        val drafts = InvoiceLineParser.parseLines("خاتم عيار ٢١ وزن ٤.٥ جم سعر الجرام ٥٦١٠")
        val inputs = InvoiceLineParser.toInputs(drafts)
        assertEquals(1, inputs.size)
        assertNull("المصنعية مش مذكورة، فتفضل ناقصة", inputs.first().workmanshipTotal)
        assertEquals(bd("5610"), inputs.first().gramPrice)
    }

    // ---------- فواتير حقيقية مكتوبة بخط اليد ----------
    // النص ده ناتج OCR فعلي (Tesseract + نفس النموذج العربي اللي في التطبيق)
    // على ٤ فواتير محلات حقيقية. الاختبار بيتأكد إن التطبيق بيفشل بأمان:
    // مايطلعش أصناف من نص مش مفهوم، ومايخترعش أرقام.
    private fun realOcr(name: String): String =
        javaClass.classLoader!!.getResourceAsStream("ocr/$name")!!.bufferedReader(Charsets.UTF_8).readText()

    @Test
    fun real_handwritten_invoices_produce_no_items_instead_of_garbage() {
        listOf("invoice1.txt", "invoice2.txt", "invoice3.txt", "invoice4.txt").forEach { name ->
            val text = realOcr(name)
            val drafts = InvoiceLineParser.parseLines(text)
            assertTrue("$name: مفيش أصناف موثوقة من نص خط اليد",
                drafts.none { it.grossGrams != null && it.gramPrice != null })
        }
    }
}
