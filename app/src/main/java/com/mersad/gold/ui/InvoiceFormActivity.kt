package com.mersad.gold.ui

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.FileProvider
import com.mersad.gold.R
import com.mersad.gold.data.AppDatabase
import com.mersad.gold.data.PassportRepository
import com.mersad.gold.data.ReferencePriceRepository
import com.mersad.gold.domain.Adjustment
import com.mersad.gold.domain.AdjustmentType
import com.mersad.gold.domain.ExtractedField
import com.mersad.gold.domain.GoldCalculator
import com.mersad.gold.domain.InvoiceDraft
import com.mersad.gold.domain.InvoiceItem
import com.mersad.gold.domain.M
import com.mersad.gold.domain.MarketComparisonEngine
import com.mersad.gold.domain.ReferencePriceResolver
import com.mersad.gold.domain.ReferencePriceSnapshot
import com.mersad.gold.ocr.InvoiceTextParser
import com.mersad.gold.ocr.OcrEngine
import com.mersad.gold.ocr.TesseractOcrEngine
import com.mersad.gold.util.ImageStore
import java.io.File
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter

class InvoiceFormActivity : BaseActivity() {

    private val db by lazy { AppDatabase.get(this) }
    private val refRepo by lazy { ReferencePriceRepository(db) }
    private val passports by lazy { PassportRepository(db) }
    private val ocr: OcrEngine = TesseractOcrEngine()

    private lateinit var llItems: LinearLayout
    private lateinit var llFields: LinearLayout
    private lateinit var imgInvoice: ImageView
    private lateinit var txtOcrStatus: TextView
    private lateinit var txtReference: TextView
    private lateinit var cbConfirm: CheckBox
    private lateinit var cbUnknown: CheckBox

    private var selectedReference: ReferencePriceSnapshot? = null
    private var fields: List<ExtractedField> = emptyList()
    private var rawText: String = ""
    private var imagePath: String? = null
    private var cameraUri: Uri? = null

    private val takePicture =
        registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
            if (ok) cameraUri?.let { handleImage(it) }
        }
    private val pickImage =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            uri?.let { handleImage(it) }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_invoice_form)

        llItems = findViewById(R.id.llItems)
        llFields = findViewById(R.id.llFields)
        imgInvoice = findViewById(R.id.imgInvoice)
        txtOcrStatus = findViewById(R.id.txtOcrStatus)
        txtReference = findViewById(R.id.txtReference)
        cbConfirm = findViewById(R.id.cbConfirmExtraction)
        cbUnknown = findViewById(R.id.cbUnknownAdjustment)

        findViewById<Button>(R.id.btnCamera).setOnClickListener { launchCamera() }
        findViewById<Button>(R.id.btnGallery).setOnClickListener { pickImage.launch("image/*") }
        findViewById<Button>(R.id.btnAddItem).setOnClickListener { addItemRow() }
        findViewById<Button>(R.id.btnChooseReference).setOnClickListener { chooseReference() }
        findViewById<Button>(R.id.btnCalculate).setOnClickListener { calculate() }
        findViewById<Button>(R.id.btnBack).setOnClickListener { finish() }

        addItemRow()
        updateReferenceLabel()
        findViewById<EditText>(R.id.etDateTime).setText(
            LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
        )
    }

    private fun launchCamera() {
        val dir = File(cacheDir, "camera").apply { mkdirs() }
        val f = File(dir, "invoice_" + System.currentTimeMillis() + ".jpg")
        val uri = FileProvider.getUriForFile(this, packageName + ".fileprovider", f)
        cameraUri = uri
        takePicture.launch(uri)
    }

    private fun handleImage(uri: Uri) {
        imagePath = ImageStore.importImage(this, uri)
        ImageStore.loadBitmap(imagePath)?.let { imgInvoice.setImageBitmap(it) }
        txtOcrStatus.text = getString(R.string.capture_reading)
        ocr.recognize(this, uri) { outcome ->
            txtOcrStatus.text = ""
            outcome.onSuccess { parsed ->
                fields = parsed.fields
                rawText = parsed.rawText
                cbConfirm.visibility = View.VISIBLE
                cbConfirm.isChecked = false
                renderFields(parsed.fields, parsed.warnings)
                prefill(parsed.fields)
            }.onFailure { e ->
                cbConfirm.visibility = View.VISIBLE
                txtOcrStatus.text = "تعذرت قراءة الصورة: " + (e.message ?: "") + " — أدخل البيانات يدويًا."
            }
        }
    }

    private fun renderFields(list: List<ExtractedField>, warnings: List<String>) {
        llFields.removeAllViews()
        warnings.forEach { addParagraph(llFields, "• " + it, Color.parseColor("#8D6E00")) }
        list.forEach { f ->
            val row = LinearLayout(this)
            row.orientation = LinearLayout.VERTICAL
            row.setPadding(0, dp(4), 0, dp(4))
            val head = TextView(this)
            head.text = f.label + ": " + f.value
            head.textSize = 14f
            head.setTextColor(if (f.confidence < 0.6) Color.parseColor("#B3261E") else Color.parseColor("#1C1B1F"))
            row.addView(head)
            val meta = TextView(this)
            meta.text = "ثقة " + (f.confidence * 100).toInt() + "% — " + f.rawLine
            meta.textSize = 11f
            meta.setTextColor(Color.parseColor("#6B6B6B"))
            row.addView(meta)
            llFields.addView(row)
        }
    }

    private fun prefill(list: List<ExtractedField>) {
        val map = list.associate { it.key to it.value }
        map["merchant"]?.let { setText(R.id.etMerchant, it) }
        map["invoiceNumber"]?.let { setText(R.id.etInvoiceNumber, it) }
        map["workType"]?.let { setText(R.id.etWorkType, it) }
        map["stamp"]?.let { setText(R.id.etStamp, it) }
        map["tax"]?.let { setText(R.id.etTax, it) }
        map["fees"]?.let { setText(R.id.etFees, it) }
        map["discount"]?.let { setText(R.id.etDiscount, it) }
        map["workmanshipTotal"]?.let { setText(R.id.etDeclaredWmTotal, it) }
        map["workmanshipPerGram"]?.let { setText(R.id.etDeclaredWmPerGram, it) }
        map["totalBeforeDiscount"]?.let { setText(R.id.etTotalBeforeDiscount, it) }
        map["totalDue"]?.let { setText(R.id.etTotalDue, it) }
        map["issuedAt"]?.let { d ->
            parseDateTime(d)?.let {
                setText(R.id.etDateTime, it.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")))
            }
        }

        // أول صف قطعة يُملأ من الحقول المستخرجة
        val row = llItems.getChildAt(0) ?: return
        map["karat"]?.let { row.findViewById<EditText>(R.id.etKarat).setText(it) }
        map["grossWeight"]?.let { row.findViewById<EditText>(R.id.etGross).setText(it) }
        map["stoneWeight"]?.let { row.findViewById<EditText>(R.id.etStones).setText(it) }
        map["netWeight"]?.let { row.findViewById<EditText>(R.id.etNet).setText(it) }
    }

    private fun setText(id: Int, value: String) {
        findViewById<EditText>(id).setText(value)
    }

    private fun addItemRow(description: String = "", karat: String = "", gross: String = "",
                           stones: String = "", net: String = "", wm: String = "") {
        val row = layoutInflater.inflate(R.layout.row_item, llItems, false)
        row.findViewById<EditText>(R.id.etDescription).setText(description)
        row.findViewById<EditText>(R.id.etKarat).setText(karat)
        row.findViewById<EditText>(R.id.etGross).setText(gross)
        row.findViewById<EditText>(R.id.etStones).setText(stones)
        row.findViewById<EditText>(R.id.etNet).setText(net)
        row.findViewById<EditText>(R.id.etItemWm).setText(wm)
        row.findViewById<Button>(R.id.btnRemoveItem).setOnClickListener {
            if (llItems.childCount > 1) llItems.removeView(row)
            else toast("الفاتورة تحتاج قطعة واحدة على الأقل")
        }
        llItems.addView(row)
    }

    private fun chooseReference() {
        val snapshots = refRepo.listAll()
        if (snapshots.isEmpty()) {
            toast("لا توجد لقطات سعر محفوظة. أضف لقطة من شاشة الأسعار المرجعية.")
            return
        }
        val labels = snapshots.map {
            "عيار " + it.karat + " — " + it.pricePerGram.toPlainString() + " ج.م/جم — " +
                dt(it.dateTime) + " — " + it.source.ifBlank { "مصدر غير مذكور" }
        }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("اختيار لقطة سعر مرجعية")
            .setItems(labels) { _, which ->
                selectedReference = snapshots[which]
                updateReferenceLabel()
            }
            .setNeutralButton("بحث تلقائي") { _, _ ->
                selectedReference = null
                updateReferenceLabel()
            }
            .show()
    }

    private fun updateReferenceLabel() {
        val r = selectedReference
        txtReference.text = if (r == null) {
            "بحث تلقائي: يختار التطبيق لقطة السعر المطابقة لوقت الفاتورة فقط. لا يُستخدم سعر اليوم لفاتورة قديمة."
        } else {
            "اللقطة المختارة: عيار " + r.karat + " — " + r.pricePerGram.toPlainString() + " ج.م/جم — " +
                dt(r.dateTime) + " — المصدر: " + r.source.ifBlank { "غير مذكور" } +
                " — الموثوقية: " + r.reliability.arabic
        }
    }

    private fun bd(v: String?): BigDecimal? {
        val t = v?.let { InvoiceTextParser.normalize(it) }?.trim()
        if (t.isNullOrEmpty()) return null
        return runCatching { t.replace(",", "").toBigDecimal() }.getOrNull()
    }

    private fun parseDateTime(text: String?): LocalDateTime? {
        val t = text?.let { InvoiceTextParser.normalize(it) }?.trim()
        if (t.isNullOrEmpty()) return null
        val patterns = listOf("yyyy-MM-dd HH:mm", "yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd", "dd/MM/yyyy HH:mm", "dd/MM/yyyy", "yyyy/MM/dd")
        patterns.forEach { p ->
            runCatching { return LocalDateTime.parse(t, DateTimeFormatter.ofPattern(p)) }
            runCatching {
                val d = LocalDate.parse(t, DateTimeFormatter.ofPattern(p))
                return LocalDateTime.of(d, LocalTime.NOON)
            }
        }
        return null
    }

    private fun buildDraft(): InvoiceDraft? {
        val items = mutableListOf<InvoiceItem>()
        for (i in 0 until llItems.childCount) {
            val row = llItems.getChildAt(i)
            val karatText = row.findViewById<EditText>(R.id.etKarat).text.toString().trim()
            val gross = bd(row.findViewById<EditText>(R.id.etGross).text.toString())
            val stones = bd(row.findViewById<EditText>(R.id.etStones).text.toString())
            val net = bd(row.findViewById<EditText>(R.id.etNet).text.toString())
            val wm = bd(row.findViewById<EditText>(R.id.etItemWm).text.toString())
            val desc = row.findViewById<EditText>(R.id.etDescription).text.toString().trim()
            if (karatText.isEmpty() && gross == null && net == null) continue
            items += InvoiceItem(
                description = desc,
                karat = karatText.toIntOrNull(),
                grossWeight = gross,
                stoneWeight = stones,
                netGoldWeight = net,
                declaredWorkmanshipTotal = wm
            )
        }
        if (items.isEmpty()) {
            toast("أضف قطعة واحدة على الأقل بالعيار والوزن")
            return null
        }

        val adjustments = mutableListOf<Adjustment>()
        bd(findViewById<EditText>(R.id.etStamp).text.toString())?.let {
            if (it > M.ZERO) adjustments += Adjustment(AdjustmentType.STAMP, amount = it)
        }
        bd(findViewById<EditText>(R.id.etTax).text.toString())?.let {
            if (it > M.ZERO) adjustments += Adjustment(AdjustmentType.TAX, amount = it)
        }
        bd(findViewById<EditText>(R.id.etFees).text.toString())?.let {
            if (it > M.ZERO) adjustments += Adjustment(AdjustmentType.FEES, amount = it)
        }
        bd(findViewById<EditText>(R.id.etOther).text.toString())?.let {
            if (it > M.ZERO) adjustments += Adjustment(AdjustmentType.OTHER, amount = it)
        }
        bd(findViewById<EditText>(R.id.etDiscount).text.toString())?.let {
            if (it > M.ZERO) adjustments += Adjustment(AdjustmentType.DISCOUNT, amount = it)
        }
        if (cbUnknown.isChecked) {
            adjustments += Adjustment(AdjustmentType.UNSPECIFIED, label = "بنود غير مفصلة", amount = M.ZERO, known = false)
        }
        if (cbConfirm.visibility == View.VISIBLE && !cbConfirm.isChecked) {
            toast("راجع الحقول المستخرجة من الصورة وأكد صحتها أولًا")
            return null
        }

        return InvoiceDraft(
            merchantName = findViewById<EditText>(R.id.etMerchant).text.toString().trim(),
            invoiceNumber = findViewById<EditText>(R.id.etInvoiceNumber).text.toString().trim(),
            issuedAt = parseDateTime(findViewById<EditText>(R.id.etDateTime).text.toString()),
            workType = findViewById<EditText>(R.id.etWorkType).text.toString().trim(),
            region = findViewById<EditText>(R.id.etRegion).text.toString().trim(),
            designComplexity = findViewById<EditText>(R.id.etComplexity).text.toString().trim(),
            items = items,
            adjustments = adjustments,
            declaredWorkmanshipTotal = bd(findViewById<EditText>(R.id.etDeclaredWmTotal).text.toString()),
            declaredWorkmanshipPerGram = bd(findViewById<EditText>(R.id.etDeclaredWmPerGram).text.toString()),
            totalDue = bd(findViewById<EditText>(R.id.etTotalDue).text.toString()),
            totalBeforeDiscount = bd(findViewById<EditText>(R.id.etTotalBeforeDiscount).text.toString()),
            notes = ""
        )
    }

    private fun calculate() {
        val draft = buildDraft() ?: return
        var reference = selectedReference
        var converted: Int? = null
        var note: String? = null

        if (reference == null) {
            val karat = draft.items.firstOrNull { it.karat != null }?.karat
            val at = draft.issuedAt
            if (karat != null && at != null) {
                val res = ReferencePriceResolver.resolve(refRepo.listAll(), karat, at)
                reference = res.snapshot
                converted = res.convertedFromKarat
                note = res.reason
            } else {
                note = "وقت المعاملة أو العيار غير محدد، فلا يمكن اختيار سعر مرجعي تاريخي."
            }
        }

        val full = draft.copy(reference = reference, referenceConvertedFromKarat = converted)
        val result = GoldCalculator.calculate(full)
        val firstNet = full.items.firstOrNull { it.resolvedNetWeight() != null }?.resolvedNetWeight()
        val comparison = MarketComparisonEngine.compare(
            invoiceWorkmanshipPerGram = result.workmanshipPerGram,
            karat = full.items.firstOrNull { it.karat != null }?.karat,
            netWeight = firstNet,
            workType = full.workType,
            designComplexity = full.designComplexity,
            region = full.region,
            at = full.issuedAt?.toLocalDate() ?: LocalDate.now(),
            samples = passports.loadSamples()
        )

        Session.reset()
        Session.draft = full
        Session.result = result
        Session.comparison = comparison
        Session.fields = fields
        Session.imagePath = imagePath
        Session.rawText = rawText
        Session.referenceNote = note
        Session.beforeBuying = false
        startActivity(Intent(this, ResultsActivity::class.java))
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
    }
}
