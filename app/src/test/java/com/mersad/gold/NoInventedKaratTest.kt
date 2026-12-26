package com.mersad.gold

import android.app.Activity
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * قاعدة المالك: مفيش عيار بيتخترع. السطر اللي مفيهوش عيار في الفاتورة لازم يفضل
 * من غير عيار (0) ويتوقف لحد ما المستخدم يختاره — مش يتحوّل ٢١ ويحسب عليه.
 *
 * الاختبار بيدخل من نفس الدالة اللي القراءة الحقيقية بتنادي عليها بعد ما تخلص
 * (applyOcrText)، وبعدها بيقرا الشاشة الحقيقية: السطر والعيار والإجمالي.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-420dpi")
class NoInventedKaratTest {

    private fun <T : View> collect(root: View, cls: Class<T>): List<T> {
        val out = ArrayList<T>()
        fun walk(v: View) {
            if (cls.isInstance(v)) out.add(cls.cast(v)!!)
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(root)
        return out
    }

    private fun openWithOcrText(text: String): Activity {
        val a = Robolectric.buildActivity(com.mersad.gold.ui.InvoiceEntryActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        // نفس الدالة اللي القراءة الحقيقية بتنادي عليها بعد ما تخلص.
        a.applyOcrText(text)
        shadowOf(Looper.getMainLooper()).idle()
        return a
    }

    @Test
    fun a_line_without_a_karat_does_not_get_karat_21_and_the_total_is_blocked() {
        val a = openWithOcrText("خاتم وزن ٤.٥ جم سعر الجرام ٥٦١٠")
        try {
            val texts = collect(a.window.decorView, TextView::class.java).map { it.text.toString() }
            assertTrue("مسار القراءة مامشاش أصلًا — مفيش سطر اتضاف. النصوص: " + texts.take(20),
                texts.any { it.contains("خاتم") })
            // الاختيار في الشاشة بيبان بالخط العريض (styleChoice) — مفيش عيار المفروض يبقى متحدد.
            val boldKarats = collect(a.window.decorView, Button::class.java)
                .filter { it.text.toString() in listOf("24", "21", "18") }
                .filter { it.typeface?.isBold == true }
                .map { it.text.toString() }
            assertTrue("السطر من غير عيار اتحددله عيار من نفسه: " + boldKarats, boldKarats.isEmpty())
            assertTrue("الإجمالي لازم يبقى «غير متاح» لحد ما العيار يتحدد. النصوص: " +
                texts.filter { it.contains("غير متاح") || it.contains("ج.م") }.take(10),
                texts.any { it.contains("غير متاح") })
        } finally {
            com.mersad.gold.ui.InvoiceEntryActivity.ocrOverride = null
        }
    }
}
