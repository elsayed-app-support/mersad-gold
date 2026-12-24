package com.mersad.gold.ui

import com.mersad.gold.R

import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import com.mersad.gold.analyzer.InvoiceAnalyzer
import com.mersad.gold.analyzer.InvoiceAnalyzer.ItemInput
import com.mersad.gold.analyzer.InvoiceAnalyzer.Kind
import com.mersad.gold.analyzer.InvoiceAnalyzer.Severity
import com.mersad.gold.analyzer.InvoiceAnalyzer.Status
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import com.mersad.gold.ocr.InvoiceLineParser
import com.mersad.gold.ocr.OcrEngine
import com.mersad.gold.ocr.TesseractOcrEngine
import com.mersad.gold.prices.PriceStore
import java.io.File
import java.math.BigDecimal

/**
 * محلل الفواتير: صنف صنف، وكل صنف بيتحسب لوحده.
 *
 * - الأرقام اللي بتتكتب هنا هي اللي بتتحسب — مفيش أي رقم مستنتج.
 * - الناقص بيظهر نقص، والحكم بيتأجل لو البيانات الأساسية مش موجودة.
 * - المقارنة بالمرجعية استرشادية، ومفيش اتهام لأي محل.
 */
class InvoiceAnalyzerActivity : BaseActivity() {

    private class Row {
        lateinit var card: LinearLayout
        lateinit var name: EditText
        lateinit var kind: Spinner
        lateinit var karat: Spinner
        lateinit var gross: EditText
        lateinit var stonesKnown: CheckBox
        lateinit var stones: EditText
        lateinit var gramPrice: EditText
        lateinit var workmanship: EditText
        lateinit var discount: EditText
    }

    private lateinit var body: LinearLayout
    private lateinit var itemsHost: LinearLayout
    private lateinit var resultsHost: LinearLayout
    private lateinit var statedTotal: EditText
    private val rows = ArrayList<Row>()
    private val ocr: OcrEngine = TesseractOcrEngine()
    private var cameraUri: android.net.Uri? = null

    private val takePicture =
        registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
            if (ok) cameraUri?.let { readImage(it) }
        }
    private val pickImage =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            uri?.let { readImage(it) }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        body = scrollRoot()
        addTitle(body, "محلل الفواتير")
        addParagraph(body, "اكتب أصناف الفاتورة زي ما هي مكتوبة. كل صنف بيتحسب لوحده، " +
            "والمقارنة بالمرجعية استرشادية — مش إثبات غلط على المحل.")

        itemsHost = LinearLayout(this)
        itemsHost.orientation = LinearLayout.VERTICAL
        body.addView(itemsHost)

        addParagraph(body, "تقدر تكتب الأصناف بنفسك، أو تصوّر الفاتورة والتطبيق يقراها — " +
            "وأي قراءة لازم تراجعها قبل التحليل.", col(R.color.text_secondary))
        addButton(body, "صوّر الفاتورة") { launchCamera() }
        addButton(body, "من صورة في الهاتف") { pickImage.launch("image/*") }
        addButton(body, "إضافة صنف") { addRow() }

        val totalCard = addCard(body, "إجمالي الفاتورة المكتوب (اختياري)")
        statedTotal = EditText(this)
        statedTotal.hint = "الإجمالي اللي مكتوب في الفاتورة"
        statedTotal.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        totalCard.addView(statedTotal)

        addButton(body, "حلّل الفاتورة") { analyze() }

        resultsHost = LinearLayout(this)
        resultsHost.orientation = LinearLayout.VERTICAL
        body.addView(resultsHost)

        addRow()
    }

    private fun launchCamera() {
        val dir = File(cacheDir, "camera").apply { mkdirs() }
        val f = File(dir, "invoice_" + System.currentTimeMillis() + ".jpg")
        val uri = FileProvider.getUriForFile(this, packageName + ".fileprovider", f)
        cameraUri = uri
        takePicture.launch(uri)
    }

    /** قراءة الصورة ثم تعبئة الصفوف كمسودة — المستخدم يراجع ويعدّل قبل التحليل. */
    private fun readImage(uri: android.net.Uri) {
        resultsHost.removeAllViews()
        val status = addCard(resultsHost, "بنقرا الصورة")
        val tv = TextView(this)
        tv.text = "بنستخرج النص من الصورة على الجهاز…"
        tv.textSize = fsBody
        status.addView(tv)

        ocr.recognizeText(this, uri) { outcome ->
            resultsHost.removeAllViews()
            outcome.fold(
                onSuccess = { text ->
                    val drafts = InvoiceLineParser.parseLines(text)
                    if (drafts.isEmpty()) {
                        val c = addCard(resultsHost, "مفيش أصناف واضحة في الصورة")
                        addParagraph(c, "الصورة مش واضحة أو الأصناف مكتوبة بطريقة مش مفهومة. " +
                            "اكتب الأصناف بنفسك — التطبيق مش بيخترع أرقام.", col(R.color.danger))
                        return@fold
                    }
                    rows.clear()
                    itemsHost.removeAllViews()
                    drafts.forEach { d ->
                        addRow()
                        val r = rows.last()
                        r.name.setText(d.name)
                        r.kind.setSelection(d.kind.ordinal)
                        r.karat.setSelection(when (d.karat) { 24 -> 0; 21 -> 1; else -> 2 })
                        d.grossGrams?.let { r.gross.setText(it.toPlainString()) }
                        d.stonesGrams?.let {
                            r.stonesKnown.isChecked = true
                            r.stones.setText(it.toPlainString())
                        }
                        d.gramPrice?.let { r.gramPrice.setText(it.toPlainString()) }
                        d.workmanshipTotal?.let { r.workmanship.setText(it.toPlainString()) }
                    }
                    val c = addCard(resultsHost, "راجع القراءة قبل التحليل")
                    addParagraph(c, "دي قراءة أولية من الصورة، مش أرقام مؤكدة. " +
                        "راجع كل وزن وعيار وسعر ومصنعية، وصحّح اللي ناقص، وبعدها اضغط «حلّل الفاتورة».", col(R.color.warn_text))
                    addParagraph(c, "السطور اللي اتقرأت: " + drafts.size, col(R.color.text_secondary))
                    drafts.filter { it.warnings.isNotEmpty() }.forEachIndexed { i, d ->
                        addParagraph(c, "• سطر " + (i + 1) + ": " + d.warnings.joinToString(" · "),
                            col(R.color.danger))
                    }
                    drafts.filter { it.missing.isNotEmpty() }.forEachIndexed { i, d ->
                        addParagraph(c, "• سطر " + (i + 1) + " ناقص فيه: " + d.missing.joinToString(" · "),
                            col(R.color.warn_text))
                    }
                },
                onFailure = { e ->
                    val c = addCard(resultsHost, "تعذّرت قراءة الصورة")
                    addParagraph(c, e.message ?: "خطأ غير معروف", col(R.color.danger))
                    addParagraph(c, "اكتب الأصناف بنفسك — مفيش أي رقم بيتخمّن.", col(R.color.text_secondary))
                }
            )
        }
    }

    /** نفس تفسير الأرقام اللي في OCR: `1,5` = ١٫٥ مش ١٥. */
    private fun num(e: EditText): BigDecimal? = com.mersad.gold.ocr.ArabicNumbers.value(e.text.toString())

    private fun addRow() {
        val r = Row()
        val card = addCard(itemsHost, "صنف " + (rows.size + 1))
        r.card = card

        r.name = EditText(this).apply { hint = "مثال: خاتم نصف جنيه" }
        card.addView(labeled("اسم الصنف (اختياري)", r.name))

        r.kind = Spinner(this).apply {
            adapter = ArrayAdapter(this@InvoiceAnalyzerActivity, android.R.layout.simple_spinner_dropdown_item,
                Kind.values().map { it.label })
        }
        card.addView(labeled("النوع", r.kind))

        r.karat = Spinner(this).apply {
            adapter = ArrayAdapter(this@InvoiceAnalyzerActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf("٢٤", "٢١", "١٨"))
        }
        card.addView(labeled("العيار", r.karat))

        r.gross = EditText(this).apply {
            hint = "مثال: 4.5"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        }
        card.addView(labeled("الوزن الإجمالي (جم)", r.gross))

        r.stonesKnown = CheckBox(this).apply { text = "الفاتورة مذكورة فيها الفصوص" }
        card.addView(r.stonesKnown)
        r.stones = EditText(this).apply {
            hint = "مثال: 0.2"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        }
        card.addView(labeled("وزن الفصوص (جم)", r.stones))

        val cached = PriceStore(this).load()
        val price21 = cached?.gold("21")
        r.gramPrice = EditText(this).apply {
            hint = "سعر الجرام في الفاتورة"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            if (price21 != null) setText(price21.toPlainString())
        }
        card.addView(labeled("سعر الجرام في الفاتورة (ج.م)", r.gramPrice))

        r.workmanship = EditText(this).apply {
            hint = "إجمالي المصنعية في الصنف (ج.م)"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        }
        card.addView(labeled("إجمالي المصنعية في الصنف (ج.م)", r.workmanship))

        r.discount = EditText(this).apply {
            hint = "خصم على الصنف (ج.م) — لو موجود"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        }
        card.addView(labeled("خصم على الصنف (ج.م) — لو موجود", r.discount))

        addButton(card, "حذف الصنف") {
            itemsHost.removeView(card)
            rows.remove(r)
        }
        rows.add(r)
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

    private fun karatOf(spinner: Spinner): Int = when (spinner.selectedItemPosition) {
        0 -> 24
        1 -> 21
        else -> 18
    }

    private fun analyze() {
        resultsHost.removeAllViews()
        val inputs = rows.map { r ->
            ItemInput(
                name = r.name.text.toString(),
                kind = Kind.values()[r.kind.selectedItemPosition],
                karat = karatOf(r.karat),
                grossGrams = num(r.gross),
                stonesKnown = r.stonesKnown.isChecked,
                stonesGrams = num(r.stones),
                gramPrice = num(r.gramPrice),
                workmanshipTotal = num(r.workmanship),
                discount = num(r.discount)
            )
        }
        if (inputs.isEmpty()) {
            addParagraph(resultsHost, "ضيف صنف واحد على الأقل.", col(R.color.danger))
            return
        }
        val result = InvoiceAnalyzer.analyze(this, inputs, num(statedTotal))

        // الحالة
        val statusCard = addCard(resultsHost, "حالة التحليل")
        val statusText = TextView(this)
        statusText.text = result.status.label
        statusText.textSize = 20f
        statusText.setTypeface(null, android.graphics.Typeface.BOLD)
        statusText.setTextColor(
            when (result.status) {
                Status.COMPLETE -> col(R.color.success)
                Status.PARTIAL -> col(R.color.warn_text)
                Status.NEEDS_REVIEW -> col(R.color.warn_text)
                Status.NOT_ANALYZABLE -> col(R.color.danger)
            }
        )
        statusCard.addView(statusText)
        if (result.status == Status.NOT_ANALYZABLE) {
            addParagraph(statusCard, "البيانات الأساسية ناقصة (وزن أو سعر جرام)، فمفيش حكم.", col(R.color.danger))
        }

        // كل صنف
        result.items.forEachIndexed { i, item ->
            val c = addCard(resultsHost, "صنف " + (i + 1) +
                (if (item.input.name.isBlank()) "" else " — " + item.input.name))
            addRow(c, "الوزن الصافي", item.netGrams?.let { show(it) + " جم" } ?: "—")
            if (item.input.stonesKnown) {
                addRow(c, "وزن الفصوص", item.input.stonesGrams?.let { show(it) + " جم" } ?: "—")
            }
            addRow(c, "قيمة الذهب", item.metalValue?.let { show(it) + " ج.م" } ?: "—")
            addRow(c, "المصنعية", item.workmanship?.let { show(it) + " ج.م" } ?: "—")
            addRow(c, "الدمغة", item.hallmark?.let { show(it) + " ج.م" } ?: "—")
            addRow(c, "الضريبة", item.vat?.let { show(it) + " ج.م" } ?: "—")
            if (item.discount.signum() != 0) {
                addRow(c, "الخصم", "− " + show(item.discount) + " ج.م")
            }
            addRow(c, "إجمالي الصنف", item.total?.let { show(it) + " ج.م" } ?: "—")

            addDivider(c)
            if (item.rangeMin != null && item.rangeMax != null) {
                addRow(c, "نطاق السوق المنشور", show(item.rangeMin) + "–" + show(item.rangeMax) + " ج/جم")
                item.rangeVerdict?.let { v ->
                    addRow(c, "المصنعية مقارنة بالنطاق", v.label,
                        if (v == InvoiceAnalyzer.RangeVerdict.IN_RANGE) col(R.color.success) else col(R.color.warn_text))
                }
                item.officialAverage?.let { avg ->
                    addParagraph(c, "متوسط محاسبي ضريبي: " + show(avg) + " ج/جم — " +
                        (item.officialAverageLabel ?: "مش مصنعية سوق"), col(R.color.text_hint))
                }
                addParagraph(c, "المقارنة استرشادية بنطاق منشور، ومش اتهام لأي محل.", col(R.color.text_secondary))
            } else if (item.referencePerGram != null && item.referenceTotal != null) {
                addRow(c, "المرجعية للجرام", show(item.referencePerGram) + " ج.م")
                addRow(c, "المرجعية للصنف", show(item.referenceTotal) + " ج.م")
                addRow(c, "الفرق", (item.referenceDiff?.let { show(it) } ?: "—") + " ج.م")
                addRow(c, "الفرق %", item.referenceDiffPercent?.let { show(it) + "%" } ?: "—")
                if (item.referencePeriod != null) {
                    addRow(c, "فترة المرجعية", item.referencePeriod)
                }
                addParagraph(c, "المرجعية أسعار بائع تجزئة معلنة وشاملة الدمغة — " +
                    "المقارنة استرشادية ومش إثبات مخالفة.", col(R.color.text_secondary))
            } else {
                addParagraph(c, "مفيش مرجعية مطابقة للعيار والنوع ده — مفيش مقارنة.", col(R.color.warn_text))
            }
            item.issues.forEach { issue ->
                val color = when (issue.severity) {
                    Severity.ERROR -> col(R.color.danger)
                    Severity.WARNING -> col(R.color.warn_text)
                    Severity.INFO -> col(R.color.text_secondary)
                }
                addParagraph(c, "• " + issue.message, color)
            }
        }

        // الإجمالي
        val tot = addCard(resultsHost, "إجمالي الفاتورة")
        addRow(tot, "قيمة الذهب", show(result.metalTotal) + " ج.م")
        addRow(tot, "المصنعية", show(result.workmanshipTotal) + " ج.م")
        addRow(tot, "الدمغة", show(result.hallmarkTotal) + " ج.م")
        addRow(tot, "الضريبة", show(result.vatTotal) + " ج.م")
        if (result.discountTotal.signum() != 0) addRow(tot, "الخصومات", "− " + show(result.discountTotal) + " ج.م")
        addRow(tot, "المطلوب دفعه", show(result.payable) + " ج.م")
        if (result.statedInvoiceTotal != null) {
            addRow(tot, "المكتوب في الفاتورة", show(result.statedInvoiceTotal) + " ج.م")
            addRow(tot, "الفرق", (result.differenceFromStated?.let { show(it) } ?: "—") + " ج.م")
        }
        result.issues.forEach { issue ->
            addParagraph(tot, "• " + issue.message,
                if (issue.severity == Severity.ERROR) col(R.color.danger) else col(R.color.warn_text))
        }
        addParagraph(resultsHost, "المصنعية والدمغة والضريبة بتتحسب على الأرقام اللي كتبتها، " +
            "والدمغة الرسمية ١.٥٠ ج/جم للمشغول و٠.٠٢ ج/جم للسبائك فوق ١٠٠ جم.", col(R.color.text_secondary))
    }
}
