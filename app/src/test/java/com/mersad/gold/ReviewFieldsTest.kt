package com.mersad.gold

import com.mersad.gold.domain.ExtractedField
import com.mersad.gold.domain.ParseResult
import com.mersad.gold.domain.ReviewFields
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
    fun `العيار اللي مش مقروء بيفضل صفر ومش 21 مخترع`() {
        val parsed = ParseResult(
            fields = listOf(ExtractedField("grossWeight", "الوزن", "4", "", 0.85)),
            rawText = ""
        )
        val draft = ReviewFields.draftJson(ReviewFields.merge(parsed))
        assertTrue(draft, draft.contains("\"karat\":0"))
        assertFalse(draft, draft.contains("\"karat\":21"))
    }

    @Test
    fun `المسودة بنفس مفاتيح محلل الفواتير`() {
        val parsed = ParseResult(
            fields = listOf(
                ExtractedField("merchant", "اسم المحل", "ذهب النيل", "", 0.5),
                ExtractedField("totalDue", "الإجمالي", "5000", "", 0.8),
                ExtractedField("grossWeight", "الوزن", "4", "", 0.85)
            ),
            rawText = ""
        )
        val draft = ReviewFields.draftJson(ReviewFields.merge(parsed))
        // المفاتيح اللي InvoiceEntryActivity.restoreDraft بيقراها — كلها موجودة بالاسم.
        listOf(
            "\"rows\"", "\"name\"", "\"karat\"", "\"grams\"", "\"millis\"", "\"count\"",
            "\"price\"", "\"work\"", "\"discount\"", "\"stonesGrams\"", "\"stonesMillis\"",
            "\"stonesKnown\"", "\"cashbackPackaging\"", "\"stated\"", "\"mode\"",
            "\"metaMerchant\"", "\"metaInvoiceNo\"", "\"metaInvoiceDate\"", "\"metaNotes\""
        ).forEach { assertTrue(it, draft.contains(it)) }
        assertTrue(draft, draft.contains("\"metaMerchant\":\"ذهب النيل\""))
        assertTrue(draft, draft.contains("\"stated\":\"5000\""))
        assertTrue(draft, draft.contains("\"mode\":\"BUY\""))
        assertTrue(draft, draft.contains("\"grams\":\"4\""))
        assertTrue(draft, draft.contains("\"millis\":\"\""))
        assertTrue(draft, draft.contains("\"karat\":0"))
    }
}
