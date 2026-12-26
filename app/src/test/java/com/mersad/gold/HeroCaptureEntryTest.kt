package com.mersad.gold

import android.view.View
import android.view.ViewGroup
import android.widget.Button
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * المحلل هو الواجهة: كارت الهيرو في الرئيسية («صوّر الفاتورة» + الدايرة) لازم يفتح
 * شاشة التصوير الجديدة، و«اكتب الأرقام» يفضل على المسار القديم، و«كاميرا الفاتورة»
 * في «المزيد» لسه موجودة كطريق تاني.
 *
 * بنقيس الرسم المحفوظ (أول رسم) عن قصد: شاشة الرئيسية بتجيب الملف الحيّ في الخلفية،
 * وده بيلخبط التوقيت في Robolectric.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-420dpi")
class HeroCaptureEntryTest {

    private fun all(v: View, out: MutableList<View> = ArrayList()): List<View> {
        out.add(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) all(v.getChildAt(i), out)
        return out
    }

    private fun home(): android.app.Activity =
        Robolectric.buildActivity(com.mersad.gold.ui.HomeActivity::class.java).create().get()

    private fun opened(a: android.app.Activity): String? {
        val next = shadowOf(a).nextStartedActivity
        assertNotNull("الضغط مفتحش أي شاشة", next)
        return next!!.component?.className
    }

    @Test
    fun the_hero_circle_opens_the_capture_screen() {
        val a = home()
        // الأيقونة جوّه الدايرة هي اللي شايلة الوصف، والضغط على الدايرة نفسها.
        val icon = all(a.window.decorView).firstOrNull {
            (it.contentDescription?.toString() ?: "") == "امسح فاتورة"
        }
        var ring: View? = icon
        while (ring != null && !ring.isClickable) ring = ring.parent as? View
        assertNotNull("دايرة المسح في كارت الهيرو مش موجودة", ring)
        ring!!.performClick()
        assertEquals("دايرة الهيرو لازم تفتح شاشة التصوير",
            com.mersad.gold.ui.CaptureActivity::class.java.name, opened(a))
    }

    @Test
    fun the_shoot_button_opens_the_capture_screen() {
        val a = home()
        val shoot = all(a.window.decorView).filterIsInstance<Button>()
            .firstOrNull { it.text?.toString() == "صوّر الفاتورة" }
        assertNotNull("زرار «صوّر الفاتورة» مش موجود في كارت الهيرو", shoot)
        shoot!!.performClick()
        assertEquals("زرار «صوّر الفاتورة» لازم يفتح شاشة التصوير",
            com.mersad.gold.ui.CaptureActivity::class.java.name, opened(a))
    }

    @Test
    fun the_type_numbers_button_still_opens_the_old_entry() {
        val a = home()
        val type = all(a.window.decorView).filterIsInstance<Button>()
            .firstOrNull { it.text?.toString() == "اكتب الأرقام" }
        assertNotNull("زرار «اكتب الأرقام» مش موجود", type)
        type!!.performClick()
        assertEquals("«اكتب الأرقام» لازم يفضل على مسار الإدخال اليدوي القديم",
            com.mersad.gold.ui.InvoiceEntryActivity::class.java.name, opened(a))
    }

    @Test
    fun the_more_screen_still_lists_the_capture_entry() {
        val a = Robolectric.buildActivity(com.mersad.gold.ui.MoreActivity::class.java).create().get()
        // في شبكة «المزيد» المدخل بلاطة (أيقونة + نص) مش زرار.
        val label = all(a.window.decorView).filterIsInstance<android.widget.TextView>()
            .firstOrNull { it.text?.toString() == "كاميرا الفاتورة" }
        assertNotNull("مدخل «كاميرا الفاتورة» اتشال من «المزيد»", label)
        var tile: View? = label
        while (tile != null && !tile.isClickable) tile = tile.parent as? View
        assertNotNull("بلاطة «كاميرا الفاتورة» مش قابلة للضغط", tile)
        tile!!.performClick()
        assertEquals("مدخل «المزيد» لازم يفتح شاشة التصوير",
            com.mersad.gold.ui.CaptureActivity::class.java.name, opened(a))
    }
}
