package com.mersad.gold.ui

import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.mersad.gold.R
import com.mersad.gold.analyzer.InvoiceAnalyzer
import com.mersad.gold.data.AppDatabase
import com.mersad.gold.data.InvoiceAnalysisRepository
import com.mersad.gold.domain.DealPassportBuilder
import com.mersad.gold.domain.PassportMeta
import com.mersad.gold.ocr.ArabicNumbers
import org.json.JSONObject
import java.math.BigDecimal
import java.time.LocalDateTime

/**
 * «قبل الشراء»: تقييم عرض التاجر **قبل** الدفع.
 *
 * مبني على نفس محرّك المحلل الجديد (`InvoiceAnalyzer`) — نفس القواعد، نفس التحقق، ونفس جواز الصفقة.
 * مش نسخة من الشاشة القديمة: القديمة كانت بتمر على `GoldCalculator` + `MarketComparisonEngine`
 * + `ResultsActivity`، ودي مسار مختلف تمامًا.
 *
 * H1: سعر الجرام هنا **خام، من غير مصنعية** — لأن المصنعية المستخدم بيدخلها بنفسه في خانتها.
 */
class BeforeBuyingActivity : BaseActivity() {

    private lateinit var body: LinearLayout
    private lateinit var results: LinearLayout

    private var karat = 21
    private var karatButtons: List<Button> = emptyList()
    private lateinit var netField: EditText
    private lateinit var offeredField: EditText
    private lateinit var workmanshipPerGramField: EditText
    private lateinit var workmanshipField: EditText
    private lateinit var hallmarkField: EditText
    private lateinit var vatField: EditText
    private lateinit var discountField: EditText
    private lateinit var statedTotalField: EditText
    private lateinit var itemNameField: EditText
    private lateinit var merchantField: EditText

    private var lastSnapshot: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        body = scrollRoot()
        addTitle(body, "قبل الشراء")
        addParagraph(body, "قيّم عرض التاجر قبل ما تدفع: التطبيق يحسب بنفسه ويقارن بالإجمالي المطلوب منك، ويقولك الفرق.", col(R.color.text_secondary))

        val c = addCard(body, "العرض")
        addRow(c, "العيار", "")
        val karatRow = LinearLayout(this)
        karatRow.orientation = LinearLayout.HORIZONTAL
        karatButtons = listOf(24, 21, 18).map { k ->
            Button(this).apply {
                text = k.toString()
                isAllCaps = false
                textSize = 16f
                setOnClickListener {
                    karat = k
                    paintKarat()
                    evaluate()
                }
                karatRow.addView(this, LinearLayout.LayoutParams(0, dp(44), 1f))
            }
        }
        c.addView(karatRow)
        paintKarat()

        // H1: السعر المعروض خام — مكتوب صريح عشان محدش يحسبه بالغلط شامل المصنعية.
        netField = field(c, "الوزن الصافي بالجرام (الوزن اللي هتدفعه فعلًا)")
        offeredField = field(c, "سعر الجرام المعروض (خام — من غير مصنعية)")
        addParagraph(c, "سعر الجرام هنا خام: المصنعية بتتكتب في خانتها لوحدها تحت، ومش داخلة في الرقم ده.", col(R.color.warn_text))
        workmanshipPerGramField = field(c, "المصنعية للجرام (ج/جم — اختياري)")
        workmanshipField = field(c, "أو إجمالي المصنعية المطلوبة في القطعة (ج.م — اختياري)")
        hallmarkField = field(c, "الدمغة لو التاجر فصلها (ج.م — اختياري)")
        vatField = field(c, "الضريبة لو التاجر فصلها (ج.م — اختياري)")
        discountField = field(c, "خصم (ج.م — اختياري)")
        statedTotalField = field(c, "الإجمالي اللي التاجر بيطلبه منك (اختياري — للمقارنة)")
        itemNameField = field(c, "اسم الصنف (خاتم · سبيكة · جنيه …) — لمقارنة المصنعية بجدول BTC")
        merchantField = field(c, "اسم المحل (اختياري — بيتسجل في الجواز)")

        addButton(body, "قيّم العرض", primary = true) { evaluate() }

        results = LinearLayout(this)
        results.orientation = LinearLayout.VERTICAL
        body.addView(results)

        addButton(body, getString(R.string.btn_back)) { finish() }
    }

    private fun paintKarat() {
        karatButtons.forEach {
            styleChoice(it, it.text.toString().toIntOrNull() == karat)
        }
    }

    private fun field(parent: LinearLayout, hint: String): EditText {
        val t = TextView(this)
        t.text = hint
        t.textSize = fsSmall
        t.setTextColor(col(R.color.text_secondary))
        parent.addView(t)
        val et = EditText(this)
        et.inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
        et.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) { lastSnapshot = null }
        })
        parent.addView(et)
        return et
    }

    private fun num(e: EditText): BigDecimal? = ArabicNumbers.value(e.text.toString())

    private fun item(): InvoiceAnalyzer.ItemInput = InvoiceAnalyzer.ItemInput(
        // المرجعية بتتطابق باسم **الصنف**؛ اسم المحل مالوش علاقة بجدول BTC.
        name = itemNameField.text.toString().trim(),
        kind = InvoiceAnalyzer.Kind.WORKED,
        karat = karat,
        grossGrams = num(netField),
        // المستخدم بيدخل الوزن الصافي المعروض؛ مفيش فصوص في عرض الشراء ده.
        stonesKnown = true,
        stonesGrams = BigDecimal.ZERO,
        gramPrice = num(offeredField),
        // المصنعية: لو كتبها بالجرام بنحوّلها لإجمالي، وإلا نستخدم الإجمالي زي ما هو.
        workmanshipTotal = num(workmanshipPerGramField)?.let { per ->
            num(netField)?.let { g -> per.multiply(g).setScale(2, java.math.RoundingMode.HALF_UP) } ?: per
        } ?: num(workmanshipField),
        hallmarkStated = num(hallmarkField),
        vatStated = num(vatField),
        discount = num(discountField)
    )

    private fun evaluate() {
        results.removeAllViews()
        lastSnapshot = null
        val net = num(netField)
        val offered = num(offeredField)
        if (net == null || net.signum() <= 0) {
            addParagraph(results, "اكتب الوزن الصافي الأول.", col(R.color.danger))
            return
        }
        if (offered == null || offered.signum() <= 0) {
            addParagraph(results, "اكتب سعر الجرام المعروض (خام، من غير مصنعية).", col(R.color.danger))
            return
        }

        val stated = num(statedTotalField)
        val result = InvoiceAnalyzer.analyze(this, listOf(item()), stated, InvoiceAnalyzer.Mode.BUY)
        val it0 = result.items.firstOrNull()

        val card = addCard(results, "نتيجة التقييم — " + result.status.label)
        addRow(card, "سعر الجرام المعروض (خام)", money(offered))
        addRow(card, "قيمة الذهب", it0?.metalValue?.let { money(it) } ?: "—")
        addRow(card, "المصنعية", it0?.workmanship?.let { money(it) } ?: "—")
        addRow(card, "الدمغة", it0?.hallmark?.let { money(it) } ?: "—")
        addRow(card, "الضريبة", it0?.vat?.let { money(it) } ?: "—")
        if ((it0?.discount ?: BigDecimal.ZERO).signum() > 0) {
            addRow(card, "الخصم", money(it0?.discount))
        }
        addRow(card, "الإجمالي المحسوب", it0?.total?.let { money(it) } ?: "غير متاح — بيانات ناقصة")

        // المقارنة بالـ٥٪ — نفس الرندر الموحّد في كل الشاشات.
        if (it0 != null) {
            val wmPerGram = num(workmanshipPerGramField) ?: perGramOf(it0.workmanship, net)
            addWorkmanshipReference(card, offered, wmPerGram, net)
        }

        if (stated != null && it0?.total != null) {
            val diff = stated.subtract(it0.total)
            // سطر كامل بدل صف بعمودين: النص طويل، وكان بيكسر العنوان حرف حرف.
            addDiffLine(
                card,
                diffSentence("المطلوب من التاجر", "المحسوب", diff),
                money(diff.abs()),
                when {
                    diff.signum() == 0 -> col(R.color.text_primary)
                    diff.signum() > 0 -> col(R.color.state_danger)
                    else -> col(R.color.state_ok)
                })
        }

        it0?.let { item0 ->
            if (item0.rangeMin != null && item0.rangeMax != null) {
                addDivider(card)
                addRow(card, "نطاق السوق المنشور للمصنعية", show(item0.rangeMin) + "–" + show(item0.rangeMax) + " ج/جم")
                item0.rangeVerdict?.let { v ->
                    addRow(card, "المصنعية مقارنة بالنطاق", v.label,
                        if (v == InvoiceAnalyzer.RangeVerdict.IN_RANGE) col(R.color.success) else col(R.color.warn_text))
                }
            } else if (itemNameField.text.toString().isBlank()) {
                addDivider(card)
                addParagraph(card,
                    "مفيش مرجعية للمصنعية: اكتب اسم الصنف فوق (خاتم · سبيكة · جنيه) عشان نقارن بجدول BTC. " +
                        "من غير الاسم مفيش مقارنة — مش بنقارن بأقرب وزن عشوائي.",
                    col(R.color.text_hint))
            } else if (item0.referencePerGram != null) {
                addDivider(card)
                // الرقم ده مرجعية **مصنعية** من جدول BTC، مش سعر جرام الذهب — والاسم القديم كان بيوهم.
                addRow(card, "مرجعية المصنعية للجرام (BTC)", show(item0.referencePerGram) + " ج/جم")
                val refTotal = item0.referenceTotal
                if (refTotal != null && item0.workmanship != null) {
                    val diff = item0.workmanship - refTotal
                    addParagraph(card,
                        diffSentence(
                            "المصنعية المطلوبة (" + money(item0.workmanship) + ")",
                            "مرجعية المصنعية (" + money(refTotal) + ")",
                            diff
                        ) + " — " + show(item0.referencePerGram) + " × " +
                            (item0.netGrams?.stripTrailingZeros()?.toPlainString() ?: "—") + " جم",
                        if (diff.abs() <= BigDecimal("50")) col(R.color.success) else col(R.color.warn_text))
                }
            }
        }

        val issues = (it0?.issues ?: emptyList())
        if (issues.isNotEmpty()) {
            addDivider(card)
            issues.forEach { issue ->
                addParagraph(card, "• " + issue.message,
                    if (issue.severity == InvoiceAnalyzer.Severity.ERROR) col(R.color.danger) else col(R.color.warn_text))
            }
        }

        lastSnapshot = snapshotOf(result)
        addButton(results, "اعتماد وحفظ جواز الصفقة", primary = true) { save(lastSnapshot) }
    }

    private fun snapshotOf(result: InvoiceAnalyzer.InvoiceResult): String {
        val issuedAt = LocalDateTime.now().toString().replace('T', ' ').take(16)
        val passport = DealPassportBuilder.build(
            InvoiceAnalyzer.Mode.BUY, result,
            PassportMeta(merchantName = merchantField.text.toString().trim(), appVersion = versionName()), issuedAt
        )
        return JSONObject().apply {
            put("schema", "mersad-analysis-snapshot/v2")
            put("passport", passport.serialize())
            put("mode", "BUY")
            put("screen", "before-buying")
            put("inputs", JSONObject().apply {
                put("karat", karat)
                put("netGrams", num(netField)?.toPlainString() ?: JSONObject.NULL)
                put("offeredGramPrice", num(offeredField)?.toPlainString() ?: JSONObject.NULL)
                put("workmanship", num(workmanshipField)?.toPlainString() ?: JSONObject.NULL)
                put("hallmark", num(hallmarkField)?.toPlainString() ?: JSONObject.NULL)
                put("vat", num(vatField)?.toPlainString() ?: JSONObject.NULL)
                put("discount", num(discountField)?.toPlainString() ?: JSONObject.NULL)
                put("statedTotal", num(statedTotalField)?.toPlainString() ?: JSONObject.NULL)
            })
            // نفس شكل لقطات المحلل: save() بيقرا الإجمالي من هنا.
            put("result", JSONObject().apply {
                put("payable", result.payable.toPlainString())
                put("status", result.status.name)
            })
            put("priceSnapshotNote", "القيم المسجلة لقطة ثابتة وقت التقييم؛ لا يعاد حسابها عند تحديث الأسعار.")
        }.toString()
    }

    private fun save(snapshot: String?) {
        if (snapshot.isNullOrBlank()) {
            toastMsg("قيّم العرض الأول قبل الحفظ.")
            return
        }
        try {
            val repo = InvoiceAnalysisRepository(AppDatabase.get(this))
            repo.findBySnapshot(snapshot)?.let { existing ->
                addButton(results, "عرض جواز الصفقة") { openPassport(existing) }
                toastMsg("اللقطة دي محفوظة بالفعل في جواز رقم " + existing)
                return
            }
            val result = JSONObject(snapshot).getJSONObject("result")
            val total = if (result.isNull("payable")) null else result.optString("payable").takeIf { it.isNotBlank() }
            val id = repo.save("BUY", "COMPLETE", total, snapshot)
            toastMsg("اتحفظ في جواز الصفقة")
            addButton(results, "عرض جواز الصفقة") { openPassport(id) }
        } catch (e: Exception) {
            addParagraph(results, "ماحصلش الحفظ: " + (e.message ?: "خطأ غير معروف"), col(R.color.danger))
        }
    }

    private fun openPassport(recordId: Long) {
        startActivity(android.content.Intent(this, DealPassportActivity::class.java).putExtra("recordId", recordId))
    }

    private fun versionName(): String = runCatching {
        packageManager.getPackageInfo(packageName, 0).versionName ?: ""
    }.getOrDefault("")
}
