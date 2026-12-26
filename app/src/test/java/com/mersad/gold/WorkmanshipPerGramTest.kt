package com.mersad.gold

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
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
 * المصنعية زي ما الصايغ بيقولها: ج/جم. المرجع ٥٪ من سعر الجرام، والفرق بالجنيه،
 * وحكم واحد بس. وإدخال الإجمالي بدل الجرام لازم يطلّع نفس النتيجة.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h640dp-480dpi")
class WorkmanshipPerGramTest {

    private val outDir = File(System.getProperty("shot.dir") ?: "/tmp/wpg-shots")
    private fun bd(v: String) = BigDecimal(v)

    @Test
    fun the_reference_is_five_percent_of_the_gram_price_and_the_difference_is_per_gram_times_weight() {
        val c = com.mersad.gold.analyzer.InvoiceMath.checkWorkmanshipPerGram(bd("6429"), bd("600"), bd("5"))!!
        assertEquals("المرجع/جم غلط", 0, bd("321.45").compareTo(c.referencePerGram))
        assertEquals("الفرق بالجنيه غلط", 0, bd("1392.75").compareTo(c.differenceTotal))
        assertTrue("الحكم لازم يكون أعلى: " + c.verdict, c.verdict.contains("أعلى"))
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

    private fun shot(a: Activity, name: String) {
        val decor = a.window.decorView
        val anchor = collect(decor, TextView::class.java).firstOrNull { it.text.toString().contains("المرجع (٥٪") }
        val scroll = collect(decor, android.widget.ScrollView::class.java).firstOrNull()
        if (anchor != null && scroll != null) {
            val loc = IntArray(2).also { anchor.getLocationInWindow(it) }
            val sloc = IntArray(2).also { scroll.getLocationInWindow(it) }
            scroll.scrollTo(0, (loc[1] - sloc[1] + scroll.scrollY - 300).coerceAtLeast(0))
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
        FileOutputStream(File(outDir, "$name.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun run(total: String?, perGram: String?, name: String): List<String> {
        val a = Robolectric.buildActivity(com.mersad.gold.ui.InvoiceEntryActivity::class.java).setup().get()
        a.setPieceType(com.mersad.gold.analyzer.WorkmanshipRanges.PieceType.CLASSIC_21)
        shadowOf(Looper.getMainLooper()).idle()
        a.applyOcrText("مجوهرات النور\nخاتم عيار 21 الوزن 5 جم سعر الجرام 6429")
        shadowOf(Looper.getMainLooper()).idle()
        a.setWorkmanshipForTest(total, perGram)
        shadowOf(Looper.getMainLooper()).idle()
        collect(a.window.decorView, Button::class.java)
            .firstOrNull { it.text.toString().contains("حلّل") }?.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        shot(a, name)
        return collect(a.window.decorView, TextView::class.java).map { it.text.toString() }
    }

    @Test
    fun per_gram_entry_600_shows_the_reference_and_one_verdict() {
        val t = run(total = null, perGram = "600", name = "wpg-per-gram")
        assertTrue("المصنعية/جم مش ظاهرة. آخر النصوص: " + t.takeLast(18), t.any { it.contains("600") && it.contains("ج/جم") })
        assertTrue("المرجع 321.45 مش ظاهر: $t", t.any { it.contains("321.45") })
        assertTrue("الفرق 1,392.75 مش ظاهر: $t", t.any { it.contains("1,392.75") })
        // الحكم بقى نطاق سوق: 600+1.50 = 601.50 ج/جم فوق نطاق المشغول السادة (١٠٠–١٨٠)
        assertTrue("حكم النطاق مش ظاهر: $t", t.any { it.contains("أعلى من النطاق") })
        // حكم واحد بس على الشاشة
        assertTrue("فيه أكتر من حكم: " + t.filter { it.contains("من النطاق") }, t.count { it.contains("أعلى من النطاق") || it.contains("أقل من النطاق") || it.contains("داخل النطاق") } == 1)
        assertTrue("مرجعية BTC لازم تبقى محايدة: $t",
            t.any { it.contains("مرجعية منتج BTC") && it.contains("مش سعر سوق") })
    }

    @Test
    fun total_entry_3000_gives_the_same_per_gram_number() {
        val t = run(total = "3000", perGram = null, name = "wpg-total")
        assertTrue("المصنعية/جم (600) مش ظاهرة. آخر النصوص: " + t.takeLast(18), t.any { it.contains("600") && it.contains("ج/جم") })
        assertTrue("المرجع 321.45 مش ظاهر: $t", t.any { it.contains("321.45") })
        assertTrue("الفرق 1,392.75 مش ظاهر: $t", t.any { it.contains("1,392.75") })
    }
}
