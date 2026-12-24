package com.mersad.gold

import com.mersad.gold.ocr.ArabicNumbers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/**
 * تفسير الأرقام في الفواتير المصرية — أخطر بند في التدقيق:
 * `١٬٢٥٠` كانت بتتحول لـ1.250، و`1,5` كانت بتتحول لـ15.
 */
class ArabicNumbersTest {

    private fun bd(v: String) = BigDecimal(v)

    @Test
    fun arabic_thousands_separator_is_not_a_decimal_point() {
        assertEquals(bd("1250"), ArabicNumbers.value("١٬٢٥٠"))
        assertEquals(bd("34500"), ArabicNumbers.value("٣٤٬٥٠٠"))
        assertEquals(bd("1250000"), ArabicNumbers.value("١٬٢٥٠٬٠٠٠"))
    }

    @Test
    fun arabic_decimal_separator_is_a_decimal_point() {
        assertEquals(bd("4.5"), ArabicNumbers.value("٤٫٥"))
        assertEquals(bd("0.2"), ArabicNumbers.value("٠٫٢"))
    }

    @Test
    fun latin_comma_with_two_digits_is_decimal() {
        assertEquals(bd("1.5"), ArabicNumbers.value("1,5"))
        assertEquals(bd("12.75"), ArabicNumbers.value("12,75"))
    }

    @Test
    fun latin_comma_with_three_digit_groups_is_thousands() {
        assertEquals(bd("1250"), ArabicNumbers.value("1,250"))
        assertEquals(bd("1250000"), ArabicNumbers.value("1,250,000"))
    }

    @Test
    fun both_separators_last_one_wins() {
        assertEquals(bd("1250.75"), ArabicNumbers.value("1,250.75"))
        assertEquals(bd("1250.75"), ArabicNumbers.value("1.250,75"))
    }

    @Test
    fun dot_with_three_digits_is_thousands_but_flagged_as_ambiguous() {
        val parsed = ArabicNumbers.parse("1.250")
        assertEquals(bd("1250"), parsed.value)
        assertTrue("لازم يتعلّم إنه ملتبس", parsed.ambiguous)
    }

    @Test
    fun normal_decimals_are_not_flagged() {
        assertFalse(ArabicNumbers.parse("18.5").ambiguous)
        assertEquals(bd("18.5"), ArabicNumbers.value("18.5"))
        assertEquals(bd("0.125"), ArabicNumbers.value("0.125"))
    }

    @Test
    fun prices_with_thousands_from_real_invoice_shapes() {
        assertEquals(bd("5610"), ArabicNumbers.value("٥٦١٠"))
        assertEquals(bd("5610"), ArabicNumbers.value("5,610"))
        assertEquals(bd("44880"), ArabicNumbers.value("٤٤٬٨٨٠"))
        assertEquals(bd("19250.50"), ArabicNumbers.value("19,250.50"))
    }

    @Test
    fun junk_gives_no_number_instead_of_a_wrong_one() {
        assertNull(ArabicNumbers.value(""))
        assertNull(ArabicNumbers.value("—"))
        assertNull(ArabicNumbers.value("جم"))
        assertNull(ArabicNumbers.value("."))
    }

    @Test
    fun negative_values_are_kept() {
        assertEquals(bd("-250"), ArabicNumbers.value("-250"))
    }

    @Test
    fun text_normalization_leaves_letters_and_strips_direction_marks() {
        val t = ArabicNumbers.normalizeText("الوزن ٤٫٥ جم\u200f")
        assertEquals("الوزن 4.5 جم", t)
    }
}
