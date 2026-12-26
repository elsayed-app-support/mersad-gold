package com.mersad.gold.ui

import com.mersad.gold.R

import android.os.Bundle
import android.widget.TextView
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
/**
 * الفضة: المصدر بقى **مش بينشر** أي حقل فضة، فالشاشة بتقول كده وبتعرض «—».
 * مفيش أي رقم محسوب بديل.
 */
class SilverActivity : BaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val body = scrollRoot()
        addTitle(body, "الفضة")
        val c = addCard(body, "أسعار الفضة")
        addParagraph(c, "ملف الأسعار المنشور مابقاش فيه أسعار فضة، فمفيش رقم بيتعرض هنا. " +
            "أي رقم تقديري أو محسوب مش هيتحط مكانه.", col(R.color.warn_text))
        listOf("فضة ٩٩٩" to "999", "فضة ٩٢٥" to "925", "ربع كيلو فضة" to "quarter", "نصف كيلو فضة" to "half")
            .forEach { (label, key) ->
                val v = PricesRepository(this).cached()?.silver(key)
                addRow(c, label, if (v != null) show(v) + " ج.م" else "—")
            }
        val snap = PricesRepository(this).cached()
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

/**
 * السبائك: **أسعار منشورة بس**. المصدر بينشر سعر «من» لسبيكة ١٠ جم، فأي وزن تاني
 * بيتعرض «—» — مفيش وزن × سعر جرام هنا خالص.
 */
class BarsActivity : BaseActivity() {

    private val weights = listOf("1", "2.5", "5", "10", "20", "31.1", "50", "100", "250", "500", "1000")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val body = scrollRoot()
        addTitle(body, "السبائك")
        val snap = PricesRepository(this).cached()
        val c = addCard(body, "السبائك — أسعار منشورة")
        addParagraph(c, "الأرقام دي أسعار سوق منشورة من المصدر، مش محسوبة. " +
            "الوزن اللي المصدر مش ناشره بيتعرض «—».", col(R.color.text_secondary))

        val published = snap?.bars ?: emptyMap()
        weights.forEach { w ->
            val bar = published[w + "g"] ?: published[w]
            val price = bar?.priceFrom
            val label = "سبيكة " + w + " جم"
            val value = if (price != null) "من " + show(price) + " ج.م" else "—"
            addRow(c, label, value)
        }
        published.values.filter { b -> b.key !in weights.map { it + "g" } }.forEach { b ->
            addRow(c, b.label, b.priceFrom?.let { "من " + show(it) + " ج.م" } ?: "—")
        }
        addParagraph(c, "«من» معناها سعر يبدأ من عند المصدر، بيزيد بمصنعية الشركة.", col(R.color.text_secondary))

        val note = addCard(body, "الدمغة الرسمية للسبائك")
        addRow(note, "سبيكة ١٠٠ جم أو أقل", "١.٥٠ ج/جم")
        addRow(note, "سبيكة أكتر من ١٠٠ جم", "٠.٠٢ ج/جم (٢٠ ج/كجم)")
        addParagraph(note, "الدمغة مبلغ ثابت للجرام ومش نسبة، ومفيش تفريق بالعيار.")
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

/** العملات: أسعار منشورة (جنيه · نصف · ربع). مفيش ضرب وزن × سعر جرام. */
class CoinsActivity : BaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val body = scrollRoot()
        addTitle(body, "العملات الذهبية")
        val snap = PricesRepository(this).cached()
        val c = addCard(body, "العملات — أسعار منشورة")
        addParagraph(c, "الأسعار دي منشورة من المصدر، مش محسوبة. اللي المصدر مش ناشره بيتعرض «—».",
            col(R.color.text_secondary))
        listOf("pound" to "جنيه ذهب", "half" to "نصف جنيه", "quarter" to "ربع جنيه").forEach { (k, label) ->
            val sell = snap?.gold?.get(k)?.sell
            addRow(c, label, if (sell != null) show(sell) + " ج.م" else "—")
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
