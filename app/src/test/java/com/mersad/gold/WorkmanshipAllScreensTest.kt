package com.mersad.gold

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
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

/**
 * المصنعية بالجرام على الأربع شاشات بنفس المنطق: المحلل · قبل الشراء · المراجعة · الحاسبة.
 * المرجع ٥٪ من سعر الجرام، وحكم واحد، والفرق بالجنيه.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h640dp-480dpi")
class WorkmanshipAllScreensTest {

    private val outDir = File(System.getProperty("shot.dir") ?: "/tmp/wm4-shots")

    private fun seed() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val snap = """
            {"origin":"goldjson","updatedAt":"2026-12-26T12:17:16+02:00","fetchedAt":${System.currentTimeMillis()},
             "priceSource":"bullion-live","confirmed":true,
             "gold":{"24":{"sell":"6429","buy":"6400","label":"عيار 24"},
                     "21":{"sell":"6429","buy":"6400","label":"عيار 21"},
                     "18":{"sell":"4817","buy":"4800","label":"عيار 18"},
                     "pound":{"sell":"45000","buy":"44800","label":"جنيه ذهب"},
                     "half":{"sell":"22500","label":"نصف جنيه"},
                     "quarter":{"sell":"11250","label":"ربع جنيه"}},
             "usdPerGram21":104.22,"silver":{}}
        """.trimIndent()
        ctx.getSharedPreferences("mersad_prices_v1", Context.MODE_PRIVATE).edit()
            .putString("snap", snap).putLong("last_fetch", System.currentTimeMillis()).commit()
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
        val anchor = collect(decor, TextView::class.java).firstOrNull { it.text.toString().contains("نطاق السوق المتعارف عليه") }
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
        FileOutputStream(File(outDir, "$name.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun texts(a: Activity): List<String> =
        collect(a.window.decorView, TextView::class.java).map { it.text.toString() }

    private fun assertReference(t: List<String>, who: String, expectedDiff: String = "2,007.50") {
        assertTrue("$who: المرجع 321.45 مش ظاهر: " + t.takeLast(20), t.any { it.contains("321.45") })
        assertTrue("$who: المصنعية 600 ج/جم مش ظاهرة: " + t.takeLast(20),
            t.any { it.contains("600") && it.contains("ج/جم") })
        // الحكم بقى نطاق سوق: 600+1.50 دمغة = 601.50 ج/جم → فوق نطاق المشغول السادة (١٠٠–١٨٠)
        // بـ٤٢١.٥٠ ج/جم × ٥ جم = 2,007.50
        assertTrue("$who: حكم النطاق مش ظاهر: " + t.takeLast(25), t.any { it.contains("أعلى من النطاق") })
        assertTrue("$who: الفرق عن أقرب حد $expectedDiff مش ظاهر: " + t.takeLast(25), t.any { it.contains(expectedDiff) })
        // سطر معلومة الـ٥٪ لسه موجود (معلومة، مش حكم)
        assertTrue("$who: سطر الـ٥٪ مش ظاهر", t.any { it.contains("1,392.75") })
    }

    @Test
    fun one_the_analyzer() {
        seed()
        val a = Robolectric.buildActivity(com.mersad.gold.ui.InvoiceEntryActivity::class.java).setup().get()
        a.setPieceType(com.mersad.gold.analyzer.WorkmanshipRanges.PieceType.CLASSIC_21)
        shadowOf(Looper.getMainLooper()).idle()
        a.applyOcrText("مجوهرات النور\nخاتم عيار 21 الوزن 5 جم سعر الجرام 6429")
        shadowOf(Looper.getMainLooper()).idle()
        a.setWorkmanshipForTest(null, "600")
        collect(a.window.decorView, Button::class.java).firstOrNull { it.text.toString().contains("حلّل") }?.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertReference(texts(a), "المحلل")
        shot(a, "1-analyzer")
    }

    @Test
    fun two_before_buying() {
        seed()
        val a = Robolectric.buildActivity(com.mersad.gold.ui.BeforeBuyingActivity::class.java).setup().get()
        a.setPieceType(com.mersad.gold.analyzer.WorkmanshipRanges.PieceType.CLASSIC_21)
        shadowOf(Looper.getMainLooper()).idle()
        val edits = collect(a.window.decorView, EditText::class.java)
        edits.getOrNull(0)?.setText("5")        // الوزن
        edits.getOrNull(1)?.setText("6429")     // سعر الجرام
        edits.getOrNull(2)?.setText("600")      // المصنعية ج/جم
        shadowOf(Looper.getMainLooper()).idle()
        collect(a.window.decorView, Button::class.java)
            .firstOrNull { it.text.toString().contains("قيّم") }?.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertReference(texts(a), "قبل الشراء")
        shot(a, "2-before-buying")
    }

    @Test
    fun three_review_screen() {
        seed()
        val a = Robolectric.buildActivity(com.mersad.gold.ui.ReviewActivity::class.java).setup().get()
        a.setPieceType(com.mersad.gold.analyzer.WorkmanshipRanges.PieceType.CLASSIC_21)
        shadowOf(Looper.getMainLooper()).idle()
        a.applyValue("weight", "5")
        a.applyValue("karat", "21")
        a.applyValue("workmanship", "3000")
        a.applyValue("workmanshipPerGram", "600")
        shadowOf(Looper.getMainLooper()).idle()
        // مخرج renderAppSection نفسه (لوحة الأرقام بتحجب الشجرة، فبنقرا الكارت مباشرة).
        val t = a.appSectionTexts()
        assertTrue("المرجع 321.45 مش متحقن: $t", t.any { it.contains("321.45") })
        assertTrue("المصنعية 600 ج/جم مش متحقنة: $t", t.any { it.contains("600") && it.contains("ج/جم") })
        assertTrue("حكم النطاق مش متحقن: $t", t.any { it.contains("من النطاق") })
        assertTrue("سطر الـ٥٪ مش متحقن: $t", t.any { it.contains("1,392.75") })
        shot(a, "3-review")
    }

    @Test
    fun three_review_per_gram_alone_reaches_the_total_and_the_handoff() {
        seed()
        val a = Robolectric.buildActivity(com.mersad.gold.ui.ReviewActivity::class.java).setup().get()
        a.setPieceType(com.mersad.gold.analyzer.WorkmanshipRanges.PieceType.CLASSIC_21)
        shadowOf(Looper.getMainLooper()).idle()
        // الحقل الجديد لوحده — من غير خانة الإجمالي خالص.
        a.applyValue("weight", "5")
        a.applyValue("karat", "21")
        a.applyValue("workmanshipPerGram", "600")
        shadowOf(Looper.getMainLooper()).idle()
        val t = a.appSectionTexts()
        // 6,429 × 5 = 32,145 + مصنعية 600×5 = 3,000 → 35,145
        assertTrue("الإجمالي ناقص المصنعية (لازم 35,145): $t", t.any { it.contains("35,145") })
        assertTrue("الإجمالي الغلط 32,145 لسه ظاهر: $t", t.none { it.contains("32,145") })

        // التسليم لازم ينقل المصنعية للجرام — مش صفر.
        java.lang.reflect.Method::class.java // no-op لإبقاء الـimports زي ما هي
        val m = a.javaClass.getDeclaredMethod("handOff")
        m.isAccessible = true
        m.invoke(a)
        val draft = com.mersad.gold.prices.PriceStore(a).getString("invoice_draft").orEmpty()
        assertTrue("الفاتورة اتسلمت من غير مصنعية: $draft",
            draft.contains("3000") || draft.contains("3,000"))
    }

    @Test
    fun four_calculator() {
        seed()
        val a = Robolectric.buildActivity(com.mersad.gold.ui.CalculatorActivity::class.java).setup().get()
        a.setPieceType(com.mersad.gold.analyzer.WorkmanshipRanges.PieceType.CLASSIC_21)
        shadowOf(Looper.getMainLooper()).idle()
        val edits = collect(a.window.decorView, EditText::class.java)
        edits.getOrNull(0)?.setText("5")
        edits.getOrNull(1)?.setText("600")
        shadowOf(Looper.getMainLooper()).idle()
        collect(a.window.decorView, Button::class.java)
            .firstOrNull { it.text.toString().contains("احسب") }?.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertReference(texts(a), "الحاسبة", "2,000")
        shot(a, "4-calculator")
    }
}
