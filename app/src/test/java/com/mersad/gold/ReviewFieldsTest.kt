package com.mersad.gold

import com.mersad.gold.domain.ExtractedField
import com.mersad.gold.domain.ParseResult
import com.mersad.gold.domain.ReviewFields
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * قواعد شاشة المراجعة بدون واجهة: اللي مش مقروء «—»، والمسودة بنفس صيغة المحلل.
 */
class ReviewFieldsTest {

    @Test
    fun `بدون قراءة كل الحقول «—»`() {
        val states = ReviewFields.merge(null)
        assertEquals(ReviewFields.SPECS.size, states.size)
        assertTrue(states.all { it.isMissing })
        assertTrue(states.all { it.display == "—" })
        assertEquals(states.size, ReviewFields.missingCount(states))
    }

    @Test
    fun `الحقل المقروء بياخد قيمته والباقي «—»`() {
        val parsed = ParseResult(
            fields = listOf(
                ExtractedField("grossWeight", "الوزن الإجمالي", "12.345", "وزن 12.345", 0.85),
                ExtractedField("karat", "العيار", "21", "عيار 21", 0.9)
            ),
            rawText = "وزن 12.345 عيار 21"
        )
        val states = ReviewFields.merge(parsed)
        assertEquals("12.345", ReviewFields.valueOf(states, "grossWeight"))
        assertEquals("21", ReviewFields.valueOf(states, "karat"))
        assertTrue(states.first { it.spec.key == "totalDue" }.isMissing)
        assertEquals(ReviewFields.SPECS.size - 2, ReviewFields.missingCount(states))
    }

    @Test
    fun `الثقة المنخفضة بتتوسم للمراجعة`() {
        val parsed = ParseResult(
            fields = listOf(ExtractedField("totalDue", "الإجمالي", "5000", "", 0.35)),
            rawText = ""
        )
        val state = ReviewFields.merge(parsed).first { it.spec.key == "totalDue" }
        assertFalse(state.isMissing)
        assertTrue(state.needsReview)
    }

    @Test
    fun `المسودة بنفس مفاتيح محلل الفواتير`() {
        val parsed = ParseResult(
            fields = listOf(
                ExtractedField("merchant", "اسم المحل", "ذهب النيل", "", 0.5),
                ExtractedField("totalDue", "الإجمالي", "5000", "", 0.8),
                ExtractedField("grossWeight", "الوزن", "12.345", "", 0.85)
            ),
            rawText = ""
        )
        val json = JSONObject(ReviewFields.draftJson(ReviewFields.merge(parsed)))
        assertEquals("ذهب النيل", json.getString("metaMerchant"))
        assertEquals("5000", json.getString("stated"))
        assertEquals("BUY", json.getString("mode"))
        val row = json.getJSONArray("rows").getJSONObject(0)
        assertEquals("12", row.getString("grams"))
        assertEquals("345", row.getString("millis"))
        assertEquals(21, row.getInt("karat"))
        listOf("name", "karat", "grams", "millis", "count", "price", "work", "discount",
            "stonesGrams", "stonesMillis", "stonesKnown", "cashbackPackaging").forEach {
            assertTrue(it, row.has(it))
        }
    }
}
