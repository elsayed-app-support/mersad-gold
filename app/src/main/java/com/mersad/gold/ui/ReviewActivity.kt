package com.mersad.gold.ui

import android.content.Intent
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import com.mersad.gold.R
import com.mersad.gold.domain.ReviewFields
import com.mersad.gold.ocr.InvoiceTextParser
import com.mersad.gold.prices.PriceStore
import com.mersad.gold.prices.PricesRepository
import com.mersad.gold.prices.Snapshot
import java.math.BigDecimal
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * شاشة المراجعة (المرحلة ٣) — `capture-spec.md` §٤ و§٥ و§٧.
 *
 * ست صفوف من الفاتورة (الصنف · العيار · الوزن · المصنعية · الدمغة · الضريبة)،
 * وصفين من التطبيق مقفولين (سعر الجرام · الإجمالي المطلوب للمقارنة).
 *
 * القواعد: القراءة أولية دايمًا (البانر مش بيتقفل) · اللي مش مقروء «—» مش صفر ·
 * لوحة أرقام جوه الشاشة مش كيبورد نظام · «كمّل التحليل» معطّل بسبب مكتوب.
 */
class ReviewActivity : BaseActivity() {

    companion object {
        /** العيارات المدعومة — 24 · 21 · 18 بس (STATE.md §٦-١). */
        val KARATS = listOf(24, 21, 18)
    }

    private class Row(val key: String, val label: String, val sub: String)

    private val rows = listOf(
        Row("item", "الصنف", "اختياري"),
        Row("karat", "العيار", ""),
        Row("weight", "الوزن", "بالجرام"),
        Row("workmanship", "المصنعية", "الإجمالي بالجنيه"),
        Row("workmanshipPerGram", "المصنعية للجرام", "ج/جم (اختياري)"),
        Row("stamp", "الدمغة", ""),
        Row("tax", "الضريبة", "")
    )

    private val values = LinkedHashMap<String, String?>()
    private val rowViews = LinkedHashMap<String, View>()
    private val money: DecimalFormat by lazy {
        DecimalFormat("#,##0.00", DecimalFormatSymbols(Locale.US))
    }

    private lateinit var body: LinearLayout
    private lateinit var sectionHeaderLeft: TextView
    private lateinit var card: LinearLayout
    private lateinit var appCard: LinearLayout
    private lateinit var primary: Button
    private lateinit var reason: TextView
    private lateinit var footer: LinearLayout
    private lateinit var keypad: LinearLayout
    private lateinit var keypadValue: TextView
    private lateinit var keypadTitle: TextView
    private lateinit var keypadUnit: TextView

    private var imageUri: Uri? = null
    private var edits = false
    private var activeKey: String? = null
    private var typed = StringBuilder()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        rows.forEach { values[it.key] = null }

        imageUri = intent.getStringExtra(CaptureActivity.EXTRA_IMAGE_URI)?.let {
            runCatching { Uri.parse(it) }.getOrNull()
        }
        val rawText = intent.getStringExtra(CaptureActivity.EXTRA_RAW_TEXT)
        if (rawText != null) fillFrom(rawText)

        setContentView(buildRoot())
        renderAll()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    keypad.visibility == View.VISIBLE -> closeKeypad()
                    edits -> confirmLeave()
                    else -> finish()
                }
            }
        })

        if (intent.getBooleanExtra(CaptureActivity.EXTRA_READ_FAILED, false)) {
            toastMsg("مقدرناش نقرا الفاتورة. اكتب الأرقام أو جرّب صورة تانية.")
        }
    }

    // ---------------- القراءة ----------------

    private fun fillFrom(rawText: String) {
        val parsed = runCatching { InvoiceTextParser.parse(rawText) }.getOrNull() ?: return
        values["item"] = parsed.value("workType") ?: parsed.value("merchant")
        values["karat"] = parsed.value("karat")
        values["weight"] = parsed.value("grossWeight") ?: parsed.value("netWeight")
        values["workmanship"] = parsed.value("workmanshipTotal")
        values["workmanshipPerGram"] = parsed.value("workmanshipPerGram")
        values["stamp"] = parsed.value("stamp")
        values["tax"] = parsed.value("tax")
    }

    // ---------------- الواجهة ----------------

    private fun buildRoot(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(col(R.color.bg_base))
        }
        root.addView(buildHeader())

        val scroll = ScrollView(this)
        body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), 0, dp(18), dp(16))
        }
        scroll.addView(body)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        body.addView(buildBanner())
        body.addView(buildSectionHeader(
            "من الفاتورة",
            if (imageUri != null) "افتح الصورة ←" else null,
            null
        ) { if (imageUri != null) openImage() })
        card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_card)
            setPadding(dp(14), dp(2), dp(14), dp(2))
        }
        body.addView(card, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(7) })

        body.addView(buildSectionHeader("من التطبيق", null, "ثابت · مش بيتعدّل") { })
        appCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_card)
            setPadding(dp(14), dp(2), dp(14), dp(2))
        }
        body.addView(appCard, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(7) })

        body.addView(TextView(this).apply {
            text = "صوّر تاني"
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size(R.dimen.text_body_sm))
            setTextColor(col(R.color.gold_text))
            gravity = Gravity.CENTER
            setPadding(0, dp(22), 0, dp(10))
            isClickable = true
            setOnClickListener { retake() }
        })
        body.addView(TextView(this).apply {
            text = "الصورة والتحليل بيتحفظوا على جهازك، مفيش حاجة بتترفع"
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size(R.dimen.text_nano))
            setTextColor(Color.parseColor("#FF6F695E"))
            gravity = Gravity.CENTER
        })

        keypad = buildKeypad()
        keypad.visibility = View.GONE
        root.addView(keypad, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        root.addView(buildFooter())
        return root
    }

    private fun buildHeader(): View {
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(6), dp(18), dp(6))
            minimumHeight = resources.getDimensionPixelSize(R.dimen.header_height)
        }
        val info = ImageButton(this).apply {
            setImageResource(R.drawable.info)
            background = drawable(R.drawable.bg_icon_button)
            setColorFilter(col(R.color.text_secondary))
            contentDescription = "معلومات"
            setPadding(dp(9), dp(9), dp(9), dp(9))
            setOnClickListener { showInfo() }
        }
        header.addView(info, LinearLayout.LayoutParams(dp(34), dp(34)))

        val titles = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        titles.addView(TextView(this).apply {
            text = "راجع القراءة"
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size(R.dimen.text_h2))
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(col(R.color.text_primary))
            gravity = Gravity.CENTER
        })
        titles.addView(TextView(this).apply {
            text = "قراءة أولية · عدّل اللي ناقص"
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size(R.dimen.text_caption))
            setTextColor(col(R.color.text_tertiary))
            gravity = Gravity.CENTER
        })
        header.addView(titles, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val back = ImageButton(this).apply {
            setImageResource(R.drawable.chevron_left)
            background = drawable(R.drawable.bg_icon_button)
            setColorFilter(col(R.color.text_primary))
            contentDescription = "رجوع"
            setPadding(dp(9), dp(9), dp(9), dp(9))
            setOnClickListener { if (edits) confirmLeave() else finish() }
        }
        header.addView(back, LinearLayout.LayoutParams(dp(34), dp(34)))
        return header
    }

    private fun buildBanner(): View {
        val banner = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundResource(R.drawable.bg_banner_warn)
            setPadding(dp(13), dp(11), dp(13), dp(11))
        }
        banner.addView(ImageView(this).apply {
            setImageResource(R.drawable.triangle_exclamation_point)
            setColorFilter(col(R.color.state_warn))
        }, LinearLayout.LayoutParams(dp(15), dp(15)).apply { marginEnd = dp(8) })
        val text = android.text.SpannableString("قراءة أولية من الصورة. راجع الأرقام قبل ما تكمّل.")
        text.setSpan(android.text.style.StyleSpan(Typeface.BOLD), 0, 24,
            android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        banner.addView(TextView(this).apply {
            this.text = text
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size(R.dimen.text_label))
            setTextColor(Color.parseColor("#FFE9D2A6"))
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        return banner.also {
            it.layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(14) }
        }
    }

    private fun buildSectionHeader(
        title: String,
        link: String?,
        staticNote: String?,
        onLink: () -> Unit
    ): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), dp(16), dp(2), 0)
        }
        row.addView(TextView(this).apply {
            text = title
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size(R.dimen.text_button_small))
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(col(R.color.text_on_card))
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val left = TextView(this).apply {
            text = staticNote ?: link.orEmpty()
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size(R.dimen.text_caption))
            setTextColor(col(R.color.text_tertiary))
            gravity = Gravity.END
            if (link != null) {
                setTextColor(col(R.color.gold_text))
                isClickable = true
                setOnClickListener { onLink() }
            }
        }
        if (title == "من الفاتورة") sectionHeaderLeft = left
        row.addView(left)
        return row
    }

    private fun renderAll() {
        renderRows()
        renderAppSection()
        renderFooterState()
        renderCounter()
    }

    private fun renderCounter() {
        if (!::sectionHeaderLeft.isInitialized) return
        if (imageUri == null) {
            sectionHeaderLeft.text = ""
            return
        }
        val missing = rows.count { values[it.key].isNullOrBlank() }
        sectionHeaderLeft.text = when {
            missing == 0 -> "افتح الصورة ←"
            else -> "افتح الصورة ← · $missing من ${rows.size} ناقصة"
        }
    }

    private fun renderRows() {
        card.removeAllViews()
        rowViews.clear()
        rows.forEachIndexed { index, row ->
            if (index > 0) card.addView(View(this).apply {
                setBackgroundColor(col(R.color.outline_variant))
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))
            card.addView(rowView(row))
        }
    }

    private fun rowView(row: Row): View {
        val holder = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, resources.getDimensionPixelSize(R.dimen.review_row_padding_v), 0,
                resources.getDimensionPixelSize(R.dimen.review_row_padding_v))
            isClickable = true
            setOnClickListener { openEditor(row.key) }
        }
        if (activeKey == row.key) holder.setBackgroundColor(col(R.color.row_focus))

        val labelBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        labelBox.addView(TextView(this).apply {
            text = row.label
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size(R.dimen.text_body))
            setTextColor(col(R.color.text_secondary))
        })
        if (row.sub.isNotEmpty()) {
            labelBox.addView(TextView(this).apply {
                text = row.sub
                setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size(R.dimen.text_nano))
                setTextColor(col(R.color.text_tertiary))
            })
        }
        holder.addView(labelBox, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val value = TextView(this).apply {
            text = displayValue(row.key)
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size(R.dimen.text_button))
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            gravity = Gravity.END
            setTextColor(
                when {
                    values[row.key].isNullOrBlank() -> col(R.color.state_warn)
                    activeKey == row.key -> col(R.color.gold_100)
                    else -> col(R.color.text_on_card)
                }
            )
        }
        holder.addView(value)
        rowViews[row.key] = holder
        return holder
    }

    private fun displayValue(key: String): String {
        val raw = values[key]?.takeIf { it.isNotBlank() } ?: return "—"
        return when (key) {
            "karat" -> "عيار $raw"
            "weight" -> "${trimZeros(raw)} جم"
            "item" -> raw
            else -> moneyOrRaw(raw)
        }
    }

    /** مخرج قسم التطبيق كنصوص — الاختبار بيثبت بيه إن المرجع والحكم اتحقنوا صح. */
    @androidx.annotation.VisibleForTesting
    fun appSectionTexts(): List<String> {
        val out = ArrayList<String>()
        fun walk(v: View) {
            if (v is TextView) out.add(v.text?.toString() ?: "")
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(appCard)
        return out
    }

    private fun renderAppSection() {
        appCard.removeAllViews()
        val karat = values["karat"]?.toIntOrNull()
        val price = gramPrice(karat)

        appCard.addView(appRow(
            label = "سعر الجرام",
            sub = if (karat != null && price != null) "عيار $karat · آخر تحديث ${updatedLabel()}" else "مش متاح دلوقتي",
            value = price?.let { money.format(it) } ?: "—",
            big = false,
            locked = true
        ))
        appCard.addView(View(this).apply {
            setBackgroundColor(col(R.color.outline_variant))
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))

        // حكم المصنعية الموحّد: نطاق سوق حسب نوع القطعة (والدمغة داخلة).
        val grams = decimal(values["weight"])
        val wmPerGram = decimal(values["workmanshipPerGram"])
            ?: perGramOf(decimal(values["workmanship"]), grams)
        addWorkmanshipRange(appCard, price, wmPerGram, perGramOf(decimal(values["stamp"]), grams), grams)

        val total = computedTotal(price)
        appCard.addView(appRow(
            label = "الإجمالي المطلوب للمقارنة",
            sub = "سعر الجرام × الوزن + المصنعية + الدمغة + الضريبة",
            value = total?.let { money.format(it) } ?: "—",
            big = true,
            locked = true
        ))
    }

    private fun appRow(label: String, sub: String, value: String, big: Boolean, locked: Boolean): View {
        val holder = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, resources.getDimensionPixelSize(R.dimen.review_row_padding_v), 0,
                resources.getDimensionPixelSize(R.dimen.review_row_padding_v))
        }
        val left = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        left.addView(TextView(this).apply {
            text = label
            textSize = if (big) 13f else 12.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(col(R.color.text_on_card))
        })
        left.addView(TextView(this).apply {
            text = sub
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size(R.dimen.text_nano))
            setTextColor(col(R.color.text_tertiary))
        })
        holder.addView(left, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val valueBox = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        if (locked) {
            valueBox.addView(ImageView(this).apply {
                setImageResource(R.drawable.lock)
                setColorFilter(col(R.color.text_tertiary))
            }, LinearLayout.LayoutParams(dp(13), dp(13)).apply { marginEnd = dp(6) })
        }
        valueBox.addView(TextView(this).apply {
            text = value
            textSize = if (big) 16f else 14.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(if (big) col(R.color.gold_100) else col(R.color.text_secondary))
        })
        holder.addView(valueBox)
        return holder
    }

    private fun buildFooter(): View {
        footer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(16))
        }
        reason = TextView(this).apply {
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size(R.dimen.text_caption))
            setTextColor(col(R.color.text_tertiary))
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(8))
            visibility = View.GONE
        }
        footer.addView(reason)
        primary = Button(this).apply {
            text = "كمّل التحليل"
            isAllCaps = false
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size(R.dimen.text_button))
            setTypeface(null, Typeface.BOLD)
            setOnClickListener { handOff() }
        }
        footer.addView(primary, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(48)
        ))
        return footer
    }

    private fun renderFooterState() {
        val karat = values["karat"]?.toIntOrNull()
        val weight = decimal(values["weight"])
        val price = gramPrice(karat)
        val why = when {
            karat == null -> "اختار العيار الأول"
            weight == null || weight.signum() <= 0 -> "كمّل الوزن والعيار"
            price == null -> "مستنيين سعر العيار ده"
            else -> null
        }
        primary.isEnabled = why == null
        primary.setTextColor(col(if (why == null) R.color.on_gold else R.color.state_disabled_text))
        primary.setBackgroundResource(if (why == null) R.drawable.bg_button_gold else R.drawable.bg_card)
        primary.alpha = if (why == null) 1f else 0.7f
        reason.text = why.orEmpty()
        reason.visibility = if (why == null) View.GONE else View.VISIBLE
    }

    // ---------------- الحساب ----------------

    private fun decimal(raw: String?): BigDecimal? =
        raw?.takeIf { it.isNotBlank() }?.let {
            runCatching { com.mersad.gold.ocr.ArabicNumbers.value(it) }.getOrNull()
        }

    private fun gramPrice(karat: Int?): BigDecimal? {
        if (karat == null) return null
        val snap: Snapshot = runCatching { PricesRepository(this).cached() }.getOrNull() ?: return null
        return snap.gold(karat.toString())
    }

    private fun updatedLabel(): String =
        runCatching { PricesRepository(this).cached()?.updatedLabel }.getOrNull() ?: "—"

    private fun computedTotal(price: BigDecimal?): BigDecimal? {
        val weight = decimal(values["weight"]) ?: return null
        if (price == null || weight.signum() <= 0) return null
        var total = price.multiply(weight)
        // المصنعية ممكن تكون متسجلة «للجرام» بس — لازم تدخل الإجمالي، وإلا الفاتورة تطلع ناقصة.
        decimal(values["workmanshipPerGram"])?.let { per ->
            total = total.add(per.multiply(weight).setScale(2, java.math.RoundingMode.HALF_UP))
        }
        listOf("workmanship", "stamp", "tax").forEach { key ->
            decimal(values[key])?.let { total = total.add(it) }
        }
        return total
    }

    // ---------------- التعديل ----------------

    fun applyValue(key: String, entered: String) {
        val clean = entered.trim()
        values[key] = clean.takeIf { it.isNotEmpty() }
        edits = true
        renderAll()
    }

    private fun openEditor(key: String) {
        val row = rows.firstOrNull { it.key == key } ?: return
        if (key == "karat") {
            showKaratSheet()
            return
        }
        activeKey = key
        typed = StringBuilder(values[key].orEmpty())
        keypadTitle.text = "بتعدّل ${row.label}"
        keypadUnit.text = if (row.sub.isEmpty()) "" else " · ${row.sub}"
        updateKeypadValue()
        keypad.visibility = View.VISIBLE
        footer.visibility = View.INVISIBLE
        renderRows()
    }

    private fun closeKeypad() {
        keypad.visibility = View.GONE
        footer.visibility = View.VISIBLE
        activeKey = null
        renderRows()
    }

    private fun commitKeypad() {
        val key = activeKey ?: return
        val text = typed.toString()
        val ok = if (text.isEmpty()) {
            values[key] = null
            true
        } else {
            validate(key, text)
        }
        if (ok) {
            values[key] = text.takeIf { it.isNotEmpty() }
            edits = true
            closeKeypad()
            renderAll()
        } else {
            toastMsg("القيمة مش مقبولة — رجّعناها زي ما كانت")
            closeKeypad()
        }
    }

    /** §٧-ب: الوزن ≥ 0.1 · الباقي 0 مسموح · منزلتين عشريتين. */
    private fun validate(key: String, text: String): Boolean {
        val decimals = text.substringAfter('.', "").length
        if (decimals > 2) return false
        if (!Regex("^[0-9]+(\\.[0-9]{1,2})?$").matches(text)) return false
        val value = text.toBigDecimalOrNull() ?: return false
        return when (key) {
            "weight" -> value >= BigDecimal("0.1")
            else -> value.signum() >= 0
        }
    }

    private fun updateKeypadValue() {
        keypadValue.text = typed.toString().ifEmpty { "—" }
    }

    private fun buildKeypad(): LinearLayout {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(col(R.color.bg_base))
            setPadding(dp(18), dp(10), dp(18), dp(18))
        }
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(8))
        }
        val titleBox = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        titleBox.addView(TextView(this).apply {
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size(R.dimen.text_label))
            setTextColor(col(R.color.text_tertiary))
            text = "بتعدّل "
        })
        keypadTitle = TextView(this).apply {
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size(R.dimen.text_h2))
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(col(R.color.gold_100))
        }
        titleBox.addView(keypadTitle)
        keypadUnit = TextView(this).apply {
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size(R.dimen.text_label))
            setTextColor(col(R.color.text_tertiary))
        }
        titleBox.addView(keypadUnit)
        head.addView(titleBox, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        head.addView(TextView(this).apply {
            text = "إلغاء"
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size(R.dimen.text_button_small))
            setTextColor(col(R.color.text_tertiary))
            setPadding(dp(10), dp(6), dp(10), dp(6))
            isClickable = true
            setOnClickListener { closeKeypad() }
        })
        head.addView(TextView(this).apply {
            text = "تم"
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size(R.dimen.text_button_small))
            setTextColor(col(R.color.gold_text))
            setPadding(dp(10), dp(6), dp(10), dp(6))
            isClickable = true
            setOnClickListener { commitKeypad() }
        })
        panel.addView(head)

        keypadValue = TextView(this).apply {
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size(R.dimen.text_h1))
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(col(R.color.gold_100))
            gravity = Gravity.START
            setPadding(0, dp(2), 0, dp(10))
        }
        panel.addView(keypadValue)

        val grid = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        listOf(
            listOf("1", "2", "3"),
            listOf("4", "5", "6"),
            listOf("7", "8", "9"),
            listOf(".", "0", "⌫")
        ).forEach { line ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutDirection = View.LAYOUT_DIRECTION_LTR
            }
            line.forEach { key ->
                row.addView(keyView(key), LinearLayout.LayoutParams(0, dp(52), 1f).apply {
                    val gap = resources.getDimensionPixelSize(R.dimen.keypad_gap) / 2
                    setMargins(gap, gap, gap, gap)
                })
            }
            grid.addView(row)
        }
        panel.addView(grid)
        return panel
    }

    private fun keyView(key: String): View = TextView(this).apply {
        text = key
        textSize = if (key == "." || key == "⌫") 17f else 20f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        gravity = Gravity.CENTER
        setBackgroundResource(R.drawable.bg_keypad_key)
        setTextColor(if (key == "." || key == "⌫") col(R.color.gold_text) else col(R.color.text_primary))
        isClickable = true
        setOnClickListener {
            when (key) {
                "⌫" -> if (typed.isNotEmpty()) typed.deleteCharAt(typed.length - 1)
                "." -> if (!typed.contains(".")) typed.append('.')
                else -> if (typed.length < 9) typed.append(key)
            }
            updateKeypadValue()
        }
    }

    private fun showKaratSheet() {
        val options = KARATS.map { "عيار $it" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("العيار")
            .setItems(options) { _, which ->
                values["karat"] = KARATS[which].toString()
                edits = true
                renderAll()
            }
            .show()
    }

    private fun showInfo() {
        AlertDialog.Builder(this)
            .setTitle("إيه اللي بيتقرا وإيه اللي بيتحسب")
            .setMessage(
                "القراءة من الصورة على الجهاز بس، ومفيش حاجة بتترفع.\n\n" +
                    "الأرقام دي قراءة أولية: إنت اللي بتعتمدها.\n" +
                    "سعر الجرام من بيانات التطبيق لنفس العيار، والإجمالي المطلوب للمقارنة " +
                    "= سعر الجرام × الوزن + المصنعية + الدمغة + الضريبة.\n\n" +
                    "التحليل استرشادي ومش إثبات غلط على التاجر."
            )
            .setPositiveButton("تمام", null)
            .show()
    }

    private fun openImage() {
        val uri = imageUri ?: return
        val image = ImageView(this).apply {
            setImageURI(uri)
            scaleType = ImageView.ScaleType.MATRIX
        }
        val matrix = Matrix()
        image.imageMatrix = matrix
        var scale = 1f
        val detector = ScaleGestureDetector(this, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(d: ScaleGestureDetector): Boolean {
                scale = (scale * d.scaleFactor).coerceIn(1f, 5f)
                matrix.setScale(scale, scale)
                image.imageMatrix = matrix
                return true
            }
        })
        image.setOnTouchListener { v, event ->
            detector.onTouchEvent(event)
            v.performClick()
            true
        }
        AlertDialog.Builder(this)
            .setTitle("الصورة اللي قريت منها")
            .setView(image)
            .setPositiveButton("قفل", null)
            .show()
    }

    private fun retake() {
        if (edits) {
            AlertDialog.Builder(this)
                .setMessage("القراءة الجديدة هتمسح اللي عدّلته. تكمّل؟")
                .setNegativeButton("لأ", null)
                .setPositiveButton("أيوه") { _, _ -> finish() }
                .show()
        } else {
            finish()
        }
    }

    private fun confirmLeave() {
        AlertDialog.Builder(this)
            .setMessage("تسيب التحليل؟")
            .setNegativeButton("لأ", null)
            .setPositiveButton("سيب") { _, _ -> finish() }
            .show()
    }

    // ---------------- التسليم ----------------

    private fun handOff() {
        // لو المستخدم كتب المصنعية «للجرام» بس، بنحوّلها لإجمالي وقت التسليم —
        // من غير ما نلمس قيم الشاشة (عشان الإجمالي مايحسبهاش مرتين).
        val weight = decimal(values["weight"])
        val wmTotalFromPerGram = decimal(values["workmanshipPerGram"])?.let { per ->
            weight?.takeIf { it.signum() > 0 }?.let {
                per.multiply(it).setScale(2, java.math.RoundingMode.HALF_UP).toPlainString()
            }
        }
        val overrides = mapOf("workmanshipTotal" to (values["workmanship"] ?: wmTotalFromPerGram))
        val states = listOf(
            "workType" to "item",
            "karat" to "karat",
            "grossWeight" to "weight",
            "workmanshipTotal" to "workmanship",
            "workmanshipPerGram" to "workmanshipPerGram",
            "stamp" to "stamp",
            "tax" to "tax"
        ).mapNotNull { (parserKey, uiKey) ->
            val spec = ReviewFields.spec(parserKey) ?: return@mapNotNull null
            ReviewFields.FieldState(spec, overrides[parserKey] ?: values[uiKey], 1.0, "")
        }
        PriceStore(this).putString("invoice_draft", ReviewFields.draftJson(states))
        startActivity(Intent(this, InvoiceEntryActivity::class.java))
    }

    // ---------------- أدوات ----------------

    private fun trimZeros(raw: String): String =
        if (raw.contains('.')) raw.trimEnd('0').trimEnd('.') else raw

    private fun moneyOrRaw(raw: String): String {
        val d = decimal(raw) ?: return raw
        return money.format(d)
    }

    private fun drawable(id: Int) =
        androidx.core.content.ContextCompat.getDrawable(this, id)

    private fun size(dimen: Int): Float = resources.getDimension(dimen)
}
