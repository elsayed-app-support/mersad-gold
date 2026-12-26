package com.mersad.gold.ui

import com.mersad.gold.R

import androidx.appcompat.app.AlertDialog
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import com.mersad.gold.ocr.InvoiceLineParser
import com.mersad.gold.ocr.OcrEngine
import com.mersad.gold.ocr.TesseractOcrEngine
import java.io.File
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.mersad.gold.analyzer.InvoiceAnalyzer
import com.mersad.gold.analyzer.InvoiceAnalyzer.ItemInput
import com.mersad.gold.analyzer.InvoiceAnalyzer.Kind
import com.mersad.gold.analyzer.InvoiceAnalyzer.RangeVerdict
import com.mersad.gold.analyzer.InvoiceAnalyzer.Mode
import com.mersad.gold.analyzer.InvoiceAnalyzer.CashbackPackaging
import com.mersad.gold.data.AppDatabase
import com.mersad.gold.data.InvoiceAnalysisRepository
import com.mersad.gold.domain.DealPassportBuilder
import com.mersad.gold.domain.PassportMeta
import com.mersad.gold.analyzer.InvoiceAnalyzer.Severity
import com.mersad.gold.prices.PriceStore
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * إدخال الفاتورة يدويًا — المسار الأساسي.
 *
 * كل حقل رقمي بيفتح لوحة أرقام كبيرة مخصصة (مش كيبورد النظام).
 * ترتيب الحقول زي الفاتورة المصرية: الصنف · العيار · جرام · مليجم · العدد · سعر الجرام · المصنعية · الخصم.
 * الوزن بيتحسب من جرام + مليجم (١٨ و٥٠٠ = ١٨.٥).
 * كل رقم محسوب بيبان جاي من إيه — مفيش حساب مخفي.
 */
class InvoiceEntryActivity : BaseActivity() {

    private class Row {
        lateinit var card: LinearLayout
        lateinit var name: EditText
        lateinit var grams: EditText
        lateinit var millis: EditText
        lateinit var count: EditText
        lateinit var price: EditText
        lateinit var workmanship: EditText
        lateinit var discount: EditText
        lateinit var stonesGrams: EditText
        lateinit var stonesMillis: EditText
        lateinit var stonesKnown: CheckBox
        lateinit var priceLabel: TextView
        lateinit var workmanshipBox: LinearLayout
        lateinit var cashbackWithBox: Button
        lateinit var cashbackWithoutBox: Button
        lateinit var cashbackNone: Button
        lateinit var cashbackLabel: TextView
        lateinit var cashbackRow: LinearLayout
        var cashbackPackaging: CashbackPackaging? = null
        lateinit var karatButtons: List<Button>
        lateinit var kindButtons: List<Button>
        var karat: Int = 21
        /** نوع الصنف: بيغيّر الدمغة. المشغول ١٫٥ ج/جم والسبيكة ٠٫٠٢ ج/جم. */
        var kind: Kind = Kind.WORKED
        lateinit var weightLabel: TextView
    }

    private lateinit var body: LinearLayout
    private lateinit var itemsHost: LinearLayout
    private lateinit var summaryCard: LinearLayout
    private lateinit var resultsHost: LinearLayout
    private lateinit var statedTotal: EditText
    private lateinit var statedTotalCard: LinearLayout
    private lateinit var mismatch: TextView
    private val rows = ArrayList<Row>()
    companion object {
        /**
         * خطّاف للاختبارات فقط: محرّك OCR بديل عشان نقدر نمشي مسار الصورة كامل
         * من غير تيسيركت. الإنتاج بيسيبه null.
         */
        @Volatile
        var ocrOverride: OcrEngine? = null
    }

    private val ocr: OcrEngine get() = ocrOverride ?: TesseractOcrEngine()
    private var cameraUri: android.net.Uri? = null
    private var mode: Mode = Mode.BUY
    private var lastSnapshot: String? = null
    private var lastSavedSnapshot: String? = null
    private var lastSavedRecordId: Long? = null
    /** D4: النص الخام اللي اتقرا من الصورة — بيتخزن كأثر للمراجعة، ومابيتعرضش للمستخدم. */
    private var rawOcrText: String? = null
    private lateinit var metaMerchant: EditText
    private lateinit var metaInvoiceNo: EditText
    private lateinit var metaInvoiceDate: EditText
    private lateinit var metaNotes: EditText
    private lateinit var modeBuyButton: Button
    private lateinit var modeSellButton: Button

    private val takePicture =
        registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
            if (ok) cameraUri?.let { readImage(it) }
        }
    // منتقي الصور الحديث: بيحترم الثيم الغامق. المستندات القديمة (GET_CONTENT)
    // كانت بتطلع فاتحة على أجهزة كتير. على أندرويد أقدم من ١١ بيرجع لمستندات النظام.
    private val pickImage =
        registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            uri?.let { readImage(it) }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        body = scrollRoot()
        addTitle(body, "محلل الفواتير")
        addParagraph(body, "اكتب الأصناف زي الفاتورة. كل صنف بيتحسب لوحده، والمقارنة بالمرجعية استرشادية.")

        val modeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        modeBuyButton = Button(this).apply {
            text = "شراء من محل"
            isAllCaps = false
            setOnClickListener { changeMode(Mode.BUY) }
        }
        modeSellButton = Button(this).apply {
            text = "بيع للمحل"
            isAllCaps = false
            setOnClickListener { changeMode(Mode.SELL) }
        }
        modeRow.addView(modeBuyButton, LinearLayout.LayoutParams(0, dp(52), 1f))
        modeRow.addView(modeSellButton, LinearLayout.LayoutParams(0, dp(52), 1f))
        body.addView(modeRow)
        updateModeButtons()

        // اختياران بنفس الوزن: إدخال يدوي أو تصوير — والاتنين بيوصلوا لنفس صفوف المراجعة.
        val choices = LinearLayout(this)
        choices.orientation = LinearLayout.HORIZONTAL
        val manual = Button(this).apply {
            text = "إدخال يدوي"
            textSize = 16f
            isAllCaps = false
            setOnClickListener { rows.lastOrNull()?.grams?.requestFocus() }
        }
        val camera = Button(this).apply {
            text = "صوّر الفاتورة"
            textSize = 16f
            isAllCaps = false
            setOnClickListener { launchCamera() }
        }
        choices.addView(manual, LinearLayout.LayoutParams(0, dp(56), 1f))
        choices.addView(camera, LinearLayout.LayoutParams(0, dp(56), 1f))
        body.addView(choices)
        addButton(body, "من صورة في الهاتف") {
            pickImage.launch(
                androidx.activity.result.PickVisualMediaRequest(
                    ActivityResultContracts.PickVisualMedia.ImageOnly
                )
            )
        }

        // بيانات الفاتورة: اختيارية، وبتظهر زي ما المستخدم كتبها في جواز الصفقة.
        val metaCard = addCard(body, "بيانات الفاتورة (اختياري)")
        metaMerchant = EditText(this).apply { hint = "اسم المحل زي ما هو مكتوب" }
        metaInvoiceNo = EditText(this).apply { hint = "رقم الفاتورة" }
        metaInvoiceDate = EditText(this).apply { hint = "18/12/2026" }
        metaNotes = EditText(this).apply { hint = "أي ملاحظة على الفاتورة" }
        // عنوان لكل حقل فوقه — «ملاحظات» كانت placeholder في مكان العنوان.
        metaCard.addView(labeled("اسم المحل", metaMerchant))
        metaCard.addView(labeled("رقم الفاتورة", metaInvoiceNo))
        metaCard.addView(labeled("تاريخ الفاتورة", metaInvoiceDate))
        metaCard.addView(labeled("ملاحظات", metaNotes))

        summaryCard = addCard(body, "الملخص")
        statedTotal = EditText(this).apply {
            hint = "الإجمالي المكتوب في الفاتورة"
            inputType = InputType.TYPE_NULL
            isFocusable = false
            setOnClickListener { openKeypad(this, "الإجمالي المكتوب في الفاتورة") }
        }
        statedTotalCard = addCard(body, "الإجمالي المكتوب في الفاتورة (اختياري)")
        statedTotalCard.addView(statedTotal)
        mismatch = TextView(this)
        mismatch.textSize = fsSmall
        mismatch.setTextColor(col(R.color.danger))
        statedTotalCard.addView(mismatch)

        itemsHost = LinearLayout(this)
        itemsHost.orientation = LinearLayout.VERTICAL
        body.addView(itemsHost)

        addButton(body, "صنف جديد (نفس العيار والسعر)") { addRow(copyFrom = rows.lastOrNull()) }
        addButton(body, "حلّل الفاتورة", primary = true) { analyze() }
        addButton(body, "اعتماد وحفظ جواز الصفقة", primary = true, gradient = true) { saveAnalysis() }

        resultsHost = LinearLayout(this)
        resultsHost.orientation = LinearLayout.VERTICAL
        body.addView(resultsHost)

        if (!restoreDraft()) addRow(null)
        updateSummary()
    }

    // ---------------- لوحة الأرقام ----------------

    /** لوحة أرقام كبيرة: ١-٩ · ٠ · عشري · مسح · رجوع · تم. */
    private fun openKeypad(target: EditText, label: String) {
        val panel = LinearLayout(this)
        panel.orientation = LinearLayout.VERTICAL
        panel.setPadding(dp(12), dp(12), dp(12), dp(12))

        val head = TextView(this)
        head.text = label
        head.textSize = fsSection
        head.setTypeface(null, android.graphics.Typeface.BOLD)
        panel.addView(head)

        val value = TextView(this)
        value.text = target.text.toString().ifBlank { "0" }
        value.textSize = 30f
        value.gravity = Gravity.END
        value.setPadding(0, dp(8), 0, dp(8))
        panel.addView(value)

        val dialog = AlertDialog.Builder(this).setView(panel).create()

        fun type(ch: String) {
            val cur = value.text.toString()
            value.text = when {
                ch == "C" -> ""
                ch == "<" -> if (cur.length <= 1) "" else cur.dropLast(1)
                ch == "." -> if (cur.contains(".")) cur else if (cur.isEmpty()) "0." else cur + "."
                else -> if (cur == "0") ch else cur + ch
            }
        }

        fun key(text: String, weight: Float = 1f, onClick: () -> Unit): Button {
            val b = Button(this)
            b.text = text
            b.textSize = 22f
            b.isAllCaps = false
            b.setOnClickListener { onClick() }
            return b
        }

        val keys = listOf(
            listOf("1", "2", "3"),
            listOf("4", "5", "6"),
            listOf("7", "8", "9"),
            listOf(".", "0", "<")
        )
        keys.forEach { line ->
            val r = LinearLayout(this)
            r.orientation = LinearLayout.HORIZONTAL
            line.forEach { k ->
                val b = key(k) { type(k) }
                r.addView(b, LinearLayout.LayoutParams(0, dp(58), 1f))
            }
            panel.addView(r)
        }
        val actions = LinearLayout(this)
        actions.orientation = LinearLayout.HORIZONTAL
        actions.addView(key("مسح") { type("C") }, LinearLayout.LayoutParams(0, dp(56), 1f))
        actions.addView(key("تم") {
            target.setText(value.text.toString())
            dialog.dismiss()
            updateSummary()
        }, LinearLayout.LayoutParams(0, dp(56), 1f))
        panel.addView(actions)
        dialog.show()
    }

    // ---------------- الصفوف ----------------

    private fun addRow(copyFrom: Row?) {
        val r = Row()
        r.karat = copyFrom?.karat ?: 21
        val card = addCard(itemsHost, "صنف " + (rows.size + 1))
        r.card = card

        r.name = EditText(this).apply { hint = "اسم الصنف (اختياري)" }
        // الاسم لوحده بيعمل سطر ناقص، فلازم الملخص يتحدّث مع الكتابة.
        r.name.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { updateSummary() }
        })
        card.addView(r.name)

        // العيار: ٣ أزرار بدل القايمة
        val karatBox = LinearLayout(this)
        karatBox.orientation = LinearLayout.VERTICAL
        val label = TextView(this)
        label.text = "العيار"
        label.textSize = fsSmall
        label.setTextColor(col(R.color.text_secondary))
        label.setPadding(0, 0, 0, dp(8))
        karatBox.addView(label)
        val karatRow = LinearLayout(this)
        karatRow.orientation = LinearLayout.HORIZONTAL
        val buttons = ArrayList<Button>()
        listOf(24, 21, 18).forEach { k ->
            val b = Button(this)
            b.text = k.toString()
            b.textSize = 16f
            b.isAllCaps = false
            b.setOnClickListener {
                r.karat = k
                paintKarat(buttons, k)
                updateSummary()
            }
            buttons.add(b)
            karatRow.addView(b, LinearLayout.LayoutParams(0, dp(44), 1f))
        }
        paintKarat(buttons, r.karat)
        r.karatButtons = buttons
        karatBox.addView(karatRow)
        card.addView(karatBox)

        // النوع: كان كل صنف بيتبعت «مشغول» حتى السبائك، فدمغة السبيكة كانت بتتحسب ١٫٥ ج/جم.
        val kindBox = LinearLayout(this)
        kindBox.orientation = LinearLayout.VERTICAL
        val kindLabel = TextView(this)
        kindLabel.text = "النوع"
        kindLabel.textSize = fsSmall
        kindLabel.setTextColor(col(R.color.text_secondary))
        kindLabel.setPadding(0, dp(8), 0, dp(8))
        kindBox.addView(kindLabel)
        val kindRow = LinearLayout(this)
        kindRow.orientation = LinearLayout.HORIZONTAL
        val kindButtons = ArrayList<Button>()
        listOf(Kind.WORKED to "مشغول", Kind.BAR to "سبيكة", Kind.COIN to "عملة").forEach { pair ->
            val k = pair.first
            val name = pair.second
            val b = Button(this)
            b.text = name
            b.textSize = 15f
            b.isAllCaps = false
            b.tag = k
            b.setOnClickListener {
                r.kind = k
                paintKind(kindButtons, k)
                updateSummary()
            }
            kindButtons.add(b)
            kindRow.addView(b, LinearLayout.LayoutParams(0, dp(44), 1f))
        }
        paintKind(kindButtons, r.kind)
        r.kindButtons = kindButtons
        kindBox.addView(kindRow)
        card.addView(kindBox)

        // جرام + مليجم في عمودين زي الفاتورة
        val wRow = LinearLayout(this)
        wRow.orientation = LinearLayout.HORIZONTAL
        r.grams = numberField("جرام") { updateSummary() }
        r.millis = numberField("مليجم") { updateSummary() }
        wRow.addView(labeled("جرام", r.grams), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        wRow.addView(labeled("مليجم", r.millis), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(wRow)

        r.weightLabel = TextView(this)
        r.weightLabel.textSize = fsSmall
        r.weightLabel.setTextColor(col(R.color.text_secondary))
        card.addView(r.weightLabel)

        r.stonesKnown = CheckBox(this).apply {
            text = "وزن الفصوص معلوم (اكتب صفر لو مفيش فصوص)"
            setOnCheckedChangeListener { _, _ -> updateSummary() }
        }
        card.addView(r.stonesKnown)
        val stonesRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        r.stonesGrams = numberField("جرام الفصوص") { updateSummary() }
        r.stonesMillis = numberField("مليجم الفصوص") { updateSummary() }
        stonesRow.addView(labeled("وزن الفصوص — جرام", r.stonesGrams),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        stonesRow.addView(labeled("مليجم", r.stonesMillis),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(stonesRow)

        r.count = numberField("العدد") { updateSummary() }
        card.addView(labeled("العدد", r.count))

        r.price = numberField("سعر الجرام") { updateSummary() }
        r.priceLabel = TextView(this).apply {
            text = if (mode == Mode.BUY) "سعر الجرام (ج.م)" else "سعر الجرام المعروض من المحل (ج.م)"
            textSize = fsSmall
            setTextColor(col(R.color.text_secondary))
        }
        card.addView(r.priceLabel)
        card.addView(r.price)
        val cached = PriceStore(this).load()
        val suggested = if (mode == Mode.BUY)
            copyFrom?.price?.text?.toString()?.takeIf { it.isNotBlank() }
                ?: cached?.gold(r.karat.toString())?.toPlainString()
        else null
        if (!suggested.isNullOrBlank()) r.price.setText(suggested)

        r.workmanship = numberField("المصنعية في الصنف") { updateSummary() }
        r.workmanshipBox = labeled("المصنعية المدفوعة في الصنف (ج.م)", r.workmanship)
        card.addView(r.workmanshipBox)

        r.discount = numberField("خصم") { updateSummary() }
        card.addView(labeled(if (mode == Mode.BUY) "خصم على الصنف (ج.م)" else "استقطاع من عرض الشراء (ج.م)", r.discount))

        r.cashbackLabel = TextView(this).apply {
            text = "حالة العلبة (اختياري) — لتحديد شرط الكاش باك"
            textSize = fsSmall
        }
        card.addView(r.cashbackLabel)
        r.cashbackRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        r.cashbackWithBox = Button(this).apply {
            text = "مع العلبة"
            isAllCaps = false
            setOnClickListener {
                r.cashbackPackaging = CashbackPackaging.WITH_BOX
                updateCashbackButtons(r)
                updateSummary()
            }
        }
        r.cashbackWithoutBox = Button(this).apply {
            text = "بدون العلبة"
            isAllCaps = false
            setOnClickListener {
                r.cashbackPackaging = CashbackPackaging.WITHOUT_BOX
                updateCashbackButtons(r)
                updateSummary()
            }
        }
        // حالة صريحة «مش محدد» — من غيرها الشيبين الفاضيين بيتقروا كأن الشاشة باظت.
        r.cashbackNone = Button(this).apply {
            text = "مش محدد"
            isAllCaps = false
            setOnClickListener {
                r.cashbackPackaging = null
                updateCashbackButtons(r)
                updateSummary()
            }
        }
        r.cashbackRow.addView(r.cashbackNone, LinearLayout.LayoutParams(0, dp(44), 1f))
        r.cashbackRow.addView(r.cashbackWithBox, LinearLayout.LayoutParams(0, dp(44), 1f))
        r.cashbackRow.addView(r.cashbackWithoutBox, LinearLayout.LayoutParams(0, dp(44), 1f))
        card.addView(r.cashbackRow)
        updateCashbackButtons(r)
        if (mode == Mode.SELL) {
            r.workmanshipBox.visibility = android.view.View.GONE
            r.cashbackLabel.visibility = android.view.View.GONE
            r.cashbackRow.visibility = android.view.View.GONE
        }

        addButton(card, "حذف الصنف") {
            itemsHost.removeView(card)
            rows.remove(r)
            updateSummary()
        }
        rows.add(r)
        updateWeightLabel(r)
    }

    private fun updateModeButtons() {
        styleChoice(modeBuyButton, mode == Mode.BUY)
        styleChoice(modeSellButton, mode == Mode.SELL)
    }

    private fun paintKarat(buttons: List<Button>, karat: Int) {
        buttons.forEach { styleChoice(it, it.text.toString().toIntOrNull() == karat) }
    }

    private fun paintKind(buttons: List<Button>, kind: Kind) {
        buttons.forEach { styleChoice(it, it.tag === kind) }
    }

    private fun changeMode(next: Mode) {
        if (mode == next) return
        mode = next
        rows.forEach { r ->
            // مابنمسحش سعر المستخدم عند تغيير الوضع — بنغير العنوان بس
            r.priceLabel.text = if (mode == Mode.BUY) "سعر الجرام (ج.م)" else "سعر الجرام المعروض من المحل (ج.م)"
            r.workmanshipBox.visibility = if (mode == Mode.BUY) android.view.View.VISIBLE else android.view.View.GONE
            r.cashbackLabel.visibility = if (mode == Mode.BUY) android.view.View.VISIBLE else android.view.View.GONE
            r.cashbackRow.visibility = if (mode == Mode.BUY) android.view.View.VISIBLE else android.view.View.GONE
        }
        updateModeButtons()
        statedTotalCard.visibility = if (mode == Mode.BUY) android.view.View.VISIBLE else android.view.View.GONE
        lastSnapshot = null
        resultsHost.removeAllViews()
        updateSummary()
    }

    private fun updateCashbackButtons(row: Row) {
        styleChoice(row.cashbackNone, row.cashbackPackaging == null)
        styleChoice(row.cashbackWithBox, row.cashbackPackaging == CashbackPackaging.WITH_BOX)
        styleChoice(row.cashbackWithoutBox, row.cashbackPackaging == CashbackPackaging.WITHOUT_BOX)
    }

    private fun stonesWeightOf(row: Row): BigDecimal? {
        val grams = num(row.stonesGrams) ?: return null
        val millis = num(row.stonesMillis) ?: BigDecimal.ZERO
        return grams.add(millis.divide(BigDecimal(1000), 3, RoundingMode.HALF_UP))
    }

    private fun numberField(hintText: String, onChange: () -> Unit): EditText =
        EditText(this).apply {
            // العنوان جنب الحقل هو اللي بيوضّح، فمفيش تكرار في الـhint
            hint = ""
            inputType = InputType.TYPE_NULL
            isFocusable = false
            setOnClickListener { openKeypad(this, hintText) }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) { onChange() }
            })
        }

    private fun labeled(label: String, view: android.view.View): LinearLayout {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        val t = TextView(this)
        t.text = label
        t.textSize = fsSmall
        t.setTextColor(col(R.color.text_secondary))
        box.addView(t)
        box.addView(view)
        return box
    }

    private fun launchCamera() {
        val dir = File(cacheDir, "camera").apply { mkdirs() }
        val f = File(dir, "invoice_" + System.currentTimeMillis() + ".jpg")
        val uri = FileProvider.getUriForFile(this, packageName + ".fileprovider", f)
        cameraUri = uri
        takePicture.launch(uri)
    }

    private fun readImage(uri: android.net.Uri) {
        lastSnapshot = null
        rawOcrText = null
        resultsHost.removeAllViews()
        val c = addCard(resultsHost, "بنقرا الصورة")
        addParagraph(c, "بنستخرج النص على الجهاز…")

        ocr.recognizeText(this, uri) { outcome ->
            resultsHost.removeAllViews()
            outcome.fold(
                onSuccess = { text -> applyOcrText(text) },
                onFailure = { e ->
                    val f = addCard(resultsHost, "تعذّرت قراءة الصورة")
                    addParagraph(f, e.message ?: "خطأ غير معروف", col(R.color.danger))
                    addParagraph(f, "كمّل الأصناف بالإدخال اليدوي — مفيش أي رقم بيتخمّن.", col(R.color.text_secondary))
                }
            )
        }
    }

    /**
     * تطبيق نص القراءة على الشاشة: بيمسح السطور ويحط المسودة، وبيحترم العيار المش
     * مقروء (0) بدل ما يخترع ٢١. القراءة الحقيقية بتنادي عليها، والاختبار كمان.
     */
    @androidx.annotation.VisibleForTesting
    fun applyOcrText(text: String) {
        rawOcrText = text
        val drafts = InvoiceLineParser.parseLines(text)
        if (drafts.isEmpty()) {
            val f = addCard(resultsHost, "الصورة مش واضحة")
            addParagraph(f, "مقدرناش نقرا أصناف واضحة منها. الأصناف اللي تحت زي ما هي — " +
                "كمّل بياناتها بالإدخال اليدوي.", col(R.color.warn_text))
            return
        }
        rows.clear()
        itemsHost.removeAllViews()
        drafts.forEach { d ->
            addRow(null)
            val r = rows.last()
            r.name.setText(d.name)
            r.karat = d.karat
            paintKarat(r.karatButtons, r.karat)
            d.grossGrams?.let {
                val whole = it.setScale(0, RoundingMode.DOWN)
                r.grams.setText(whole.toPlainString())
                val frac = it.subtract(whole).multiply(BigDecimal(1000)).setScale(0, RoundingMode.HALF_UP)
                if (frac.signum() > 0) r.millis.setText(frac.toPlainString())
            }
            if (mode == Mode.BUY) d.gramPrice?.let { r.price.setText(it.toPlainString()) }
            d.workmanshipTotal?.let { r.workmanship.setText(it.toPlainString()) }
        }
        updateSummary()
        val rev = addCard(resultsHost, "راجع القراءة قبل التحليل")
        addParagraph(rev, if (mode == Mode.SELL)
            "دي قراءة أولية من الصورة، مش أرقام مؤكدة. راجع الوزن والعيار، وأدخل سعر عرض شراء المحل يدويًا؛ لم نستخدم سعر الفاتورة المستخرج كسعر عرض."
        else
            "دي قراءة أولية من الصورة، مش أرقام مؤكدة. راجع كل وزن وعيار وسعر، وكمّل الناقص من الصفوف فوق، وبعدها اضغط «حلّل الفاتورة».",
            col(R.color.warn_text))
        drafts.filter { it.warnings.isNotEmpty() }.forEachIndexed { i, d ->
            addParagraph(rev, "• سطر " + (i + 1) + ": " + d.warnings.joinToString(" · "),
                col(R.color.danger))
        }
        drafts.filter { it.missing.isNotEmpty() }.forEachIndexed { i, d ->
            addParagraph(rev, "• سطر " + (i + 1) + " ناقص: " + d.missing.joinToString(" · "),
                col(R.color.warn_text))
        }
    }

    /** نفس تفسير الأرقام اللي في OCR: `1,5` = ١٫٥، و`1.250` مش ١٫٢٥٠. */
    private fun num(e: EditText): BigDecimal? = com.mersad.gold.ocr.ArabicNumbers.value(e.text.toString())

    /** الوزن = جرام + مليجم ÷ ١٠٠٠، زي ما الفاتورة بتكتبها في عمودين. */
    private fun weightOf(r: Row): BigDecimal? {
        val g = num(r.grams) ?: return null
        val mg = num(r.millis) ?: BigDecimal.ZERO
        return g.add(mg.divide(BigDecimal(1000), 3, RoundingMode.HALF_UP))
    }

    private fun updateWeightLabel(r: Row) {
        val w = weightOf(r)
        r.weightLabel.text = if (w == null) "الوزن لسه مش مدخل" else "الوزن = " + w.stripTrailingZeros().toPlainString() + " جم"
    }

    /** الأصناف الفعلية بس — الصف الفاضي مش صنف ومش بيتعد ولا بيتحسب. */
    private fun activeRows(): List<Row> = rows.filter { weightOf(it) != null }

    /** السطور اللي فيها بيانات بس ناقصة الوزن — بتظهر للمستخدم، مش بتختفي. */
    private fun incompleteRows(): List<String> = rows.mapIndexedNotNull { i, r ->
        val hasSomething = r.name.text.isNotBlank() || r.price.text.isNotBlank() ||
            r.count.text.isNotBlank() || r.stonesGrams.text.isNotBlank() || r.stonesMillis.text.isNotBlank()
        if (weightOf(r) == null && hasSomething)
            "سطر " + (i + 1) + ": " + r.name.text.toString().ifBlank { "صنف بدون اسم" }
        else null
    }

    private fun fieldsOf(r: Row): List<Pair<String, EditText>> = listOf(
        "الوزن" to r.grams, "المليجرام" to r.millis, "العدد" to r.count, "سعر الجرام" to r.price,
        "المصنعية" to r.workmanship, "الخصم" to r.discount,
        "فصوص (جرام)" to r.stonesGrams, "فصوص (مليجرام)" to r.stonesMillis
    )

    /**
     * ٣: الأرقام الملتبسة (`1.250` = ١٫٢٥ ولا ١٢٥٠؟) لازم توصل للمستخدم.
     * قبل كده العلم كان بيتحط في المحلل وسايبه، والشاشة كانت بتاخد الرقم على إنه آلاف.
     */
    private fun ambiguityWarnings(): List<String> {
        val out = ArrayList<String>()
        rows.forEachIndexed { i, r ->
            fieldsOf(r).forEach { pair ->
                val label = pair.first
                val field = pair.second
                val p = com.mersad.gold.ocr.ArabicNumbers.parse(field.text.toString())
                if (p.ambiguous && p.value != null) {
                    out.add("سطر " + (i + 1) + " — " + label + ": «" + p.raw + "» ملتبس، واتقرأ " +
                        p.value.stripTrailingZeros().toPlainString() + ". اكتبه من غير فاصل آلاف.")
                }
            }
        }
        val stated = com.mersad.gold.ocr.ArabicNumbers.parse(statedTotal.text.toString())
        if (stated.ambiguous && stated.value != null) {
            out.add("الإجمالي المكتوب: «" + stated.raw + "» ملتبس، واتقرأ " +
                stated.value.stripTrailingZeros().toPlainString() + ".")
        }
        return out
    }

    /** سبب منع الإجمالي النهائي، لو فيه. */
    private fun blockReason(): String? = when {
        rows.any { it.karat !in listOf(24, 21, 18) } -> "حدّد العيار (24 · 21 · 18) قبل التحليل"
        ambiguityWarnings().isNotEmpty() -> "فيه رقم ملتبس — راجعه"
        // قاعدة المالك: مفيش عيار بيتخترع. سطر من غير عيار بيوقف التحليل لحد ما المستخدم يختاره.
        rows.any { it.kind != Kind.SILVER && it.karat == 0 } -> "فيه سطر من غير عيار — اختار العيار"
        incompleteRows().isNotEmpty() -> "فيه سطر ناقص الوزن"
        else -> null
    }

    private fun totalText(result: InvoiceAnalyzer.InvoiceResult): String {
        val block = blockReason()
        return when {
            block != null -> "غير متاح — " + block
            result.items.isNotEmpty() && result.items.all { it.total != null } -> show(result.payable) + " ج.م"
            else -> "غير متاح — بيانات ناقصة"
        }
    }

    private fun inputs(): List<ItemInput> = activeRows().map { r ->
        val w = weightOf(r)
        val count = num(r.count)?.toInt() ?: 1
        ItemInput(
            name = r.name.text.toString(),
            kind = r.kind,
            karat = r.karat,
            // A7: الوزن المدخل = إجمالي السطر، والعدد بيوصف بس ومش بيضاعف.
            pieces = count,
            grossGrams = w,
            gramPrice = num(r.price),
            stonesKnown = r.stonesKnown.isChecked,
            stonesGrams = if (r.stonesKnown.isChecked) stonesWeightOf(r) else null,
            workmanshipTotal = if (mode == Mode.BUY) num(r.workmanship) else null,
            discount = num(r.discount),
            cashbackPackaging = r.cashbackPackaging
        )
    }

    private fun updateSummary() {
        // أي تعديل بعد التحليل يبطل اللقطة المعروضة؛ لا نحفظ نتيجة قديمة على أنها نتيجة المدخلات الحالية.
        lastSnapshot = null
        resultsHost.removeAllViews()
        rows.forEach { updateWeightLabel(it) }
        val active = activeRows()
        summaryCard.removeAllViews()

        // مفيش ولا وزن متسجل: مفيش صف أرقام كلها أصفار — سطر باهت بس.
        if (active.isEmpty()) {
            val hint = TextView(this)
            hint.text = "لسه مفيش أصناف — ابدأ بكتابة وزن أول صنف."
            hint.textSize = fsBody
            hint.setTextColor(col(R.color.text_hint))
            summaryCard.addView(hint)
            mismatch.text = ""
            saveDraft()
            return
        }

        val result = InvoiceAnalyzer.analyze(this, inputs(),
            if (mode == Mode.BUY) num(statedTotal) else null, mode)
        addRow(summaryCard, "عدد الأصناف", active.size.toString())
        addRow(summaryCard, "إجمالي الوزن",
            if (result.items.isNotEmpty() && result.items.all { it.netGrams != null })
                show(result.items.mapNotNull { it.netGrams }.fold(BigDecimal.ZERO, BigDecimal::add)) + " جم"
            else "غير متاح — راجع وزن الفصوص")
        if (mode == Mode.BUY) {
            addRow(summaryCard, "إجمالي المصنعية", show(result.workmanshipTotal) + " ج.م")
            addRow(summaryCard, "إجمالي الدمغة", show(result.hallmarkTotal) + " ج.م")
            addRow(summaryCard, "إجمالي الضريبة", show(result.vatTotal) + " ج.م")
            addRow(summaryCard, "الإجمالي المحسوب", totalText(result))
        } else {
            addRow(summaryCard, "قيمة عرض الشراء قبل الاستقطاعات", totalText(result))
        }

        val ambigs = ambiguityWarnings()
        val incomplete = incompleteRows()
        if (ambigs.isNotEmpty()) {
            addDivider(summaryCard)
            ambigs.forEach { addParagraph(summaryCard, "⚠ " + it, col(R.color.danger)) }
        }
        if (incomplete.isNotEmpty()) {
            addDivider(summaryCard)
            incomplete.forEach {
                addParagraph(summaryCard, it + " — الوزن مش مدخل، فمفيش إجمالي نهائي.", col(R.color.warn_text))
            }
        }

        val stated = if (mode == Mode.BUY) num(statedTotal) else null
        mismatch.text = when {
            stated == null -> ""
            result.items.isEmpty() || result.items.any { it.total == null } ->
                "المقارنة متوقفة — بيانات الأصناف ناقصة."
            else -> {
                val diff = result.payable - stated
                if (diff.abs() <= BigDecimal("1")) "المكتوب مطابق للمحسوب."
                else diffSentence("المحسوب", "المكتوب في الفاتورة", diff, BigDecimal("1")) + "."
            }
        }
        saveDraft()
    }

    private fun meta() = PassportMeta(
        merchantName = metaMerchant.text.toString().trim(),
        invoiceNumber = metaInvoiceNo.text.toString().trim(),
        invoiceDate = metaInvoiceDate.text.toString().trim(),
        notes = metaNotes.text.toString().trim(),
        appVersion = com.mersad.gold.BuildConfig.VERSION_NAME + " (" + com.mersad.gold.BuildConfig.VERSION_CODE + ")"
    )

    private fun openPassport(recordId: Long) {
        startActivity(android.content.Intent(this, DealPassportActivity::class.java).putExtra("recordId", recordId))
    }

    // ---------------- الحفظ التلقائي ----------------

    private fun saveDraft() {
        val arr = JSONArray()
        rows.forEach { r ->
            arr.put(JSONObject().apply {
                put("name", r.name.text.toString())
                put("karat", r.karat)
                put("grams", r.grams.text.toString())
                put("millis", r.millis.text.toString())
                put("count", r.count.text.toString())
                put("price", r.price.text.toString())
                put("work", r.workmanship.text.toString())
                put("discount", r.discount.text.toString())
                put("stonesGrams", r.stonesGrams.text.toString())
                put("stonesMillis", r.stonesMillis.text.toString())
                put("stonesKnown", r.stonesKnown.isChecked)
                put("cashbackPackaging", r.cashbackPackaging?.name ?: "")
            })
        }
        val o = JSONObject().apply {
            put("rows", arr)
            put("stated", statedTotal.text.toString())
            put("mode", mode.name)
            put("metaMerchant", metaMerchant.text.toString())
            put("metaInvoiceNo", metaInvoiceNo.text.toString())
            put("metaInvoiceDate", metaInvoiceDate.text.toString())
            put("metaNotes", metaNotes.text.toString())
        }
        PriceStore(this).putString("invoice_draft", o.toString())
    }

    private fun restoreDraft(): Boolean {
        val raw = PriceStore(this).getString("invoice_draft") ?: return false
        val o = runCatching { JSONObject(raw) }.getOrNull() ?: return false
        val arr = o.optJSONArray("rows") ?: return false
        if (arr.length() == 0) return false
        statedTotal.setText(o.optString("stated"))
        metaMerchant.setText(o.optString("metaMerchant"))
        metaInvoiceNo.setText(o.optString("metaInvoiceNo"))
        metaInvoiceDate.setText(o.optString("metaInvoiceDate"))
        metaNotes.setText(o.optString("metaNotes"))
        mode = runCatching { Mode.valueOf(o.optString("mode", "BUY")) }.getOrDefault(Mode.BUY)
        for (i in 0 until arr.length()) {
            val it = arr.getJSONObject(i)
            addRow(null)
            val r = rows.last()
            r.name.setText(it.optString("name"))
            // 0 = العيار مش مقروء من الصورة — مفيش 21 مخترع، والتحليل بيقف لحد ما المستخدم يحدده.
            r.karat = it.optInt("karat", 0)
            paintKarat(r.karatButtons, r.karat)
            r.grams.setText(it.optString("grams"))
            r.millis.setText(it.optString("millis"))
            r.count.setText(it.optString("count"))
            r.price.setText(it.optString("price"))
            r.workmanship.setText(it.optString("work"))
            r.discount.setText(it.optString("discount"))
            r.stonesGrams.setText(it.optString("stonesGrams"))
            r.stonesMillis.setText(it.optString("stonesMillis"))
            r.stonesKnown.isChecked = it.optBoolean("stonesKnown", false)
            r.cashbackPackaging = runCatching {
                CashbackPackaging.valueOf(it.optString("cashbackPackaging"))
            }.getOrNull()
            updateCashbackButtons(r)
        }
        updateModeButtons()
        statedTotalCard.visibility = if (mode == Mode.BUY) android.view.View.VISIBLE else android.view.View.GONE
        return true
    }

    // ---------------- التحليل ----------------

    /** A3: هل الأسعار المرجعية اللي بنقارن بيها مؤكدة ولا تقديرية ولا قديمة؟ */
    private fun reliability(): InvoiceAnalyzer.ReferenceReliability {
        val snap = PriceStore(this).load() ?: return InvoiceAnalyzer.ReferenceReliability.STALE
        if (com.mersad.gold.prices.PriceFreshness.of(snap.fetchedAt).isStale) {
            return InvoiceAnalyzer.ReferenceReliability.STALE
        }
        return if (snap.confirmed) InvoiceAnalyzer.ReferenceReliability.VERIFIED
        else InvoiceAnalyzer.ReferenceReliability.ESTIMATED
    }

    private fun analyze() {
        resultsHost.removeAllViews()
        val ambigs = ambiguityWarnings()
        if (ambigs.isNotEmpty()) {
            val c = addCard(resultsHost, "مش هحسب على رقم ملتبس")
            ambigs.forEach { addParagraph(c, "• " + it, col(R.color.danger)) }
            addParagraph(c, "عدّل الرقم أو اكتبه من غير فاصل آلاف، وبعدها اضغط «حلّل الفاتورة».",
                col(R.color.text_secondary))
            return
        }
        val result = InvoiceAnalyzer.analyze(this, inputs(),
            if (mode == Mode.BUY) num(statedTotal) else null, mode, reliability())

        val c = addCard(resultsHost, "نتيجة التحليل — " + result.status.label)
        if (result.status == InvoiceAnalyzer.Status.NOT_ANALYZABLE) {
            addParagraph(c, "البيانات الأساسية ناقصة (وزن أو سعر جرام)، فمفيش حكم.", col(R.color.danger))
        }

        result.items.forEachIndexed { i, item ->
            val ic = addCard(resultsHost, "صنف " + (i + 1) +
                (if (item.input.name.isBlank()) "" else " — " + item.input.name))
            addRow(ic, "الوزن الصافي", item.netGrams?.let { show(it) + " جم" } ?: "—")
            addRow(ic, if (mode == Mode.BUY) "قيمة الذهب" else "قيمة عرض الشراء", item.metalValue?.let { show(it) + " ج.م" } ?: "—")
            if (mode == Mode.BUY) {
                addRow(ic, "المصنعية", item.workmanship?.let { show(it) + " ج.م" } ?: "—")
                addRow(ic, "الدمغة", item.hallmark?.let { show(it) + " ج.م" } ?: "—")
                addRow(ic, "الضريبة", item.vat?.let { show(it) + " ج.م" } ?: "—")
                addRow(ic, "الكاش باك", item.cashback?.let { show(it) + " ج.م" } ?: "—")
                item.cashbackCondition?.let { addParagraph(ic, "الكاش باك: $it", col(R.color.gold_dark)) }
            }
            addRow(ic, if (mode == Mode.BUY) "إجمالي الصنف" else "صافي عرض الشراء", item.total?.let { show(it) + " ج.م" } ?: "—")

            // المقارنة بالـ٥٪ المتعارف عليها — تتعرض دايمًا في وضع الشراء لما يبقى فيه
            // قيمة ذهب ومصنعية، مش بديل عن مقارنة النطاق/المرجعية.
            if (mode == Mode.BUY) {
                val check = com.mersad.gold.analyzer.InvoiceMath.checkWorkmanship(item.metalValue, item.workmanship)
                if (check != null) {
                    addDivider(ic)
                    addRow(ic, "مرجع المصنعية (٥٪ من قيمة الذهب)", show(check.referenceAmount) + " ج.م")
                    addRow(ic, "نسبة المصنعية", show(check.actualPct) + "٪")
                    addRow(ic, "الحكم", check.verdict,
                        when {
                            check.difference.signum() < 0 -> col(R.color.success)
                            check.difference.signum() == 0 -> col(R.color.text_primary)
                            else -> col(R.color.warn_text)
                        })
                    // قاعدة المالك: ممنوع إشارة + أو − على أي مبلغ — الاتجاه بالكلام.
                    addRow(ic, "الفرق عن المتعارف",
                        show(check.difference.abs()) + " ج.م " + when {
                            check.difference.signum() < 0 -> "أقل من المرجع"
                            check.difference.signum() > 0 -> "أعلى من المرجع"
                            else -> "مطابق للمرجع"
                        },
                        if (check.difference.signum() > 0) col(R.color.warn_text) else col(R.color.success))
                }
            }

            if (mode == Mode.BUY && item.rangeMin != null && item.rangeMax != null) {
                addDivider(ic)
                addRow(ic, "نطاق السوق المنشور", show(item.rangeMin) + "–" + show(item.rangeMax) + " ج/جم")
                item.rangeVerdict?.let { v ->
                    addRow(ic, "المصنعية مقارنة بالنطاق", v.label,
                        if (v == RangeVerdict.IN_RANGE) col(R.color.success) else col(R.color.warn_text))
                }
                item.officialAverage?.let { avg ->
                    addParagraph(ic, "متوسط محاسبي ضريبي: " + show(avg) + " ج/جم — " +
                        (item.officialAverageLabel ?: "مش مصنعية سوق"), col(R.color.text_hint))
                }
            } else if (mode == Mode.BUY && item.referencePerGram != null && item.referenceTotal != null) {
                addDivider(ic)
                // مرجعية **مصنعية** من جدول BTC — مش سعر جرام الذهب.
                addRow(ic, "مرجعية المصنعية للجرام (BTC)", show(item.referencePerGram) + " ج/جم")
                val refTotal = item.referenceTotal
                if (refTotal != null && item.workmanship != null) {
                    val diff = item.workmanship - refTotal
                    addParagraph(ic,
                        diffSentence(
                            "المصنعية المطلوبة (" + money(item.workmanship) + ")",
                            "مرجعية المصنعية (" + money(refTotal) + ")",
                            diff
                        ),
                        if (diff.abs() <= java.math.BigDecimal("50")) col(R.color.success) else col(R.color.warn_text))
                }
                item.referencePeriod?.let { addRow(ic, "فترة المرجعية", it) }
            } else if (mode == Mode.BUY && item.netGrams == null) {
                addParagraph(ic, "المقارنة متوقفة — وزن الذهب الصافي غير متاح أو غير مؤكد.", col(R.color.danger))
            } else if (mode == Mode.BUY) {
            } else {
                addParagraph(ic, "وضع البيع: المصنعية المدفوعة والدمغة والضريبة لا تُضاف لقيمة الاسترداد. الحساب مبني على سعر الجرام الذي أدخله المستخدم.", col(R.color.text_secondary))
            }
            item.issues.forEach { issue ->
                // الفرق بين البولتس ليه معنى: كل واحد مكتوب نوعه، واللون بيتبع النوع.
                val mark = when (issue.severity) {
                    Severity.ERROR -> "خطأ: " to col(R.color.danger)
                    Severity.WARNING -> "تنبيه: " to col(R.color.warn_text)
                    Severity.INFO -> "ملاحظة: " to col(R.color.text_primary)
                }
                addParagraph(ic, "• " + mark.first + issue.message, mark.second)
            }
        }

        val tot = addCard(resultsHost, "إجمالي الفاتورة")
        addRow(tot, "قيمة الذهب", show(result.metalTotal) + " ج.م")
        if (mode == Mode.BUY) {
            addRow(tot, "المصنعية", show(result.workmanshipTotal) + " ج.م")
            addRow(tot, "الدمغة", show(result.hallmarkTotal) + " ج.م")
            addRow(tot, "الضريبة", show(result.vatTotal) + " ج.م")
            addRow(tot, "الكاش باك المحتمل",
                if (result.items.any { it.cashback != null }) show(result.cashbackTotal) + " ج.م" else "غير محدد / غير متاح")
            addRow(tot, "المطلوب دفعه", show(result.payable) + " ج.م")
        } else {
            addRow(tot, "صافي عرض الشراء", show(result.payable) + " ج.م")
        }
        result.statedInvoiceTotal?.let { stated ->
            addRow(tot, "المكتوب في الفاتورة", show(stated) + " ج.م")
            // الفرق بالكلام مش بإشارة: «14,681.25-» كانت بتتقري غلط في RTL.
            val d = stated - result.payable
            addDiffLine(
                tot,
                "الفرق: " + diffSentence("المكتوب", "المحسوب", d, BigDecimal("1")),
                money(d.abs()),
                when {
                    d.abs() <= BigDecimal("1") -> col(R.color.text_primary)
                    d.signum() > 0 -> col(R.color.state_ok)
                    else -> col(R.color.state_danger)
                })
        }
        if (mode == Mode.BUY) {
            addParagraph(resultsHost, "الدمغة ١.٥٠ ج/جم للمشغول و٠.٠٢ ج/جم للسبائك فوق ١٠٠ جم، " +
                "والضريبة ١٤٪ على المصنعية بس. المقارنة استرشادية مش إثبات مخالفة.", col(R.color.text_secondary))
        } else {
            addParagraph(resultsHost, "لا تُضاف مصنعية الشراء السابقة إلى قيمة البيع للمحل. لا يصدر صافي نهائي إذا كان وزن الفصوص أو سعر عرض المحل ناقصًا.", col(R.color.text_secondary))
        }
        lastSnapshot = buildSnapshot(result)
    }

    private fun buildSnapshot(result: InvoiceAnalyzer.InvoiceResult): String {
        val inputJson = JSONArray()
        result.items.forEach { item ->
            val i = item.input
            inputJson.put(JSONObject().apply {
                put("name", i.name)
                put("kind", i.kind.name)
                put("karat", i.karat)
                put("grossGrams", i.grossGrams?.toPlainString() ?: JSONObject.NULL)
                put("stonesKnown", i.stonesKnown)
                put("stonesGrams", i.stonesGrams?.toPlainString() ?: JSONObject.NULL)
                put("gramPrice", i.gramPrice?.toPlainString() ?: JSONObject.NULL)
                put("workmanshipTotal", i.workmanshipTotal?.toPlainString() ?: JSONObject.NULL)
                put("discount", i.discount?.toPlainString() ?: JSONObject.NULL)
                put("cashbackPackaging", i.cashbackPackaging?.name ?: JSONObject.NULL)
            })
        }
        val resultJson = JSONObject().apply {
            put("metalTotal", result.metalTotal.toPlainString())
            put("workmanshipTotal", result.workmanshipTotal.toPlainString())
            put("hallmarkTotal", result.hallmarkTotal.toPlainString())
            put("vatTotal", result.vatTotal.toPlainString())
            put("discountTotal", result.discountTotal.toPlainString())
            put("cashbackTotal", result.cashbackTotal.toPlainString())
            put("statedInvoiceTotal", result.statedInvoiceTotal?.toPlainString() ?: JSONObject.NULL)
            put("differenceFromStated", result.differenceFromStated?.toPlainString() ?: JSONObject.NULL)
            put("payable", if (result.items.isNotEmpty() && result.items.all { it.total != null }) result.payable.toPlainString() else JSONObject.NULL)
            put("status", result.status.name)
            put("items", JSONArray().apply {
                result.items.forEach { item ->
                    put(JSONObject().apply {
                        put("name", item.input.name)
                        put("grossGrams", item.input.grossGrams?.toPlainString() ?: JSONObject.NULL)
                        put("stonesKnown", item.input.stonesKnown)
                        put("stonesGrams", item.input.stonesGrams?.toPlainString() ?: JSONObject.NULL)
                        put("gramPrice", item.input.gramPrice?.toPlainString() ?: JSONObject.NULL)
                        put("netGrams", item.netGrams?.toPlainString() ?: JSONObject.NULL)
                        put("metalValue", item.metalValue?.toPlainString() ?: JSONObject.NULL)
                        put("workmanship", item.workmanship?.toPlainString() ?: JSONObject.NULL)
                        put("hallmark", item.hallmark?.toPlainString() ?: JSONObject.NULL)
                        put("vat", item.vat?.toPlainString() ?: JSONObject.NULL)
                        put("cashback", item.cashback?.toPlainString() ?: JSONObject.NULL)
                        put("cashbackCondition", item.cashbackCondition ?: JSONObject.NULL)
                        put("status", item.status.name)
                        put("total", item.total?.toPlainString() ?: JSONObject.NULL)
                        put("referencePerGram", item.referencePerGram?.toPlainString() ?: JSONObject.NULL)
                        put("referenceTotal", item.referenceTotal?.toPlainString() ?: JSONObject.NULL)
                        put("referenceDiff", item.referenceDiff?.toPlainString() ?: JSONObject.NULL)
                        put("referencePeriod", item.referencePeriod ?: JSONObject.NULL)
                        put("referenceNeedsUpdate", item.referenceNeedsUpdate)
                        put("rangeVerdict", item.rangeVerdict?.name ?: JSONObject.NULL)
                        put("rangeMin", item.rangeMin?.toPlainString() ?: JSONObject.NULL)
                        put("rangeMax", item.rangeMax?.toPlainString() ?: JSONObject.NULL)
                        put("issues", JSONArray().apply {
                            item.issues.forEach { issue ->
                                put(JSONObject().put("severity", issue.severity.name).put("message", issue.message))
                            }
                        })
                    })
                }
            })
            put("issues", JSONArray().apply { result.issues.forEach { put(it.message) } })
        }
        val issuedAt = java.time.LocalDateTime.now().toString().replace('T', ' ').take(16)
        val passport = DealPassportBuilder.build(mode, result, meta(), issuedAt)
        return JSONObject().apply {
            put("schema", "mersad-analysis-snapshot/v2")
            put("passport", passport.serialize())
            // أثر المراجعة: النص اللي التطبيق قراه من الصورة. مش جزء من الجواز ولا بيتعرض في أي شاشة.
            rawOcrText?.takeIf { it.isNotBlank() }?.let { put("rawOcrText", it) }
            put("invoiceMeta", JSONObject().apply {
                put("merchant", meta().merchantName)
                put("number", meta().invoiceNumber)
                put("date", meta().invoiceDate)
                put("notes", meta().notes)
            })
            put("mode", mode.name)
            put("capturedAt", java.time.LocalDateTime.now().toString())
            put("inputs", inputJson)
            put("result", resultJson)
            put("priceSnapshotNote", "القيم المسجلة لقطة ثابتة وقت التحليل؛ لا يعاد حسابها عند تحديث الأسعار.")
            put("cashbackNote", "الكاش باك محتمل ومنفصل، ولا يُخصم من إجمالي الفاتورة.")
        }.toString()
    }

    private fun saveAnalysis() {
        if (blockReason() != null) {
            toastMsg("فيه سطر ناقص أو رقم ملتبس — كمّله الأول قبل الحفظ.")
            return
        }
        val snapshot = lastSnapshot
        if (snapshot.isNullOrBlank()) {
            toastMsg("حلّل البيانات أولًا قبل الحفظ.")
            return
        }
        if (lastSavedSnapshot == snapshot) {
            toastMsg("التحليل ده محفوظ بالفعل في السجل.")
            return
        }
        try {
            val repo = InvoiceAnalysisRepository(AppDatabase.get(this))
            // D1: نفس اللقطة مش بتتحفظ مرتين — لو موجودة بنفتحها.
            repo.findBySnapshot(snapshot)?.let { existing ->
                lastSavedSnapshot = snapshot
                lastSavedRecordId = existing
                toastMsg("اللقطة دي محفوظة بالفعل في جواز رقم $existing", long = true)
                addButton(resultsHost, "عرض جواز الصفقة") { openPassport(existing) }
                return
            }
            val json = JSONObject(snapshot)
            val result = json.getJSONObject("result")
            val total = if (result.isNull("payable")) null else result.optString("payable").takeIf { it.isNotBlank() }
            val id = repo.save(
                mode = mode.name,
                status = result.optString("status"),
                total = total,
                snapshotJson = snapshot
            )
            lastSavedSnapshot = snapshot
            lastSavedRecordId = id
            toastMsg("اتحفظ جواز الصفقة رقم $id", long = true)
            addButton(resultsHost, "عرض جواز الصفقة") { openPassport(id) }
        } catch (e: Exception) {
            toastMsg("تعذر حفظ التحليل: ${e.message ?: "خطأ"}", long = true)
        }
    }
}
