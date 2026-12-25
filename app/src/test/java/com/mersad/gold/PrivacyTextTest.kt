package com.mersad.gold

import com.mersad.gold.domain.PrivacyText
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * نص السياسة داخل التطبيق بقى **ملخص احتياطي قصير** بس.
 * النسخة الكاملة على الصفحة المنشورة، والاختبار ده بيمنع رجوع النسخة المكرّرة.
 */
class PrivacyTextTest {

    private val all: String = PrivacyText.sections().joinToString("\n") { s ->
        s.title + "\n" + s.paragraphs.joinToString("\n")
    }

    @Test
    fun the_bundled_copy_is_short_and_points_at_the_published_page() {
        assertTrue("الملخص لازم يوجّه للصفحة المنشورة", all.contains(PrivacyText.PUBLIC_URL))
        assertTrue("الملخص طويل أوي — شكله نسخة تانية من السياسة: " + all.length + " حرف", all.length < 1500)
        assertTrue("أقسام كتير — دي مش نسخة مختصرة: " + PrivacyText.sections().size,
            PrivacyText.sections().size <= 3)
    }

    @Test
    fun the_bundled_copy_does_not_duplicate_the_full_policy() {
        // الأقسام القانونية الكاملة مكانها الصفحة المنشورة بس.
        listOf("PDPC", "151", "الأطفال", "المسؤولية والضمانات", "القانون والاختصاص", "نقل البيانات خارج مصر").forEach {
            assertTrue("«$it» موجودة في التطبيق — دي نسخة مكرّرة من السياسة", !all.contains(it))
        }
    }

    @Test
    fun it_states_the_basic_facts() {
        assertTrue("لازم يقول إن مفيش جمع بيانات", all.contains("مفيش جمع بيانات") || all.contains("مفيش حساب"))
        assertTrue("لازم يقول إن البيانات على الجهاز", all.contains("على جهازك"))
        assertTrue("لازم يذكر الإشعارات في الصلاحيات", all.contains("الإشعارات"))
        assertTrue("لازم يذكر بريد التواصل", all.contains("elsayed.app.support@gmail.com"))
    }

    @Test
    fun it_does_not_claim_a_fallback_server_that_no_longer_exists() {
        assertTrue(!all.contains("خادم مرصد") && !all.contains("dahabalyoum"))
    }
}
