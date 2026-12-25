package com.mersad.gold

import com.mersad.gold.domain.PrivacyText
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * C2 — نص سياسة الخصوصية لازم يطابق اللي التطبيق بيعمله فعلًا.
 * النص القديم كان بيقول «طلب واحد بس» وبيتكلم عن مسار احتياطي لخادم مرصد — الاتنين مابقوش صح.
 */
class PrivacyTextTest {

    private val all: String = PrivacyText.sections().joinToString("\n") { s ->
        s.title + "\n" + s.paragraphs.joinToString("\n")
    }

    @Test
    fun it_does_not_claim_a_fallback_server_that_no_longer_exists() {
        // النص الجديد بيقول الحقيقة: مفيش خادم احتياطي، ومفيش مسار تاني.
        assertTrue(all.contains("مفيش خادم احتياطي"))
        assertFalse(all.contains("مسار احتياطي"))
    }

    @Test
    fun it_mentions_the_version_check_request_from_the_about_screen() {
        assertTrue(all.contains("عن التطبيق"))
        assertTrue(all.contains("GitHub"))
    }

    @Test
    fun it_states_that_no_personal_data_or_account_is_collected() {
        assertTrue(all.contains("مفيش حساب"))
        assertTrue(all.contains("مش بنطلب اسمك"))
    }

    @Test
    fun the_delete_section_matches_what_the_app_actually_clears() {
        assertTrue(all.contains("سجل التحليلات"))
        assertTrue(all.contains("جوازات الصفقة"))
        assertTrue(all.contains("المحفظة"))
        assertTrue(all.contains("المسودة"))
        assertTrue(all.contains("كاش صور الكاميرا"))
    }

    @Test
    fun the_sections_are_not_empty() {
        assertTrue(PrivacyText.sections().size >= 4)
        PrivacyText.sections().forEach { assertTrue(it.title.isNotBlank() && it.paragraphs.isNotEmpty()) }
    }
}
