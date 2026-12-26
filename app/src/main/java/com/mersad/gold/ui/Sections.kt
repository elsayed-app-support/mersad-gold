package com.mersad.gold.ui

import com.mersad.gold.R

import android.os.Bundle
import android.widget.TextView
import com.mersad.gold.prices.ComputedPricing
import com.mersad.gold.prices.Endpoints
import com.mersad.gold.prices.PricesRepository
import com.mersad.gold.prices.Snapshot

/**
 * شاشات الأقسام: كل قسم شاشته لوحده، ومفيش قسم بيعرض محتوى قسم تاني.
 * الفضة والسبائك والعملات هنا، والذهب في PricesActivity.
 */

/**
 * الفضة: من حقول silver999 / silver925 / silverQuarterKilo / silverHalfKilo.
 * وقتها خاص بيها (silverUpdatedAt) مش وقت الذهب، ولو الملف قال silverStale
 * أو الوقت أقدم من ١٢ ساعة بيظهر الشريط الأحمر. الحقل الناقص «غير متاح» مش صفر.
 */
class SilverActivity : BaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val body = scrollRoot()
        addTitle(body, "الفضة")
        val repo = PricesRepository(this)
        val snap = repo.cached()

        if (snap == null) {
            val c = addCard(body, "لسه مفيش أسعار")
            addParagraph(c, "بنقرا ملف الأسعار دلوقتي…")
            addButton(body, "تحديث") { recreate() }
            Thread {
                repo.load()
                runOnUiThread { recreate() }
            }.start()
            return
        }

        if (snap.silverIsStale) {
            val w = addCard(body, "الفضة مش سعر اللحظة")
            addParagraph(w, "آخر قراءة للفضة: " + snap.silverUpdatedLabel +
                " — مش سعر دلوقتي. الرقم اللي تحت هو آخر رقم منشور.", col(R.color.danger))
        }

        val c = addCard(body, "الجرام")
        fun row(key: String, label: String) {
            val v = snap.silver(key)
            addRow(c, label, if (v != null) show(v) + " ج.م" else "غير متاح")
        }
        row("999", "فضة ٩٩٩")
        row("925", "فضة ٩٢٥")

        val bars = addCard(body, "السبائك")
        fun barRow(key: String, label: String) {
            val v = snap.silver(key)
            addRow(bars, label, if (v != null) show(v) + " ج.م" else "غير متاح")
        }
        barRow("quarter", "ربع كيلو")
        barRow("half", "نصف كيلو")

        val upd = TextView(this)
        upd.text = "آخر تحديث للفضة: " + snap.silverUpdatedLabel
        upd.textSize = 12f
        upd.setTextColor(col(R.color.text_secondary))
        body.addView(upd)

        addButton(body, "تحديث") { recreate() }
        addDivider(body)
        val src = TextView(this)
        src.text = "المصدر: " + (snap.silverSource ?: snap.sourceLabel)
        src.textSize = 11f
        src.setTextColor(col(R.color.text_hint))
        body.addView(src)
    }
}

/** السبائك: أرقام محسوبة من سعر جرام ٢٤، وده مكتوب فوق الجدول. */
class BarsActivity : BaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val body = scrollRoot()
        addTitle(body, "السبائك")
        val snap = PricesRepository(this).cached()
        val c = addCard(body, "سبائك — أرقام محسوبة")
        val warn = TextView(this)
        warn.text = "الأرقام دي محسوبة: سعر جرام ٢٤ × الوزن. مش سعر سوق ومش سعر محل — المصنعية والدمغجة مش جوّاها."
        warn.textSize = 13f
        warn.setTextColor(col(R.color.warn_text))
        c.addView(warn)
        val gram24 = snap?.gold("24")
        ComputedPricing.bars(gram24).forEach { item ->
            addRow(c, item.label, (item.price?.let { show(it) } ?: "—") + " ج.م")
        }
        if (gram24 == null) {
            addParagraph(c, "سعر جرام ٢٤ مش متاح، فالحساب واقف.", col(R.color.warn_text))
        }
        addParagraph(body, "سعر جرام ٢٤ المستخدم: " + (gram24?.let { show(it) } ?: "—"))
        val note = addCard(body, "الدمغة الرسمية للسبائك")
        addRow(note, "سبيكة ١٠٠ جم أو أقل", "١.٥٠ ج/جم")
        addRow(note, "سبيكة أكتر من ١٠٠ جم", "٠.٠٢ ج/جم (٢٠ ج/كجم)")
        addParagraph(note, "الدمغة مبلغ ثابت للجرام ومش نسبة، ومفيش تفريق بالعيار. " +
            "الأرقام فوق سعر معدن بس، من غير دمغة ولا مصنعية.")
        snap?.let {
            addDivider(body)
            val tv = TextView(this)
            tv.text = "المصدر: " + it.sourceLabel + " · آخر تحديث " + it.updatedLabel
            tv.textSize = 11f
            tv.setTextColor(col(R.color.text_hint))
            body.addView(tv)
        }
    }
}

/** العملات: أرقام محسوبة من سعر جرام ٢١، وده مكتوب فوق الجدول. */
class CoinsActivity : BaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val body = scrollRoot()
        addTitle(body, "العملات الذهبية")
        val snap = PricesRepository(this).cached()
        val c = addCard(body, "عملات — أرقام محسوبة")
        val warn = TextView(this)
        warn.text = "الأرقام دي محسوبة: سعر جرام ٢١ × وزن العملة. مش سعر سوق ومش سعر محل — المصنعية مش جوّاها."
        warn.textSize = 13f
        warn.setTextColor(col(R.color.warn_text))
        c.addView(warn)
        val gram21 = snap?.gold("21")
        ComputedPricing.coins(gram21).forEach { item ->
            addRow(c, item.label, (item.price?.let { show(it) } ?: "—") + " ج.م")
        }
        val market = snap?.gold("pound")
        if (market != null) {
            addDivider(c)
            addRow(c, "جنيه ذهب — سعر منشور", show(market) + " ج.م")
            addParagraph(c, "ده الرقم اللي الملف نشره للسوق، مش محسوب.", col(R.color.success))
        }
        if (gram21 == null) {
            addParagraph(c, "سعر جرام ٢١ مش متاح، فالحساب واقف.", col(R.color.warn_text))
        }
        snap?.let {
            addDivider(body)
            val tv = TextView(this)
            tv.text = "المصدر: " + it.sourceLabel + " · آخر تحديث " + it.updatedLabel
            tv.textSize = 11f
            tv.setTextColor(col(R.color.text_hint))
            body.addView(tv)
        }
    }
}

/** المزيد: كل شاشة تانية، من مكان واحد واضح. */
class MoreActivity : BaseActivity() {

    override fun activeTab(): String = "more"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val body = scrollRoot()
        addTitle(body, "المزيد")
        addParagraph(body, "كل قسم مش في الشريط السفلي، من هنا.")

        // السبائك والعملات ومحلل الفواتير لهم أزرار في الرئيسية، فمش بيتكرروا هنا.
        // «تحليل الفواتير» القديم اتشال من القايمة لأنه بيعمل نفس حاجة «محلل الفواتير» —
        // الشاشة نفسها لسه مسجلة، والقرار في إزالة المسار القديم لسه عند المالك.
        val items = listOf(
            "الفضة" to SilverActivity::class.java,
            "السبائك" to BarsActivity::class.java,
            "العملات" to CoinsActivity::class.java,
            "حاسبة الذهب" to CalculatorActivity::class.java,
            "كاميرا الفاتورة" to CaptureActivity::class.java,
            "حاسبة الزكاة" to ZakatActivity::class.java,
            "التحليلات" to AnalyticsActivity::class.java,
            "قبل الشراء" to BeforeBuyingActivity::class.java,
            "أسعار مرجعية تاريخية" to ReferencePricesActivity::class.java,
            "نسخة احتياطية" to BackupActivity::class.java,
            "الإعدادات" to SettingsActivity::class.java,
            "من نحن" to AboutUsActivity::class.java,
            "عن التطبيق" to AboutActivity::class.java,
            "سياسة الخصوصية" to PrivacyActivity::class.java
        )
        val c = addCard(body, "الأقسام")
        // «فحص الأزرار» شاشة تطوير: بندخلها بالانعكاس عشان الكلاس نفسه
        // موجود في source set الـdebug بس، فمش بيتحسب في نسخة المتجر.
        if (com.mersad.gold.BuildConfig.DEBUG) {
            runCatching {
                val cls = Class.forName("com.mersad.gold.ui.ButtonsCheckActivity")
                addButton(c, "فحص الأزرار") {
                    startActivity(android.content.Intent(this, cls))
                }
            }
        }
        items.forEach { (label, target) ->
            val b = addButton(c, label) { startActivity(android.content.Intent(this, target)) }
            // «من نحن» ليها أيقونة زي باقي مداخل التطبيق.
            if (label == "من نحن") {
                b.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_about_us, 0, 0, 0)
                b.compoundDrawablePadding = dp(8)
            }
        }
        // إجراء تدميري: مكانه هنا مش على الرئيسية.
        val danger = addCard(body, getString(R.string.delete_all_title))
        addParagraph(danger, getString(R.string.delete_all_description), col(R.color.danger))
        addButton(danger, getString(R.string.delete_all_title)) { confirmDeleteAll() }

        addParagraph(body, "الأسعار من ملف الأسعار الموحّد بتاع مرصد.", col(R.color.text_hint))
        addParagraph(body, Endpoints.GOLD_JSON, col(R.color.text_hint))
    }
}
