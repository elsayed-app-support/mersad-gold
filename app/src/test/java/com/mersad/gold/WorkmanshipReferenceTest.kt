package com.mersad.gold

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal

/**
 * «المصنعية المتعارف عليها ٥٪ على الجرام»: مرجع = قيمة الذهب × ٥٪، ونسبة المصنعية،
 * وحكم بثلاث حالات، والفرق بالجنيه. المثال: قيمة ذهب 39,128.50 ومصنعية 1,000.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h640dp-480dpi")
class WorkmanshipReferenceTest {

    private val outDir = File(System.getProperty("shot.dir") ?: "/tmp/work-shots")

    private fun bd(v: String) = BigDecimal(v)

    @Test
    fun the_reference_is_five_percent_of_the_gold_value() {
        val c = com.mersad.gold.analyzer.InvoiceMath.checkWorkmanship(bd("39128.50"), bd("1000"))!!
        assertEquals("مرجع ٥٪ غلط", 0, bd("1956.43").compareTo(c.referenceAmount))
        assertEquals("نسبة المصنعية غلط", 0, bd("2.56").compareTo(c.actualPct))
        assertEquals("الفرق غلط", 0, bd("-956.43").compareTo(c.difference))
        assertTrue("الحكم لازم يكون أقل من المتعارف: " + c.verdict, c.verdict.contains("أقل من المتعارف"))
    }

    @Test
    fun the_per_gram_difference_is_computed_from_the_unrounded_reference() {
        // سعر الجرام 7,825.70 → مرجع الجرام 391.285. الفرق لازم يتحسب من الرقم ده مش من 391.29،
        // وإلا بيطلع 956.45 بدل 956.43 (نفس الغلطة اللي المالك صحّحها).
        val c = com.mersad.gold.analyzer.InvoiceMath.checkWorkmanshipPerGram(bd("7825.70"), bd("200"), bd("5"))!!
        assertEquals("مرجع الجرام المعروض غلط", 0, bd("391.29").compareTo(c.referencePerGram))
        assertEquals("الفرق بالجنيه غلط", 0, bd("-956.43").compareTo(c.differenceTotal))
        assertEquals("النسبة غلط", 0, bd("2.56").compareTo(c.actualPct))
        assertTrue("الحكم غلط: " + c.verdict, c.verdict.contains("أقل من المتعارف"))
    }

    @Test
    fun exactly_five_percent_is_matching_and_more_is_above() {
        val match = com.mersad.gold.analyzer.InvoiceMath.checkWorkmanship(bd("10000"), bd("500"))!!
        assertEquals(0, bd("500").compareTo(match.referenceAmount))
        assertTrue("مطابق؟ " + match.verdict, match.verdict.contains("مطابق"))
        val above = com.mersad.gold.analyzer.InvoiceMath.checkWorkmanship(bd("10000"), bd("900"))!!
        assertEquals(0, bd("400").compareTo(above.difference))
        assertTrue("أعلى؟ " + above.verdict, above.verdict.contains("أعلى"))
    }

    @Test
    fun no_comparison_when_there_is_no_workmanship() {
        assertEquals(null, com.mersad.gold.analyzer.InvoiceMath.checkWorkmanship(bd("10000"), null))
        assertEquals(null, com.mersad.gold.analyzer.InvoiceMath.checkWorkmanship(null, bd("500")))
    }

    private fun <T : View> collect(root: View, cls: Class<T>): List<T> {
        val out = ArrayList<T>()
        fun walk(v: View) {
            if (cls.isInstance(v)) out.add(cls.cast(v)!!)
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(root)
        return out
    }

    @Test
    fun the_result_screen_shows_the_five_percent_comparison_on_the_real_numbers() {
        val a: Activity = Robolectric.buildActivity(com.mersad.gold.ui.InvoiceEntryActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        val decor = a.window.decorView
        // نفس مسار القراءة: بنمرر نص فيه الوزن وسعر الجرام والمصنعية.
        (a as com.mersad.gold.ui.InvoiceEntryActivity).applyOcrText(
            "مجوهرات النور\nخاتم عيار 21 الوزن 5 جم سعر الجرام 7825.70 المصنعية 1000")
        shadowOf(Looper.getMainLooper()).idle()
        collect(decor, Button::class.java).firstOrNull { it.text.toString().contains("حلّل") }?.performClick()
        shadowOf(Looper.getMainLooper()).idle()

        val texts = collect(decor, TextView::class.java).map { it.text.toString() }
        assertTrue("قيمة الذهب 39,128.50 مش ظاهرة: $texts", texts.any { it.contains("39,128.50") })
        // الشاشة بتعرض المرجع للجرام (391.29) والفرق بالجنيه — مش المرجع الإجمالي القديم.
        assertTrue("مرجع الجرام 391.29 مش ظاهر: $texts", texts.any { it.contains("391.29") })
        assertTrue("سطر «المرجع (٥٪ من سعر الجرام)» مش ظاهر: $texts",
            texts.any { it.contains("المرجع (٥٪ من سعر الجرام)") })
        // نسبة 2.56٪ بتتحقق في اختبار الوحدة على InvoiceMath (الشاشة بتعرض الحكم والنسبة ضمنًا في «٥٪»).
        assertTrue("الحكم مش ظاهر: $texts", texts.any { it.contains("أقل من المتعارف") })
        assertTrue("الفرق 956.43 مش ظاهر: $texts", texts.any { it.contains("956.43") })
        assertTrue("لسه فيه سطر «مفيش مقارنة مصنعية»: $texts", texts.none { it.contains("مفيش مقارنة مصنعية") })

        // بنمرّر لحد ما سطر «مرجع المصنعية» يبان في نص الشاشة.
        val anchor = collect(decor, TextView::class.java).firstOrNull { it.text.toString().contains("المرجع (٥٪") }
        val scroll = collect(decor, android.widget.ScrollView::class.java).firstOrNull()
        if (anchor != null && scroll != null) {
            val loc = IntArray(2).also { anchor.getLocationInWindow(it) }
            val sloc = IntArray(2).also { scroll.getLocationInWindow(it) }
            scroll.scrollTo(0, (loc[1] - sloc[1] + scroll.scrollY - 260).coerceAtLeast(0))
            shadowOf(Looper.getMainLooper()).idle()
        }
        val dm = a.resources.displayMetrics
        decor.measure(View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.EXACTLY))
        decor.layout(0, 0, dm.widthPixels, dm.heightPixels)
        shadowOf(Looper.getMainLooper()).idle()
        val bmp = Bitmap.createBitmap(dm.widthPixels, dm.heightPixels, Bitmap.Config.ARGB_8888)
        decor.draw(Canvas(bmp))
        outDir.mkdirs()
        FileOutputStream(File(outDir, "workmanship-5pct.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
