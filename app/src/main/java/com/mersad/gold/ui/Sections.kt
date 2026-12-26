package com.mersad.gold.ui

import com.mersad.gold.R

import android.os.Bundle
import android.widget.LinearLayout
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
 * الفضة: المصدر **بينشر** ٩٩٩ و٩٢٥ (والملف فيه كمان ٩٩٩ سويسري)، وربع ونصف الكيلو
 * لسه مش منشورين كسعر سوق فمكانهم «—». الأرقام بتتعرض زي ما هي — مفيش أي رقم محسوب.
 */
class SilverActivity : BaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val body = scrollRoot()
        addTitle(body, "الفضة")
        val snap = PricesRepository(this).cached()
        val c = addCard(body, "أسعار الفضة")
        // الأرقام المنشورة زي ما هي. الناقص «—» مش صفر ومش محسوب.
        addParagraph(c, "الأسعار المنشورة من المصدر زي ما هي. ربع ونصف الكيلو مش منشورين " +
            "كسعر سوق، فمكانهم «—». مفيش أي رقم محسوب أو تقديري.", col(R.color.text_hint))
        listOf("فضة ٩٩٩" to "999", "فضة ٩٢٥" to "925", "ربع كيلو فضة" to "quarter", "نصف كيلو فضة" to "half")
            .forEach { (label, key) ->
                val v = snap?.silver(key)
                addRow(c, label, if (v != null) show(v) + " ج.م" else "—")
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

/** حارس واحد للطلب التلقائي: recreate() بيعمل نسخة جديدة من الشاشة، فالحارس لازم يكون برّه. */
private object AutoRefreshGuard {
    @Volatile
    var lastAt: Long = 0L

    fun allow(): Boolean {
        val now = System.currentTimeMillis()
        if (now - lastAt < 60_000L) return false
        lastAt = now
        return true
    }
}

/**
 * السبائك: **منتجات بأسعار منشورة**، مش سعر سوق عام. القايمة أوزان منتجات شركة BTC،
 * وسعرها سعر منتج (جرام + مصنعية + كاش باك) زي ما الملف بيقول. أي وزن المصدر مش
 * ناشره بيتعرض «—». مفيش ضرب وزن × سعر جرام هنا.
 */
class BarsActivity : BaseActivity() {

    /** أوزان المنتجات زي ما الملف بينشرها: 1g · 2.5g · 5g · 10g · 20g · 1oz · 50g · 100g. */
    /** عشان ما نعملش طلب شبكة كل مرة الشاشة تترسم. */
    private var refreshed = false

    private fun isStale(snap: com.mersad.gold.prices.Snapshot): Boolean {
        val at = snap.updatedAt?.let {
            runCatching { java.time.OffsetDateTime.parse(it).toInstant().toEpochMilli() }.getOrNull()
        } ?: return true
        return System.currentTimeMillis() - at > 15 * 60 * 1000L
    }

    private val weights = listOf(
        "1g" to "سبيكة ١ جم",
        "2.5g" to "سبيكة ٢٫٥ جم",
        "5g" to "سبيكة ٥ جم",
        "10g" to "سبيكة ١٠ جم",
        "20g" to "سبيكة ٢٠ جم",
        "31.1g" to "سبيكة أونصة (٣١٫١ جم)",
        "50g" to "سبيكة ٥٠ جم",
        "100g" to "سبيكة ١٠٠ جم",
        "250g" to "سبيكة ٢٥٠ جم",
        "500g" to "سبيكة ٥٠٠ جم",
        "1000g" to "سبيكة ١٠٠٠ جم"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val body = scrollRoot()
        addTitle(body, "السبائك")
        val repo = PricesRepository(this)
        val snap = repo.cached()
        // لو الكاش قديم أو مفيهوش سبائك، بنجيب الملف في الخلفية مرة واحدة ونعيد الرسم.
        if ((snap == null || snap.bars.isEmpty() || isStale(snap)) && AutoRefreshGuard.allow()) {
            Thread {
                runCatching { repo.load() }
                runOnUiThread { recreate() }
            }.start()
        }
        val c = addCard(body, "سبائك — أسعار منشورة")
        addParagraph(c, "دي أسعار منتجات منشورة من المصدر، مش محسوبة، ومش سعر سوق عام.",
            col(R.color.text_secondary))

        val published = snap?.bars ?: emptyMap()
        weights.forEach { (key, label) ->
            val bar = published[key]
            val price = bar?.priceFrom
            addRow(c, label, if (price != null) show(price) + " ج.م" else "—")
        }
        // أي وزن بينشره الملف ومش في القايمة فوق — بيتعرض زي ما هو.
        published.filterKeys { k -> weights.none { it.first == k } }.values.forEach { b ->
            addRow(c, b.label, if (b.priceFrom != null) show(b.priceFrom) + " ج.م" else "—")
        }

        val priceNote = snap?.bullionPriceNote
        val note = snap?.bullionNote
        if (priceNote != null) {
            addParagraph(c, priceNote, col(R.color.warn_text))
        } else {
            addParagraph(c, "السعر سعر منتج (جرام + مصنعية + كاش باك عند الشركة)، مش سعر سوق عام.",
                col(R.color.warn_text))
        }
        if (note != null) addParagraph(c, note, col(R.color.text_secondary))
        addParagraph(c, "الوزن اللي المصدر مش ناشره بيتعرض «—».", col(R.color.text_secondary))

        val stamp = addCard(body, "الدمغة الرسمية للسبائك")
        addRow(stamp, "سبيكة ١٠٠ جم أو أقل", "١.٥٠ ج/جم")
        addRow(stamp, "سبيكة أكتر من ١٠٠ جم", "٠.٠٢ ج/جم (٢٠ ج/كجم)")
        addParagraph(stamp, "الدمغة مبلغ ثابت للجرام ومش نسبة، ومفيش تفريق بالعيار.")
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

    private fun isStale(snap: com.mersad.gold.prices.Snapshot): Boolean {
        val at = snap.updatedAt?.let {
            runCatching { java.time.OffsetDateTime.parse(it).toInstant().toEpochMilli() }.getOrNull()
        } ?: return true
        return System.currentTimeMillis() - at > 15 * 60 * 1000L
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val body = scrollRoot()
        addTitle(body, "العملات الذهبية")
        val repo = PricesRepository(this)
        val snap = repo.cached()
        if ((snap == null || snap.gold["half"] == null || isStale(snap)) && AutoRefreshGuard.allow()) {
            Thread {
                runCatching { repo.load() }
                runOnUiThread { recreate() }
            }.start()
        }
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

    /** البلاطات الثمانية بترتيبها: أيقونة + اسم القسم. */
    private val tiles = listOf(
        Triple("الفضة", R.drawable.ic_silver, SilverActivity::class.java),
        Triple("السبائك", R.drawable.ic_bars, BarsActivity::class.java),
        Triple("العملات", R.drawable.ic_coins, CoinsActivity::class.java),
        Triple("حاسبة الذهب", R.drawable.ic_calculator, CalculatorActivity::class.java),
        Triple("كاميرا الفاتورة", R.drawable.ic_scan_frame, CaptureActivity::class.java),
        Triple("حاسبة الزكاة", R.drawable.ic_zakat, ZakatActivity::class.java),
        Triple("التحليلات", R.drawable.ic_analytics, AnalyticsActivity::class.java),
        Triple("قبل الشراء", R.drawable.ic_before_buy, BeforeBuyingActivity::class.java)
    )

    /** الباقي زي ما هو، تحت الشبكة، عشان مفيش شاشة تبقى مش متاحة. */
    private val rest = listOf(
        "أسعار مرجعية تاريخية" to ReferencePricesActivity::class.java,
        "نسخة احتياطية" to BackupActivity::class.java,
        "الإعدادات" to SettingsActivity::class.java,
        "من نحن" to AboutUsActivity::class.java,
        "عن التطبيق" to AboutActivity::class.java,
        "سياسة الخصوصية" to PrivacyActivity::class.java
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val body = scrollRoot()
        addTitle(body, "المزيد")
        addParagraph(body, "كل قسم مش في الشريط السفلي، من هنا.")

        // شبكة عمودين: كل بلاطة أيقونة + اسم، بارتفاع موحّد ومساحة لمس مريحة.
        val grid = android.widget.GridLayout(this)
        grid.columnCount = 2
        grid.rowCount = (tiles.size + 1) / 2
        grid.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        tiles.forEachIndexed { i, (label, icon, target) ->
            val tile = LinearLayout(this)
            tile.orientation = LinearLayout.VERTICAL
            tile.gravity = android.view.Gravity.CENTER
            tile.isClickable = true
            tile.isFocusable = true
            tile.setBackgroundResource(R.drawable.bg_tile)
            tile.contentDescription = label
            tile.minimumHeight = dp(108)
            tile.setPadding(dp(8), dp(14), dp(8), dp(14))

            val img = android.widget.ImageView(this)
            img.setImageResource(icon)
            img.contentDescription = label
            tile.addView(img, LinearLayout.LayoutParams(dp(28), dp(28)))

            val tv = TextView(this)
            tv.text = label
            tv.textSize = 13.5f
            tv.gravity = android.view.Gravity.CENTER
            tv.setTextColor(col(R.color.text_primary))
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            lp.topMargin = dp(8)
            tile.addView(tv, lp)
            tile.setOnClickListener { startActivity(android.content.Intent(this, target)) }

            val params = android.widget.GridLayout.LayoutParams(
                android.widget.GridLayout.spec(i / 2), android.widget.GridLayout.spec(i % 2, 1f)
            )
            params.width = 0
            params.height = android.widget.GridLayout.LayoutParams.WRAP_CONTENT
            val m = dp(5)
            params.setMargins(m, m, m, m)
            params.columnSpec = android.widget.GridLayout.spec(i % 2, 1f)
            grid.addView(tile, params)
        }
        body.addView(grid)

        val c = addCard(body, "كمان")
        if (com.mersad.gold.BuildConfig.DEBUG) {
            runCatching {
                val cls = Class.forName("com.mersad.gold.ui.ButtonsCheckActivity")
                addButton(c, "فحص الأزرار") {
                    startActivity(android.content.Intent(this, cls))
                }
            }
        }
        rest.forEach { (label, target) ->
            val b = addButton(c, label) { startActivity(android.content.Intent(this, target)) }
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
