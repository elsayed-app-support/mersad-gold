package com.mersad.gold

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.mersad.gold.domain.PrivacyText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * وسيلة التواصل في سياسة الخصوصية: بريد حقيقي أكده المالك، بيظهر كنص يتنسخ في الشاشة.
 * القسم ده كان بيقول «مفيش بريد دعم» — وده كان هيرفضه المتجر، ومش بيوصّل حد بحد.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-420dpi")
class PrivacyContactTest {

    private val email = "elsayed.app.support@gmail.com"

    private fun texts(root: View): List<TextView> {
        val out = ArrayList<TextView>()
        fun walk(v: View) {
            if (v is TextView) out.add(v)
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(root)
        return out
    }

    @Test
    fun the_support_email_is_the_one_the_owner_confirmed() {
        assertEquals(email, PrivacyText.SUPPORT_EMAIL)
    }

    @Test
    fun the_policy_text_contains_the_email_and_no_longer_denies_having_one() {
        val all = PrivacyText.sections().joinToString("\n") { it.title + "\n" + it.paragraphs.joinToString("\n") }
        assertTrue("البريد لازم يكون في النص", all.contains(email))
        assertFalse("مينفعش نقول إن مفيش بريد دعم", all.contains("مفيش بريد دعم"))
        assertFalse("مينفعش نقول إن مفيش وسيلة تواصل", all.contains("مفيش وسيلة تواصل"))
    }

    @Test
    fun the_bundled_copy_names_the_support_email() {
        // السياسة الكاملة على الصفحة المنشورة؛ اللي في التطبيق ملخص احتياطي،
        // والمطلوب إنه يذكر البريد عشان المستخدم يلاقي وسيلة تواصل حتى أوفلاين.
        val all = PrivacyText.sections().joinToString("\n") { it.paragraphs.joinToString("\n") }
        assertTrue("الملخص لازم يذكر بريد الدعم", all.contains(email))
        assertTrue("الملخص لازم يوجّه للصفحة المنشورة", all.contains(PrivacyText.PUBLIC_URL))
    }

    @Test
    fun the_privacy_screen_shows_the_email_as_selectable_text() {
        val a = Robolectric.buildActivity(com.mersad.gold.ui.PrivacyActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        val all = texts(a.window.decorView)
        val withEmail = all.filter { it.text.toString().contains(email) }
        assertTrue("الشاشة لازم تعرض البريد", withEmail.isNotEmpty())
        assertTrue("البريد يبقى نص قابل للنسخ", withEmail.all { it.isTextSelectable })
    }
}
