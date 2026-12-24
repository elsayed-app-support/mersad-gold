package com.mersad.gold

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * «فحص الأزرار» لازم يقول الحقيقة. كان بيبني ComponentName باسم `java.lang.Class`
 * (لأنه بياخد `X::class.java.javaClass.name`)، فكان بيقول عن كل شاشة «مش مسجّلة».
 * ده أسوأ من مفيش فحص: بيطمن بالعكس.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-420dpi")
class ButtonsCheckScreenTest {

    private fun texts(root: View): List<TextView> {
        val out = ArrayList<TextView>()
        fun walk(v: View) {
            if (v is TextView) out.add(v)
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(root)
        return out
    }

    /** بيمشي الشاشة لحد ما كل البنود تخلص (الفحص بيتنفّذ على خيط). */
    private fun runCheck(a: com.mersad.gold.ui.ButtonsCheckActivity) {
        val buttons = ArrayList<Button>()
        fun walk(v: View) {
            if (v is Button) buttons.add(v)
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(a.window.decorView)
        buttons.firstOrNull { it.text.toString().contains("افحص") }?.performClick()
        val deadline = System.currentTimeMillis() + 6000
        while (System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            val pending = texts(a.window.decorView).count { it.text.toString().contains("بنفحص") }
            if (pending == 0) break
            Thread.sleep(100)
        }
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun no_check_reports_the_literal_class_name() {
        val a = Robolectric.buildActivity(com.mersad.gold.ui.ButtonsCheckActivity::class.java).setup().get()
        runCheck(a)
        val bad = texts(a.window.decorView).map { it.text.toString() }.filter { it.contains("java.lang.Class") }
        assertTrue("في بنود بتقول java.lang.Class بدل اسم الشاشة: " + bad, bad.isEmpty())
    }

    @Test
    fun every_screen_check_reports_success_for_a_registered_screen() {
        val a = Robolectric.buildActivity(com.mersad.gold.ui.ButtonsCheckActivity::class.java).setup().get()
        runCheck(a)
        val all = texts(a.window.decorView).map { it.text.toString() }
        val screenNames = listOf(
            "شاشة سياسة الخصوصية", "شاشة عن التطبيق", "شاشة الأسعار", "شاشة حاسبة الزكاة",
            "محلل الفواتير", "شاشة جواز الصفقة", "سجل التحليلات والجوازات",
            "محفظتي (الشاشة)", "التحليلات", "النسخة الاحتياطية"
        )
        val failures = ArrayList<String>()
        screenNames.forEach { name ->
            val idx = all.indexOfFirst { it == name }
            assertTrue("البند مش موجود في الشاشة: $name", idx >= 0)
            val status = all.getOrNull(idx + 1) ?: ""
            if (!status.startsWith("شغال")) failures.add(name + " → " + status)
        }
        assertTrue("بنود شاشات مش مسجلة/غلط: " + failures, failures.isEmpty())
    }

    @Test
    fun the_screen_shows_a_row_for_every_check_it_runs() {
        val a = Robolectric.buildActivity(com.mersad.gold.ui.ButtonsCheckActivity::class.java).setup().get()
        runCheck(a)
        val all = texts(a.window.decorView).map { it.text.toString() }
        val running = all.count { it.startsWith("شغال") || it.startsWith("محتاج خطوة") }
        assertTrue("عدد البنود المنفذة قليل: " + running, running >= 14)
    }
}
