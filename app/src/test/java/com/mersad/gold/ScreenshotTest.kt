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
import android.widget.ScrollView
import android.widget.Spinner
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
 * يفتح شاشات التطبيق الحقيقية على JVM ويرسمها بنفس محرّك أندرويد (Robolectric native graphics)،
 * ويحفظ لقطات 1080×2400. مش محاكي جهاز — بس نفس الكود ونفس الـViews ونفس الـtheme.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-420dpi")
class ScreenshotTest {

    private val outDir = File(System.getProperty("shot.dir") ?: "/tmp/shots")

    private fun seedPrices() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val prefs = ctx.getSharedPreferences("mersad_prices_v1", Context.MODE_PRIVATE)
        val snap = """
            {"origin":"goldjson","updatedAt":"2026-12-24T15:01:06+02:00","fetchedAt":1766581266000,
             "priceSource":"bullion-live","confirmed":false,
             "unconfirmedReason":"المصدر الأساسي (الذهب اليوم) واقف من 973 دقيقة — الأرقام من جولد بيليون ومش مؤكدة من مصدر تاني",
             "gold":{
               "24":{"sell":"6411","buy":"6388","label":"عيار 24"},
               "22":{"sell":"5877","buy":"5856","label":"عيار 22"},
               "21":{"sell":"5610","buy":"5590","label":"عيار 21"},
               "18":{"sell":"4809","buy":"4792","label":"عيار 18"},
               "14":{"sell":"3740","buy":"3726","label":"عيار 14"},
               "pound":{"sell":"44880","buy":"44720","label":"جنيه ذهب"},
               "ounce":{"label":"الأونصة (دولار)","usdOz":"3638.83"}},
             "silver":{"999":{"sell":"77","label":"فضة ٩٩٩","estimate":false},
                       "925":{"sell":"71.3","label":"فضة ٩٢٥","estimate":false},
                       "quarter":{"sell":"19250","label":"ربع كيلو فضة","estimate":false},
                       "half":{"sell":"38500","label":"نصف كيلو فضة","estimate":false}},
             "confirmedBy":"gramaty"}
        """.trimIndent()
        prefs.edit()
            .putString("snap", snap)
            .putLong("last_fetch", 1766000000000L)
            .putString("hist_2026-12-21", "21=5790;24=6617;18=4963;usd_g=190.12;origin=daha")
            .putString("hist_2026-12-22", "21=5805;24=6634;18=4977;usd_g=191.40;origin=daha")
            .putString("hist_2026-12-23", "21=5812;24=6641;18=4983;usd_g=192.05;origin=daha")
            .putString("hist_2026-12-24", "21=5790;24=6617;18=4963;usd_g=190.77;origin=daha")
            .apply()
    }

    /** بيدّي الخيوط الخلفية وقت تخلص، وبيحرّك الـmain looper زي ما الجهاز بيعمل. */
    private fun pump(ms: Long) {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(120)
        }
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
        FileOutputStream(File(outDir, "$name.png")).use {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        println("SHOT $name ${w}x${h}")
    }

    private fun findScroll(root: View): ScrollView? {
        if (root is ScrollView) return root
        if (root is ViewGroup) for (i in 0 until root.childCount) findScroll(root.getChildAt(i))?.let { return it }
        return null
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
    fun home() {
        seedPrices()
        val a = Robolectric.buildActivity(com.mersad.gold.ui.HomeActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        val btns = collect(a.window.decorView, Button::class.java)
        val b0 = btns.firstOrNull()
        println("BTN class=" + (b0?.javaClass?.name) + " tint=" + (b0?.backgroundTintList) + " text=" + b0?.text)
        val tv = android.util.TypedValue()
        a.theme.resolveAttribute(com.google.android.material.R.attr.colorPrimary, tv, true)
        println("colorPrimary=" + Integer.toHexString(tv.data))
        shot(a, "01-home")
    }

    @Test
    fun prices() {
        seedPrices()
        val a = Robolectric.buildActivity(com.mersad.gold.ui.PricesActivity::class.java).setup().get()
        pump(9000)
        shot(a, "02-prices")
    }

    @Test
    fun zakat() {
        seedPrices()
        val a = Robolectric.buildActivity(com.mersad.gold.ui.ZakatActivity::class.java).setup().get()
        val decor = a.window.decorView
        val edits = collect(decor, EditText::class.java)
        if (edits.isNotEmpty()) edits[0].setText("85")
        if (edits.size > 1) edits[1].setText("600")
        val spinner = collect(decor, Spinner::class.java).firstOrNull()
        spinner?.setSelection(1)
        val btn = collect(decor, Button::class.java).firstOrNull { it.text.contains("احسب") }
        btn?.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        shot(a, "03-zakat")
    }

    @Test
    fun analytics() {
        seedPrices()
        val a = Robolectric.buildActivity(com.mersad.gold.ui.AnalyticsActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        shot(a, "04-analytics")
    }

    @Test
    fun wallet() {
        seedPrices()
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        ctx.getSharedPreferences("mersad_prices_v1", Context.MODE_PRIVATE).edit()
            .putString("wallet", """[{"id":1,"kind":"gold","karat":21,"grams":"20","cost":"110000"}]""")
            .apply()
        val a = Robolectric.buildActivity(com.mersad.gold.ui.WalletActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        shot(a, "05-wallet")
        findScroll(a.window.decorView)?.let {
            it.scrollTo(0, it.getChildAt(0).height)
            shadowOf(Looper.getMainLooper()).idle()
        }
        shot(a, "05b-wallet-bottom")
    }

    @Test
    fun about() {
        seedPrices()
        val a = Robolectric.buildActivity(com.mersad.gold.ui.AboutActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        shot(a, "07-about")
    }

    @Test
    fun privacy() {
        val a = Robolectric.buildActivity(com.mersad.gold.ui.PrivacyActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        shot(a, "08-privacy")
    }

    @Test
    fun silver() {
        seedPrices()
        val a = Robolectric.buildActivity(com.mersad.gold.ui.SilverActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        shot(a, "09-silver")
    }

    @Test
    fun bars() {
        seedPrices()
        val a = Robolectric.buildActivity(com.mersad.gold.ui.BarsActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        shot(a, "10-bars")
    }

    @Test
    fun more() {
        val a = Robolectric.buildActivity(com.mersad.gold.ui.MoreActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        shot(a, "11-more")
    }

    @Test
    fun invoiceEntry() {
        seedPrices()
        val a = Robolectric.buildActivity(com.mersad.gold.ui.InvoiceEntryActivity::class.java).setup().get()
        val decor = a.window.decorView
        shadowOf(Looper.getMainLooper()).idle()
        shot(a, "14-entry-empty")
        // 0-3 بيانات الفاتورة (محل · رقم · تاريخ · ملاحظات) · 4 الإجمالي المكتوب
        // 5 الاسم · 6 جرام · 7 مليجم · 8 جرام الفصوص · 9 مليجم الفصوص · 10 العدد
        // 11 سعر الجرام · 12 المصنعية · 13 الخصم
        val edits = collect(decor, EditText::class.java)
        edits.getOrNull(0)?.setText("مجوهرات النور")
        edits.getOrNull(1)?.setText("12345")
        edits.getOrNull(2)?.setText("18/12/2026")
        edits.getOrNull(5)?.setText("خاتم")
        edits.getOrNull(6)?.setText("18")
        edits.getOrNull(7)?.setText("500")
        edits.getOrNull(10)?.setText("1")
        edits.getOrNull(11)?.setText("5610")
        edits.getOrNull(13)?.setText("900")
        shadowOf(Looper.getMainLooper()).idle()
        shot(a, "15-entry-filled")
        // نازل على صف الصنف نفسه: اختيار النوع (مشغول/سبيكة/عملة) لازم يبان
        findScroll(a.window.decorView)?.let {
            it.scrollTo(0, it.getChildAt(0).height / 2)
            shadowOf(Looper.getMainLooper()).idle()
        }
        shot(a, "15b-entry-row")
    }

    /** نتيجة التحليل: نفس الشاشة الحقيقية بعد الضغط على «حلّل الفاتورة». */
    @Test
    fun invoiceResult() {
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
        edits.getOrNull(6)?.setText("18")
        edits.getOrNull(7)?.setText("500")
        edits.getOrNull(10)?.setText("1")
        edits.getOrNull(11)?.setText("5610")
        edits.getOrNull(13)?.setText("900")
        shadowOf(Looper.getMainLooper()).idle()
        collect(decor, Button::class.java)
            .firstOrNull { it.text.toString().contains("حلّل") }?.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        findScroll(a.window.decorView)?.let {
            it.scrollTo(0, it.getChildAt(0).height)
            shadowOf(Looper.getMainLooper()).idle()
        }
        shot(a, "27-analyzer-result")
    }

    /** جواز الصفقة: بيتحفظ من نتيجة تحليل حقيقية، وبيتعرض زي ما اتحفظ. */
    private fun passportActivity(): android.app.Activity {
        seedPrices()
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        fun bd(v: String) = java.math.BigDecimal(v)
        val result = com.mersad.gold.analyzer.InvoiceAnalyzer.analyze(
            ctx,
            listOf(
                com.mersad.gold.analyzer.InvoiceAnalyzer.ItemInput(
                    name = "خاتم نصف جنيه", karat = 21, grossGrams = bd("4"),
                    stonesKnown = true, stonesGrams = bd("0"),
                    gramPrice = bd("5610"), workmanshipTotal = bd("1200")
                ),
                com.mersad.gold.analyzer.InvoiceAnalyzer.ItemInput(
                    name = "سبيكة ١٠ جم", kind = com.mersad.gold.analyzer.InvoiceAnalyzer.Kind.BAR,
                    karat = 24, grossGrams = bd("10"), stonesKnown = true, stonesGrams = bd("0"),
                    gramPrice = bd("6411"), workmanshipTotal = bd("820")
                )
            ),
            statedInvoiceTotal = bd("30116")
        )
        val passport = com.mersad.gold.domain.DealPassportBuilder.build(
            com.mersad.gold.analyzer.InvoiceAnalyzer.Mode.BUY,
            result,
            com.mersad.gold.domain.PassportMeta(
                merchantName = "مجوهرات النور",
                invoiceNumber = "12345",
                invoiceDate = "18/12/2026",
                notes = "خاتم هدية",
                appVersion = "3.0.0 (11)"
            ),
            "2026-12-24 19:20"
        )
        val snapshot = org.json.JSONObject()
            .put("schema", "mersad-analysis-snapshot/v2")
            .put("passport", passport.serialize())
            .put("mode", "BUY")
            .toString()
        val id = com.mersad.gold.data.InvoiceAnalysisRepository(com.mersad.gold.data.AppDatabase.get(ctx))
            .save("BUY", result.status.name, result.payable.toPlainString(), snapshot)
        val intent = android.content.Intent(ctx, com.mersad.gold.ui.DealPassportActivity::class.java)
            .putExtra("recordId", id)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        return Robolectric.buildActivity(com.mersad.gold.ui.DealPassportActivity::class.java, intent).setup().get()
    }

    @Test
    fun dealPassport() {
        val a = passportActivity()
        shadowOf(Looper.getMainLooper()).idle()
        shot(a, "16-deal-passport")
        findScroll(a.window.decorView)?.let {
            it.scrollTo(0, it.getChildAt(0).height)
            shadowOf(Looper.getMainLooper()).idle()
        }
        shot(a, "17-deal-passport-end")
    }

    // ===== الوضع الداكن: نفس الشاشات، نفس الكود، موارد ليلية =====

    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h915dp-night-420dpi")
    fun homeDark() {
        seedPrices()
        val a = Robolectric.buildActivity(com.mersad.gold.ui.HomeActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        shot(a, "18-home-dark")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h915dp-night-420dpi")
    fun dealPassportDark() {
        val a = passportActivity()
        shadowOf(Looper.getMainLooper()).idle()
        shot(a, "19-deal-passport-dark")
    }

    /** فحص الأزرار: كل بند لازم يقول «شغال» — ده اللي المستخدم بيتطمن بيه. */
    @Test
    fun buttonsCheck() {
        val a = Robolectric.buildActivity(com.mersad.gold.ui.ButtonsCheckActivity::class.java).setup().get()
        val deadline = System.currentTimeMillis() + 6000
        while (System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            val pending = collect(a.window.decorView, android.widget.TextView::class.java)
                .count { it.text.toString().contains("بنفحص") }
            if (pending == 0) break
            Thread.sleep(100)
        }
        shadowOf(Looper.getMainLooper()).idle()
        shot(a, "24-buttons-check")
    }

    /** «قبل الشراء»: عرض تاجر حقيقي — سعر جرام خام + مصنعية، والفرق عن المطلوب. */
    @Test
    fun beforeBuying() {
        seedPrices()
        val a = Robolectric.buildActivity(com.mersad.gold.ui.BeforeBuyingActivity::class.java).setup().get()
        val decor = a.window.decorView
        val edits = collect(decor, EditText::class.java)
        edits.getOrNull(0)?.setText("4")
        edits.getOrNull(1)?.setText("5610")
        edits.getOrNull(2)?.setText("600")
        edits.getOrNull(6)?.setText("24000")
        edits.getOrNull(7)?.setText("خاتم نصف جنيه")
        edits.getOrNull(8)?.setText("مجوهرات النور")
        shadowOf(Looper.getMainLooper()).idle()
        collect(decor, Button::class.java).firstOrNull { it.text.toString().contains("قيّم") }?.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        shot(a, "25-before-buying")
        findScroll(a.window.decorView)?.let {
            it.scrollTo(0, it.getChildAt(0).height / 2)
            shadowOf(Looper.getMainLooper()).idle()
        }
        shot(a, "26-before-buying-result")
    }

    @Test
    fun settingsLight() {
        val a = Robolectric.buildActivity(com.mersad.gold.ui.SettingsActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        shot(a, "20-settings-light")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h915dp-night-420dpi")
    fun settingsDark() {
        val a = Robolectric.buildActivity(com.mersad.gold.ui.SettingsActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        shot(a, "21-settings-dark")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h915dp-night-420dpi")
    fun pricesDark() {
        seedPrices()
        val a = Robolectric.buildActivity(com.mersad.gold.ui.PricesActivity::class.java).setup().get()
        pump(9000)
        shot(a, "22-prices-dark")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h915dp-night-420dpi")
    fun walletDark() {
        seedPrices()
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        ctx.getSharedPreferences("mersad_prices_v1", Context.MODE_PRIVATE).edit()
            .putString("wallet", """[{"id":1,"kind":"gold","karat":21,"grams":"20","cost":"110000"}]""")
            .apply()
        val a = Robolectric.buildActivity(com.mersad.gold.ui.WalletActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        shot(a, "23-wallet-dark")
    }
}
