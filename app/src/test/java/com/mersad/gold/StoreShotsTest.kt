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
 * لقطات المتجر: 1080×1920 بالظبط (w360dp-h640dp-480dpi = 1080×1920 بكسل).
 * نفس الشاشات الحقيقية بنفس الـtheme، بأرقام gold.json المنشور.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h640dp-480dpi")
class StoreShotsTest {

    private val outDir = File(System.getProperty("shot.dir") ?: "/tmp/store-shots")

    /** أرقام gold.json المنشور (آخر تحديث 2026-12-24 22:30). */
    private fun seedPrices() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val prefs = ctx.getSharedPreferences("mersad_prices_v1", Context.MODE_PRIVATE)
        val snap = """
            {"origin":"goldjson","updatedAt":"2026-12-24T22:30:07+02:00","fetchedAt":1766600000000,
             "priceSource":"bullion-live","confirmed":true,"confirmedBy":"gramaty",
             "gold":{
               "24":{"sell":"6423","buy":"6400","label":"عيار 24"},
               "21":{"sell":"5620","buy":"5600","label":"عيار 21"},
               "18":{"sell":"4817","buy":"4800","label":"عيار 18"},
               "pound":{"sell":"44960","buy":"44800","label":"جنيه ذهب"},
               "ounce":{"label":"الأونصة (دولار)","usdOz":"3636.65"}},
             "silver":{"999":{"sell":"77","label":"فضة ٩٩٩","estimate":false},
                       "925":{"sell":"71.3","label":"فضة ٩٢٥","estimate":false},
                       "quarter":{"sell":"19250","label":"ربع كيلو فضة","estimate":false},
                       "half":{"sell":"38500","label":"نصف كيلو فضة","estimate":false}}}
        """.trimIndent()
        prefs.edit().putString("snap", snap).putLong("last_fetch", 1766600000000L).commit()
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

    private fun findScroll(root: View): android.widget.ScrollView? =
        collect(root, android.widget.ScrollView::class.java).firstOrNull()

    /** بيمرّر الشاشة لحد ما العنوان المطلوب يبقى على أول الشاشة (مفيش قطع في نص كلام). */
    private fun scrollToTitle(a: Activity, title: String) {
        val sv = findScroll(a.window.decorView) ?: return
        val target = collect(a.window.decorView, TextView::class.java)
            .firstOrNull { it.text?.toString() == title } ?: return
        var y = 0
        var v: View? = target
        while (v != null && v !== sv) {
            y += v.top
            v = v.parent as? View
        }
        sv.scrollTo(0, y)
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun shot(activity: Activity, name: String) {
        val dm = activity.resources.displayMetrics
        val w = dm.widthPixels
        val h = dm.heightPixels
        val decor: View = activity.window.decorView
        decor.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        )
        decor.layout(0, 0, w, h)
        shadowOf(Looper.getMainLooper()).idle()
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        decor.draw(Canvas(bmp))
        outDir.mkdirs()
        FileOutputStream(File(outDir, "$name.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("SHOT $name ${w}x${h}")
    }

    @Test
    fun prices() {
        seedPrices()
        val a = Robolectric.buildActivity(com.mersad.gold.ui.PricesActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        scrollToTitle(a, "الأسعار")
        shot(a, "01-prices")
    }

    @Test
    fun analyzerResult() {
        seedPrices()
        val a = Robolectric.buildActivity(com.mersad.gold.ui.InvoiceEntryActivity::class.java).setup().get()
        val decor = a.window.decorView
        shadowOf(Looper.getMainLooper()).idle()
        val edits = collect(decor, EditText::class.java)
        edits.getOrNull(0)?.setText("مجوهرات النور")
        edits.getOrNull(1)?.setText("12345")
        edits.getOrNull(2)?.setText("18/12/2026")
        edits.getOrNull(4)?.setText("119520")
        edits.getOrNull(5)?.setText("خاتم")
        edits.getOrNull(6)?.setText("21")
        edits.getOrNull(7)?.setText("500")
        edits.getOrNull(10)?.setText("1")
        edits.getOrNull(11)?.setText("5620")
        edits.getOrNull(12)?.setText("900")
        shadowOf(Looper.getMainLooper()).idle()
        collect(decor, Button::class.java)
            .firstOrNull { it.text.toString().contains("حلّل") }?.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        // النتيجة بتبني تحت الفورم في نفس الشاشة — بننزل عليها.
        findScroll(a.window.decorView)?.let {
            it.scrollTo(0, it.getChildAt(0).height)
            shadowOf(Looper.getMainLooper()).idle()
        }
        shot(a, "02-analyzer-result")
    }

    @Test
    fun beforeBuying() {
        seedPrices()
        val a = Robolectric.buildActivity(com.mersad.gold.ui.BeforeBuyingActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        val e = collect(a.window.decorView, EditText::class.java)
        e.getOrNull(0)?.setText("4")
        e.getOrNull(1)?.setText("5620")
        e.getOrNull(2)?.setText("600")
        shadowOf(Looper.getMainLooper()).idle()
        collect(a.window.decorView, Button::class.java)
            .firstOrNull { it.text.toString().contains("قيّم") }?.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        // من غير مؤشر كتابة ولا كيبورد في اللقطة
        collect(a.window.decorView, EditText::class.java).forEach { it.clearFocus() }
        a.currentFocus?.clearFocus()
        shadowOf(Looper.getMainLooper()).idle()
        shot(a, "03-before-buying")
    }

    @Test
    fun more() {
        seedPrices()
        val a = Robolectric.buildActivity(com.mersad.gold.ui.MoreActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        // «فحص الأزرار» بند تطوير موجود في debug بس — بيتشال من اللقطة
        // عشان اللقطة تمثّل نسخة المتجر اللي مش فيه.
        collect(a.window.decorView, Button::class.java)
            .firstOrNull { it.text.toString() == "فحص الأزرار" }
            ?.let { (it.parent as? ViewGroup)?.removeView(it) }
        shadowOf(Looper.getMainLooper()).idle()
        findScroll(a.window.decorView)?.scrollTo(0, 0)
        shadowOf(Looper.getMainLooper()).idle()
        shot(a, "04-more")
        // لقطة خامسة: تحت خالص عشان «حذف كل بياناتي» تبان
        findScroll(a.window.decorView)?.let {
            it.scrollTo(0, it.getChildAt(0).height)
            shadowOf(Looper.getMainLooper()).idle()
        }
        shot(a, "05-more-delete-all")
    }

    /** الرئيسية — الشاشة اللي المستخدم بيشوفها أول ما يفتح. */
    @Test
    fun home() {
        seedPrices()
        val a = Robolectric.buildActivity(com.mersad.gold.ui.HomeActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        shot(a, "06-home")
    }

    /** شاشة التصوير الجديدة — بكاميرا الإذن ممنوح، من غير كاميرا حقيقية في بيئة الاختبار. */
    @Test
    fun capture() {
        seedPrices()
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val app = ctx as android.app.Application
        org.robolectric.Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.CAMERA)
        // بنقول للنظام إن فيه كاميرا، وإلا الشاشة بتعرض حالة «مفيش كاميرا على الجهاز».
        org.robolectric.Shadows.shadowOf(app.packageManager)
            .setSystemFeature(android.content.pm.PackageManager.FEATURE_CAMERA_ANY, true)
        val a = Robolectric.buildActivity(com.mersad.gold.ui.CaptureActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        shot(a, "07-capture")
    }

    /** شاشة المراجعة — بنص قراءة حقيقي بيمر على نفس المحلل اللي الشاشة بتستخدمه. */
    @Test
    fun review() {
        seedPrices()
        val intent = android.content.Intent(
            ApplicationProvider.getApplicationContext(),
            com.mersad.gold.ui.ReviewActivity::class.java
        ).putExtra(com.mersad.gold.ui.CaptureActivity.EXTRA_RAW_TEXT,
            "مجوهرات النور\nخاتم عيار 21 الوزن 4.5 جم المصنعية 900 الدمغة 30 الضريبة 150")
        val a = Robolectric.buildActivity(com.mersad.gold.ui.ReviewActivity::class.java, intent).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        shot(a, "08-review")
    }
}
