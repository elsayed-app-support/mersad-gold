package com.mersad.gold.ui

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Toast
import com.mersad.gold.R
import com.mersad.gold.data.AppDatabase
import com.mersad.gold.data.AuditLogRepository
import com.mersad.gold.data.InvoiceRepository
import com.mersad.gold.data.PassportRepository
import com.mersad.gold.domain.CalcResult
import com.mersad.gold.domain.Completeness
import com.mersad.gold.domain.InvoiceDraft
import com.mersad.gold.domain.Karat
import com.mersad.gold.domain.MarketComparison
import org.json.JSONArray
import org.json.JSONObject

class ResultsActivity : BaseActivity() {

    private lateinit var container: LinearLayout
    private var saveButton: Button? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_container)
        container = findViewById(R.id.llContainer)

        val draft = Session.draft
        val result = Session.result
        if (draft == null || result == null) {
            addParagraph(container, "لا توجد نتائج لعرضها. ابدأ بتحليل فاتورة.")
            addButton(container, getString(com.mersad.gold.R.string.btn_back)) { finish() }
            return
        }

        addTitle(container, if (Session.beforeBuying) "تقرير عرض ما قبل الشراء" else getString(com.mersad.gold.R.string.results_title))
        if (Session.beforeBuying) {
            addParagraph(container, getString(com.mersad.gold.R.string.before_note), Color.parseColor("#8D6E00"))
        }

        renderSummary(draft, result)
        renderCost(result)
        renderWorkmanship(result)
        renderMarket(Session.comparison)
        renderVerdict(draft, result)

        if (!Session.beforeBuying) {
            saveButton = addButton(container, getString(com.mersad.gold.R.string.btn_save_passport)) { savePassport() }
        }
        addButton(container, getString(com.mersad.gold.R.string.btn_share)) { share() }
        addButton(container, getString(com.mersad.gold.R.string.btn_back)) { finish() }
    }

    private fun renderSummary(draft: InvoiceDraft, result: CalcResult) {
        addSection(container, getString(com.mersad.gold.R.string.sec_summary))
        addRow(container, "المحل/التاجر", draft.merchantName.ifBlank { "غير محدد" })
        addRow(container, "رقم الفاتورة", draft.invoiceNumber.ifBlank { "غير مذكور" })
        addRow(container, "تاريخ ووقت المعاملة", dt(draft.issuedAt))
        addRow(container, "نوع المشغولات", draft.workType.ifBlank { "غير محدد" })
        addRow(container, "الوزن الصافي الإجمالي", grams(result.netGoldWeightTotal))
        val karats = draft.items.mapNotNull { it.karat }.distinct()
        addRow(
            container, "العيار",
            if (karats.isEmpty()) "غير محدد" else karats.joinToString(" / ") { Karat.label(it) }
        )
        val ref = draft.reference
        if (ref == null) {
            addRow(container, "سعر الذهب المرجعي", "غير متاح", Color.parseColor("#B3261E"))
        } else {
            addRow(container, "سعر الجرام المرجعي", money(ref.pricePerGram) + " (" + Karat.label(ref.karat) + ")")
            addRow(container, "وقت لقطة السعر", dt(ref.dateTime))
            addRow(container, "مصدر السعر", ref.source.ifBlank { "غير مذكور" })
            addRow(container, "آخر تحديث للمصدر", dt(ref.sourceUpdatedAt))
            addRow(container, "موثوقية السعر", ref.reliability.arabic)
            if (ref.notes.isNotBlank()) addRow(container, "ملاحظات السعر", ref.notes)
            draft.referenceConvertedFromKarat?.let {
                addRow(container, "تحويل بين الأعيرة", "محوّل من " + Karat.label(it) + " بنسبة النقاء", Color.parseColor("#8D6E00"))
            }
        }
        draft.offeredGramPrice?.let { addRow(container, "سعر الجرام المعروض من التاجر", money(it)) }
        addRow(container, "إجمالي الفاتورة", money(result.totalCost))
        Session.referenceNote?.let { addParagraph(container, it, Color.parseColor("#8D6E00")) }
    }

    private fun renderCost(result: CalcResult) {
        addSection(container, getString(com.mersad.gold.R.string.sec_cost))
        if (result.breakdown.isEmpty()) {
            addParagraph(container, "لا توجد بنود مالية كافية للعرض.")
        } else {
            result.breakdown.forEach { addRow(container, it.label, money(it.amount)) }
        }
        addDivider(container)
        addParagraph(container, "إجمالي تكلفة الشراء لكل جرام شاملًا المصنعية والرسوم: " + money(result.totalCostPerGram))
        if (result.costLines.isNotEmpty()) {
            result.costLines.forEach { addRow(container, it.label, money(it.amount)) }
        }
    }

    private fun renderWorkmanship(result: CalcResult) {
        addSection(container, getString(com.mersad.gold.R.string.sec_workmanship))
        addRow(container, "المصنعية الإجمالية المستنتجة", money(result.inferredWorkmanship))
        addRow(container, "المصنعية لكل جرام", money(result.workmanshipPerGram))
        addRow(container, "نسبة المصنعية إلى قيمة الذهب", pctText(result.workmanshipRatioToGold))
        addRow(container, "نسبة المصنعية إلى إجمالي الفاتورة", pctText(result.workmanshipRatioToInvoice))
        addRow(
            container, "المصنعية المعلنة في الفاتورة",
            if (result.declaredWorkmanship == null) "غير معلنة في الفاتورة" else money(result.declaredWorkmanship)
        )
        if (result.declaredWorkmanshipPerGram != null) {
            addRow(container, "المصنعية المعلنة لكل جرام", money(result.declaredWorkmanshipPerGram))
        }
        if (result.differenceDeclaredVsInferred != null) {
            addRow(container, "الفرق بين المعلنة والمستنتجة", money(result.differenceDeclaredVsInferred))
        }
        addParagraph(container, "التصنيف: " + result.inferredLabel, Color.parseColor("#8B6508"))
        addRow(
            container, "درجة دقة الاستنتاج",
            if (result.definitive) "نتيجة قاطعة على البيانات المسجلة" else "تقديرية — لا تُعامل كمصنعية مؤكدة",
            if (result.definitive) Color.parseColor("#1B5E20") else Color.parseColor("#8D6E00")
        )
    }

    private fun renderMarket(c: MarketComparison?) {
        addSection(container, getString(com.mersad.gold.R.string.sec_market))
        if (c == null || !c.available) {
            addParagraph(container, "لا تتوفر عينات مقارنة كافية", Color.parseColor("#8D6E00"))
            c?.notes?.forEach { addParagraph(container, "• " + it) }
            addParagraph(container, "عدد العينات المتاحة: " + (c?.sampleCount ?: 0) + " (الحد الأدنى ٥ عينات من معاملاتك المعتمدة على الجهاز).")
            return
        }
        addRow(container, "المصنعية في الفاتورة (لكل جرام)", money(c.invoiceWorkmanshipPerGram))
        addRow(container, "متوسط العينات المماثلة", money(c.average))
        addRow(container, "أقل قيمة مرصودة", money(c.min))
        addRow(container, "أعلى قيمة مرصودة", money(c.max))
        addRow(container, "عدد العينات", c.sampleCount.toString())
        addRow(container, "المنطقة", c.region.ifBlank { "كل المناطق المسجلة" })
        addRow(container, "تاريخ آخر تحديث للبيانات", c.lastUpdated?.toString() ?: "غير محدد")
        addRow(container, "الفارق عن المتوسط", money(c.differenceFromAverage) + " (" + pctText(c.differencePercent) + ")")
        addParagraph(container, c.verdict, Color.parseColor("#1C1B1F"))
        c.notes.forEach { addParagraph(container, "• " + it) }
    }

    private fun renderVerdict(draft: InvoiceDraft, result: CalcResult) {
        addSection(container, getString(com.mersad.gold.R.string.sec_verdict))
        addParagraph(container, "الحالة: " + result.completeness.arabic, Color.parseColor("#1C1B1F"))
        if (result.issues.isEmpty()) {
            addParagraph(container, "لا توجد ملاحظات على البيانات المسجلة.")
        } else {
            result.issues.forEach { addParagraph(container, "• " + it.message) }
        }
        if (result.completeness == Completeness.INSUFFICIENT_DATA) {
            addParagraph(container, "لن تُصدر نتيجة قطعية قبل استكمال البيانات الناقصة أعلاه.", Color.parseColor("#B3261E"))
        }
        addParagraph(
            container,
            "السعر المرجعي يُستخدم للمقارنة والتحليل فقط، ولا يثبت وحده السعر الذي نفّذ به التاجر المعاملة.",
            Color.parseColor("#4A4A4A")
        )
    }

    private fun savePassport() {
        val draft = Session.draft ?: return
        val result = Session.result ?: return
        if (Session.savedPassportId != null) {
            toast("جواز الصفقة محفوظ بالفعل.")
            return
        }
        val db = AppDatabase.get(this)
        val invoices = InvoiceRepository(db)
        val passports = PassportRepository(db)
        val audit = AuditLogRepository(db)

        val invoiceId = invoices.insertInvoice(draft, Session.imagePath, Session.rawText, Session.fields, result.completeness)
        val calcId = passports.saveCalculation(invoiceId, draft.reference?.id, result)
        val cmpId = Session.comparison?.let { passports.saveComparison(invoiceId, calcId, it) }

        val corrections = JSONArray()
        Session.fields.forEach { f ->
            corrections.put(
                JSONObject()
                    .put("field", f.key)
                    .put("extracted", f.value)
                    .put("confidence", f.confidence)
                    .put("needs_review", f.needsReview)
            )
        }
        val payload = JSONObject()
            .put("merchant", draft.merchantName)
            .put("invoice_number", draft.invoiceNumber)
            .put("issued_at", draft.issuedAt?.toString() ?: "")
            .put("work_type", draft.workType)
            .put("region", draft.region)
            .put("design_complexity", draft.designComplexity)
            .put("items", JSONArray().apply {
                draft.items.forEach { it ->
                    put(
                        JSONObject()
                            .put("description", it.description)
                            .put("karat", it.karat ?: 0)
                            .put("gross_weight", it.grossWeight?.toPlainString() ?: "")
                            .put("stone_weight", it.stoneWeight?.toPlainString() ?: "")
                            .put("net_weight", it.resolvedNetWeight()?.toPlainString() ?: "")
                    )
                }
            })
            .put("reference_price", draft.reference?.pricePerGram?.toPlainString() ?: "")
            .put("reference_karat", draft.reference?.karat ?: 0)
            .put("reference_source", draft.reference?.source ?: "")
            .put("reference_time", draft.reference?.dateTime?.toString() ?: "")
            .put("reference_reliability", draft.reference?.reliability?.name ?: "")
            .put("gold_value", result.goldValue?.toPlainString() ?: "")
            .put("declared_workmanship", result.declaredWorkmanship?.toPlainString() ?: "")
            .put("inferred_workmanship", result.inferredWorkmanship?.toPlainString() ?: "")
            .put("workmanship_per_gram", result.workmanshipPerGram?.toPlainString() ?: "")
            .put("total_cost", result.totalCost?.toPlainString() ?: "")
            .put("completeness", result.completeness.name)
            .put("definitive", result.definitive)
            .put("market_average", Session.comparison?.average?.toPlainString() ?: "")
            .put("market_samples", Session.comparison?.sampleCount ?: 0)
            .put("market_verdict", Session.comparison?.verdict ?: "")
            .put("analyzed_at", java.time.LocalDateTime.now().toString())

        val passportId = passports.createPassport(invoiceId, calcId, cmpId, result.completeness, payload.toString(2), corrections.toString())
        audit.log("passport", passportId.toString(), "CREATE", "إنشاء جواز صفقة للفاتورة " + invoiceId)
        Session.savedInvoiceId = invoiceId
        Session.savedPassportId = passportId
        toast("تم حفظ جواز الصفقة على الجهاز")
        saveButton?.text = "جواز الصفقة محفوظ"
        saveButton?.isEnabled = false
    }

    private fun share() {
        val draft = Session.draft ?: return
        val result = Session.result ?: return
        val sb = StringBuilder()
        sb.appendLine("مرصد الذهب — ملخص تحليل")
        sb.appendLine("المحل: " + draft.merchantName.ifBlank { "غير محدد" })
        sb.appendLine("التاريخ: " + dt(draft.issuedAt))
        sb.appendLine("الوزن الصافي: " + grams(result.netGoldWeightTotal))
        sb.appendLine("قيمة الذهب: " + money(result.goldValue))
        sb.appendLine("المصنعية المستنتجة: " + money(result.inferredWorkmanship))
        sb.appendLine("المصنعية لكل جرام: " + money(result.workmanshipPerGram))
        sb.appendLine("نسبة المصنعية إلى قيمة الذهب: " + pctText(result.workmanshipRatioToGold))
        sb.appendLine("إجمالي الفاتورة: " + money(result.totalCost))
        sb.appendLine("الحالة: " + result.completeness.arabic)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, sb.toString())
        }
        startActivity(Intent.createChooser(intent, "مشاركة الملخص"))
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }
}
