package com.mersad.gold

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.Button
import android.widget.TextView
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * شاشة السياسة: بتعرض الصفحة المنشورة، والنسخة اللي جوه التطبيق ملخص احتياطي قصير بس.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PrivacyScreenTest {

    private fun build(): com.mersad.gold.ui.PrivacyActivity =
        Robolectric.buildActivity(com.mersad.gold.ui.PrivacyActivity::class.java).setup().get()
            .also { shadowOf(Looper.getMainLooper()).idle() }

    private fun <T : View> collect(root: View, cls: Class<T>): List<T> {
        val out = ArrayList<T>()
        fun walk(v: View) {
            if (cls.isInstance(v)) out.add(cls.cast(v)!!)
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(root)
        return out
    }

    private fun texts(root: View): List<String> = collect(root, TextView::class.java).map { it.text?.toString() ?: "" }

    @Test
    fun the_published_page_is_what_the_screen_loads() {
        val a = build()
        val webs = collect(a.window.decorView, WebView::class.java)
        assertTrue("مفيش WebView في الشاشة", webs.isNotEmpty())
        val url = webs.first().url ?: webs.first().originalUrl
        assertTrue("الصفحة المحمّلة مش السياسة المنشورة: $url",
            url != null && url.contains("elsayed-app-support.github.io/policies/mersad-gold.html"))
    }

    @Test
    fun the_bundled_fallback_says_it_is_a_fallback() {
        val a = build()
        val t = texts(a.window.decorView)
        assertTrue("الملخص مش مكتوب إنه احتياطي: $t", t.any { it.contains("نسخة مختصرة احتياطية") })
        assertTrue("الملخص مش بيوجّه للصفحة", t.any { it.contains("elsayed-app-support.github.io/policies") })
    }

    @Test
    fun the_full_policy_is_not_duplicated_in_the_app() {
        val a = build()
        val t = texts(a.window.decorView).joinToString(" ")
        listOf("المسؤولية والضمانات", "القانون والاختصاص", "الأطفال", "pdpc.gov.eg").forEach {
            assertTrue("«$it» موجودة جوه التطبيق — دي نسخة مكرّرة من السياسة", !t.contains(it))
        }
    }

    @Test
    fun the_open_button_targets_the_published_url() {
        val a = build()
        val b = collect(a.window.decorView, Button::class.java)
            .firstOrNull { it.text?.toString()?.contains("افتح النسخة المنشورة") == true }
        assertNotNull("مفيش زرار لفتح الصفحة المنشورة", b)
        b!!.performClick()
        val next = shadowOf(a).nextStartedActivity
        assertNotNull("الزرار مفتحش حاجة", next)
        assertTrue("الزرار فتح: " + next!!.data, next.data.toString().contains("policies/mersad-gold.html"))
    }

    @Test
    fun no_drive_link_and_no_arabic_indic_digits_in_the_bundled_copy() {
        val a = build()
        val t = texts(a.window.decorView).joinToString(" ")
        assertTrue("فيه لينك Drive", !t.contains("drive.google.com", ignoreCase = true))
        assertTrue("فيه أرقام هندية في نص السياسة", !Regex("[٠-٩]").containsMatchIn(t))
    }
}
