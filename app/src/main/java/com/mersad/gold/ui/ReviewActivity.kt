package com.mersad.gold.ui

import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.mersad.gold.R
import com.mersad.gold.domain.ParseResult
import com.mersad.gold.domain.ReviewFields
import com.mersad.gold.ocr.InvoiceLineParser
import com.mersad.gold.ocr.OcrEngine
import com.mersad.gold.ocr.TesseractOcrEngine
import com.mersad.gold.prices.PriceStore

/**
 * شاشة المراجعة (المرحلة ٣): كل حقل مقروء من الصورة، قابل للتعديل، واللي مش مقروء «—».
 *
 * القراءة بنفس المحرك اللي المحلل بيستخدمه ([TesseractOcrEngine] — tess-two على الجهاز)،
 * ومفيش أي شبكة ولا رقم محسوب: اللي مش في الصورة بيفضل «—» لحد ما المستخدم يكتبه.
 *
 * التسليم للمحلل بيتم بمسودة بنفس صيغة `invoice_draft` اللي [InvoiceEntryActivity] بيقراها،
 * فالمحلل نفسه ما اتغيّرش ولا سطر.
 */
class ReviewActivity : BaseActivity() {

    private lateinit var fieldsHost: LinearLayout
    private lateinit var statusCard: LinearLayout
    private val states = LinkedHashMap<String, ReviewFields.FieldState>()
    private var rawText: String = ""
    private var parsedItems: List<InvoiceLineParser.DraftItem> = emptyList()
    private val ocr: OcrEngine = TesseractOcrEngine()
    private var reading = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val body = scrollRoot()
        addTitle(body, "راجع الأرقام")
        addParagraph(body, "دي قراءة أولية من الصورة، مش أرقام مؤكدة. عدّل اللي محتاج تعديل، واللي مش مقروء سايبه «—».")

        statusCard = addCard(body, "حالة القراءة")
        fieldsHost = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(fieldsHost, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        val uri = intent.getStringExtra(CaptureActivity.EXTRA_IMAGE_URI)?.let { runCatching { Uri.parse(it) }.getOrNull() }
        ReviewFields.merge(null).forEach { states[it.spec.key] = it }
        renderFields()

        if (uri != null) {
            readImage(uri)
        } else {
            statusCard.removeAllViews()
            addParagraph(statusCard, "مفيش صورة — اكتب الأرقام من الفاتورة باللوحة. اللي مش هتكتبه هيفضل «—».",
                col(R.color.text_secondary))
        }

        addButton(body, "كمّل في المحلل", primary = true) { handOff() }
        addButton(body, "صورة تانية") { finish() }
    }

    // ---------------- القراءة ----------------

    private fun readImage(uri: Uri) {
        if (reading) return
        reading = true
        statusCard.removeAllViews()
        addParagraph(statusCard, getString(R.string.capture_reading), col(R.color.text_secondary))

        ocr.recognize(this, uri) { outcome ->
            reading = false
            statusCard.removeAllViews()
            outcome.fold(
                onSuccess = { result: ParseResult ->
                    rawText = result.rawText
                    parsedItems = runCatching { InvoiceLineParser.parseLines(result.rawText) }
                        .getOrDefault(emptyList())
                    ReviewFields.merge(result).forEach { states[it.spec.key] = it }
                    val missing = ReviewFields.missingCount(states.values.toList())
                    addParagraph(
                        statusCard,
                        "قُرئ " + (states.size - missing) + " من " + states.size + " حقل. " +
                            "الباقي «—» ومحتاج كتابة.",
                        col(if (missing == 0) R.color.text_secondary else R.color.warn_text)
                    )
                    result.warnings.forEach { w ->
                        addParagraph(statusCard, "• " + w, col(R.color.danger))
                    }
                    renderFields()
                    addRawText(result.rawText)
                },
                onFailure = { error: Throwable ->
                    addParagraph(
                        statusCard,
                        "تعذّرت قراءة الصورة: " + (error.message ?: "خطأ غير معروف"),
                        col(R.color.danger)
                    )
                    addParagraph(
                        statusCard,
                        "اكتب الأرقام من الفاتورة باللوحة — مفيش أي رقم بيتخمّن.",
                        col(R.color.text_secondary)
                    )
                    renderFields()
                }
            )
        }
    }

    private fun addRawText(text: String) {
        if (text.isBlank()) return
        val card = addCard(fieldsHost, "النص اللي اتقرا من الصورة")
        val tv = TextView(this).apply {
            this.text = text.trim()
            textSize = 11.5f
            setTextColor(col(R.color.text_tertiary))
            setPadding(0, dp(4), 0, dp(4))
        }
        card.addView(tv)
    }

    // ---------------- الحقول ----------------

    private fun renderFields() {
        fieldsHost.removeAllViews()
        val card = addCard(fieldsHost, getString(R.string.review_fields_title))
        addParagraph(card, getString(R.string.review_fields_hint), col(R.color.text_secondary))

        states.values.forEach { state ->
            card.addView(rowView(state))
        }
    }

    private fun rowView(state: ReviewFields.FieldState): ViewGroup {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(11), 0, dp(11))
            isClickable = true
            setOnClickListener { edit(state) }
        }
        val label = TextView(this).apply {
            text = state.spec.label
            textSize = fsRowLabel
            setTextColor(col(R.color.text_secondary))
        }
        row.addView(label, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val value = TextView(this).apply {
            text = state.display
            textSize = fsRowValue
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.END
            setTextColor(
                when {
                    state.isMissing -> col(R.color.text_disabled)
                    state.needsReview -> col(R.color.warn_text)
                    else -> col(R.color.text_primary)
                }
            )
        }
        row.addView(value)
        return row
    }

    private fun edit(state: ReviewFields.FieldState) {
        val current = state.value.orEmpty()
        if (state.spec.kind == ReviewFields.Kind.NUMBER) {
            KeypadDialog.show(this, state.spec.label, current) { entered ->
                applyValue(state.spec.key, entered)
            }
        } else {
            KeypadDialog.showText(this, state.spec.label, current) { entered ->
                applyValue(state.spec.key, entered)
            }
        }
    }

    /** تعديل قيمة حقل — بيستخدمه الزرار، وبيستخدمه الاختبار كذلك. */
    fun applyValue(key: String, entered: String) {
        val spec = ReviewFields.spec(key) ?: return
        val clean = entered.trim()
        states[key] = ReviewFields.FieldState(
            spec = spec,
            value = clean.takeIf { it.isNotEmpty() },
            confidence = 1.0,
            rawLine = states[key]?.rawLine.orEmpty()
        )
        renderFields()
    }

    // ---------------- التسليم ----------------

    private fun handOff() {
        val draft = ReviewFields.draftJson(states.values.toList(), parsedItems)
        PriceStore(this).putString("invoice_draft", draft)
        toastMsg("البيانات اتسلّمت للمحلل")
        startActivity(Intent(this, InvoiceEntryActivity::class.java))
    }
}
