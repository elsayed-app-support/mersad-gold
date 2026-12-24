package com.mersad.gold.ui

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.Toast
import com.mersad.gold.R
import com.mersad.gold.data.AppDatabase
import com.mersad.gold.data.PassportRepository
import com.mersad.gold.data.ReferencePriceRepository
import com.mersad.gold.domain.Adjustment
import com.mersad.gold.domain.AdjustmentType
import com.mersad.gold.domain.GoldCalculator
import com.mersad.gold.domain.InvoiceDraft
import com.mersad.gold.domain.InvoiceItem
import com.mersad.gold.domain.Karat
import com.mersad.gold.domain.M
import com.mersad.gold.domain.money
import com.mersad.gold.domain.MarketComparisonEngine
import com.mersad.gold.domain.ReferencePriceResolver
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalDateTime

class BeforeBuyingActivity : BaseActivity() {

    private val db by lazy { AppDatabase.get(this) }
    private val refRepo by lazy { ReferencePriceRepository(db) }
    private val passports by lazy { PassportRepository(db) }
    private lateinit var container: LinearLayout
    private lateinit var karatSpinner: Spinner

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_container)
        container = findViewById(R.id.llContainer)

        addTitle(container, getString(R.string.before_title))
        addParagraph(container, getString(R.string.before_note), Color.parseColor("#8D6E00"))

        addSection(container, "بيانات عرض التاجر")
        karatSpinner = Spinner(this)
        karatSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, Karat.values().map { it.arabic })
        addParagraph(container, "العيار")
        container.addView(karatSpinner)

        val etNet = field("الوزن الصافي (جم)", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        val etOffered = field(getString(R.string.before_hint_gram_price), InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        val etWm = field("المصنعية المعلنة إجمالًا (اختياري)", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        val etStamp = field(getString(R.string.hint_stamp), InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        val etTax = field(getString(R.string.hint_tax), InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        val etFees = field(getString(R.string.hint_fees), InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        val etDiscount = field(getString(R.string.hint_discount), InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        val etTotal = field(getString(R.string.before_hint_total), InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        val etWorkType = field(getString(R.string.hint_work_type), InputType.TYPE_CLASS_TEXT)
        val etRegion = field(getString(R.string.hint_region), InputType.TYPE_CLASS_TEXT)
        val etComplexity = field(getString(R.string.hint_complexity), InputType.TYPE_CLASS_TEXT)

        addButton(container, getString(R.string.before_evaluate)) {
            evaluate(
                karat = Karat.values()[karatSpinner.selectedItemPosition].value,
                net = bd(etNet.text.toString()),
                offered = bd(etOffered.text.toString()),
                wm = bd(etWm.text.toString()),
                stamp = bd(etStamp.text.toString()),
                tax = bd(etTax.text.toString()),
                fees = bd(etFees.text.toString()),
                discount = bd(etDiscount.text.toString()),
                total = bd(etTotal.text.toString()),
                workType = etWorkType.text.toString().trim(),
                region = etRegion.text.toString().trim(),
                complexity = etComplexity.text.toString().trim()
            )
        }
        addButton(container, getString(R.string.btn_back)) { finish() }
    }

    private fun field(hint: String, type: Int): EditText {
        val et = EditText(this)
        et.hint = hint
        et.inputType = type
        container.addView(et)
        return et
    }

    private fun bd(v: String?): BigDecimal? {
        val t = v?.trim()
        if (t.isNullOrEmpty()) return null
        return runCatching { t.replace(",", "").toBigDecimal() }.getOrNull()
    }

    private fun evaluate(
        karat: Int, net: BigDecimal?, offered: BigDecimal?, wm: BigDecimal?,
        stamp: BigDecimal?, tax: BigDecimal?, fees: BigDecimal?, discount: BigDecimal?,
        total: BigDecimal?, workType: String, region: String, complexity: String
    ) {
        if (net == null || net <= M.ZERO) {
            toast("أدخل الوزن الصافي")
            return
        }
        if (total == null || total <= M.ZERO) {
            toast(getString(R.string.msg_need_total))
            return
        }
        val now = LocalDateTime.now()
        val res = ReferencePriceResolver.resolve(refRepo.listAll(), karat, now, maxAgeHours = 48)

        val adjustments = mutableListOf<Adjustment>()
        stamp?.let { if (it > M.ZERO) adjustments += Adjustment(AdjustmentType.STAMP, amount = it) }
        tax?.let { if (it > M.ZERO) adjustments += Adjustment(AdjustmentType.TAX, amount = it) }
        fees?.let { if (it > M.ZERO) adjustments += Adjustment(AdjustmentType.FEES, amount = it) }
        discount?.let { if (it > M.ZERO) adjustments += Adjustment(AdjustmentType.DISCOUNT, amount = it) }

        val draft = InvoiceDraft(
            workType = workType,
            region = region,
            designComplexity = complexity,
            issuedAt = now,
            items = listOf(InvoiceItem(karat = karat, netGoldWeight = net)),
            adjustments = adjustments,
            declaredWorkmanshipTotal = wm,
            totalDue = total,
            reference = res.snapshot,
            referenceConvertedFromKarat = res.convertedFromKarat,
            offeredGramPrice = offered
        )
        val result = GoldCalculator.calculate(draft)
        val comparison = MarketComparisonEngine.compare(
            invoiceWorkmanshipPerGram = result.workmanshipPerGram,
            karat = karat,
            netWeight = net,
            workType = workType,
            designComplexity = complexity,
            region = region,
            at = LocalDate.now(),
            samples = passports.loadSamples()
        )

        var note = res.reason ?: ""
        if (offered != null && res.snapshot != null) {
            val refPrice = GoldCalculator.priceForKarat(res.snapshot, karat)
            val diff = (offered - refPrice).money()
            note = (note + " سعر الجرام المعروض " + offered.toPlainString() + " مقابل المرجعي " +
                refPrice.toPlainString() + "، بفرق " + diff.toPlainString() + " ج.م.").trim()
        }

        Session.reset()
        Session.draft = draft
        Session.result = result
        Session.comparison = comparison
        Session.beforeBuying = true
        Session.referenceNote = note
        startActivity(Intent(this, ResultsActivity::class.java))
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }
}
