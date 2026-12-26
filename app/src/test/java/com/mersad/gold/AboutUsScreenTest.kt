package com.mersad.gold

import android.os.Looper
import android.view.View
import android.view.ViewGroup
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

/** «من نحن»: مدخل في «المزيد» بأيقونة، وشاشة فيها الوصف والإصدار والسياسة والإيميل. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AboutUsScreenTest {

    private fun texts(root: View): List<String> {
        val out = ArrayList<String>()
        fun walk(v: View) {
            if (v is TextView) out.add(v.text?.toString() ?: "")
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(root)
        return out
    }

    private fun buttons(root: View): List<Button> {
        val out = ArrayList<Button>()
        fun walk(v: View) {
            if (v is Button) out.add(v)
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(root)
        return out
    }

    @Test
    fun the_more_screen_has_an_about_us_entry_with_its_own_icon() {
        val a = Robolectric.buildActivity(com.mersad.gold.ui.MoreActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        val b = buttons(a.window.decorView).firstOrNull { it.text?.toString() == "من نحن" }
        assertNotNull("مفيش مدخل «من نحن» في المزيد", b)
        assertNotNull("مدخل «من نحن» من غير أيقونة",
            b!!.compoundDrawablesRelative.firstOrNull())
        b.performClick()
        val next = shadowOf(a).nextStartedActivity
        assertNotNull("الضغط على «من نحن» مفتحش شاشة", next)
        assertTrue("فتح شاشة تانية: " + next!!.component?.className,
            next.component?.className == com.mersad.gold.ui.AboutUsActivity::class.java.name)
    }

    @Test
    fun the_screen_carries_the_listing_description_version_policy_and_email() {
        val a = Robolectric.buildActivity(com.mersad.gold.ui.AboutUsActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        val t = texts(a.window.decorView)
        assertTrue("مفيش عنوان «من نحن»", t.contains("من نحن"))
        assertTrue("وصف الليستنج مش موجود", t.any { it.contains("تطبيق لتحليل فاتورة الذهب") })
        assertTrue("قسم «إيه اللي التطبيق بيعمله» مش موجود", t.contains("إيه اللي التطبيق بيعمله"))
        assertTrue("قسم «الأسعار استرشادية» مش موجود", t.contains("الأسعار استرشادية"))
        // رقم الإصدار من البيلد نفسه — الرفع الجاي مش هيكسر الاختبار.
        assertTrue("الإصدار مش موجود (المتوقع " + BuildConfig.VERSION_NAME + " / " + BuildConfig.VERSION_CODE + ")",
            t.any { it.contains(BuildConfig.VERSION_NAME) && it.contains(BuildConfig.VERSION_CODE.toString()) })
        assertTrue("الإيميل مش موجود", t.any { it.contains("elsayed.app.support@gmail.com") })
        assertTrue("زرار السياسة مش موجود", buttons(a.window.decorView).any { it.text?.toString() == "سياسة الخصوصية" })
    }
}
