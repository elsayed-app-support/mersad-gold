package com.mersad.gold

import com.mersad.gold.domain.AboutUsText
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * «من نحن» والليستنج لازم يكونوا نفس النص.
 * الملف في `store/listing-ar.md` جوه المستودع، والاختبار بيقارن سطر بسطر.
 */
class ListingSyncTest {

    private fun listing(): String? {
        val candidates = listOf(
            File("../store/listing-ar.md"),
            File("store/listing-ar.md"),
            File("../../store/listing-ar.md")
        )
        return candidates.firstOrNull { it.exists() }?.readText(Charsets.UTF_8)
    }

    @Test
    fun every_about_us_line_is_in_the_store_listing() {
        val found = listing()
        org.junit.Assert.assertNotNull("ملف الليستنج مش موجود في store/listing-ar.md — الاختبار مش هيتخطى", found)
        val text = found!!
        val norm = { s: String -> s.replace("\u00A0", " ").replace("•", " ").replace("**", "").replace(Regex("\\s+"), " ").trim() }
        val flat = norm(text)
        assertTrue("الجملة الافتتاحية مش في الليستنج", flat.contains(norm(AboutUsText.LEAD)))
        AboutUsText.SECTIONS.forEach { (title, lines) ->
            assertTrue("قسم «$title» مش في الليستنج", flat.contains(norm(title)))
            lines.forEach { line ->
                assertTrue("سطر مش في الليستنج: " + line.take(40), flat.contains(norm(line)))
            }
        }
        assertTrue("لينك السياسة مش في الليستنج", text.contains(AboutUsText.POLICY_URL))
        assertTrue("الإيميل مش في الليستنج", text.contains(AboutUsText.SUPPORT_EMAIL))
    }

    @Test
    fun the_listing_respects_the_store_limits() {
        val found = listing()
        org.junit.Assert.assertNotNull("ملف الليستنج مش موجود في store/listing-ar.md — الاختبار مش هيتخطى", found)
        val text = found!!
        val title = Regex("## اسم التطبيق[^\\n]*\\n+([^\\n]+)").find(text)?.groupValues?.get(1)?.trim().orEmpty()
        val short = Regex("## الوصف القصير[^\\n]*\\n+([^\\n]+)").find(text)?.groupValues?.get(1)?.trim().orEmpty()
        val full = Regex("## الوصف الكامل[^\\n]*\\n+([\\s\\S]*?)\\n\\n_\\(الطول").find(text)?.groupValues?.get(1)?.trim().orEmpty()
        assertTrue("اسم التطبيق أطول من ٣٠ حرف: " + title.length, title.length in 1..30)
        assertTrue("الوصف القصير أطول من ٨٠ حرف: " + short.length, short.length in 1..80)
        assertTrue("الوصف الكامل أطول من ٤٠٠٠ حرف: " + full.length, full.length in 1..4000)
    }
}
