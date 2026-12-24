package com.mersad.gold

import com.mersad.gold.ocr.InvoiceLineParser
import com.mersad.gold.ocr.InvoiceTextParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/**
 * B1 — تفسير الأرقام في الفواتير المصرية (أخطر بند بعد الكسور).
 * الحالتان اللي كانوا بيفسدوا المبلغ: `١٬٢٥٠` كانت بتتحول لـ1.250، و`1,5` كانت بتتحول لـ15.
 */
class NumberInterpretationTest {

    private fun bd(v: String) = BigDecimal(v)

    // ---------- سطور الأصناف ----------

    @Test
    fun arabic_thousands_separator_in_a_line_is_not_a_decimal_point() {
        val d = InvoiceLineParser.parseLines("خاتم عيار ٢١ وزن ٤٫٥ جم سعر الجرام ٥٬٦١٠").single()
        assertEquals(bd("5610"), d.gramPrice)
        assertEquals(bd("4.5"), d.grossGrams)
    }

    @Test
    fun latin_thousands_separator_in_a_line_is_not_a_decimal_point() {
        val d = InvoiceLineParser.parseLines("خاتم عيار ٢١ وزن 5 جم سعر الجرام 5,610").single()
        assertEquals(bd("5610"), d.gramPrice)
    }

    @Test
    fun latin_comma_decimal_in_a_line_stays_a_decimal() {
        val d = InvoiceLineParser.parseLines("خاتم عيار ٢١ وزن ٥ جم فصوص 1,5 سعر الجرام 5610").single()
        assertEquals(bd("1.5"), d.stonesGrams)
    }

    // ---------- حقول الفاتورة ----------

    @Test
    fun arabic_thousands_separator_in_invoice_fields() {
        val r = InvoiceTextParser.parse("الإجمالي المستحق ٥٤٬٣٢١\nسعر الجرام ٥٬٦١٠")
        assertEquals("54321", r.value("totalDue"))
        assertEquals("5610", r.value("gramPrice"))
    }

    @Test
    fun latin_comma_decimal_in_invoice_fields() {
        val r = InvoiceTextParser.parse("خصم 1,250\nسعر الجرام 1,5")
        assertEquals("1250", r.value("discount"))
        assertEquals("1.5", r.value("gramPrice"))
    }

    @Test
    fun an_ambiguous_number_is_flagged_not_silently_guessed() {
        val r = InvoiceTextParser.parse("خصم 1.250")
        assertEquals("1250", r.value("discount"))
        assertTrue("لازم يظهر تحذير بالفاصلة الملتبسة",
            r.warnings.any { it.contains("أكتر من طريقة") })
    }

    @Test
    fun a_normal_decimal_does_not_raise_the_ambiguity_warning() {
        val r = InvoiceTextParser.parse("سعر الجرام 5610.5")
        assertEquals("5610.5", r.value("gramPrice"))
        assertFalse(r.warnings.any { it.contains("أكتر من طريقة") })
    }

    // ---------- B2: السطر الواحد فيه أكتر من حقل ----------

    @Test
    fun one_line_can_yield_more_than_one_field() {
        val r = InvoiceTextParser.parse("الوزن الإجمالي 10 جم — العيار 21 — سعر الجرام 5610")
        assertEquals("10", r.value("grossWeight"))
        assertEquals("21", r.value("karat"))
        assertEquals("5610", r.value("gramPrice"))
    }

    // ---------- العيار: 24 · 21 · 18 بس ----------

    @Test
    fun an_unsupported_karat_in_the_text_is_a_warning_and_never_a_karat() {
        val r = InvoiceTextParser.parse("عيار 22\nالوزن 10 جم")
        assertNull("مفيش عيار مخترع من رقم غير مدعوم", r.value("karat"))
        assertTrue(r.warnings.any { it.contains("22") })
    }

    @Test
    fun an_unsupported_karat_in_a_line_goes_into_the_missing_list() {
        val d = InvoiceLineParser.parseLines("خاتم عيار ٢٢ وزن ٥ جم سعر الجرام 5610").single()
        assertTrue(d.missing.any { it.contains("العيار") })
        assertTrue(d.warnings.any { it.contains("22") })
    }

    @Test
    fun the_three_supported_karats_are_read_without_warnings() {
        listOf("18", "21", "24").forEach { k ->
            val d = InvoiceLineParser.parseLines("خاتم عيار $k وزن 5 جم سعر الجرام 5610").single()
            assertEquals(k.toInt(), d.karat)
            assertTrue("عيار $k مش المفروض يطلع تحذير: " + d.warnings, d.warnings.isEmpty())
        }
    }
}
