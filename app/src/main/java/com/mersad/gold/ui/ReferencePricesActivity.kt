package com.mersad.gold.ui

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import com.mersad.gold.R
import com.mersad.gold.data.AppDatabase
import com.mersad.gold.data.AuditLogRepository
import com.mersad.gold.data.ReferencePriceRepository
import com.mersad.gold.domain.Karat
import com.mersad.gold.domain.Reliability
import com.mersad.gold.domain.ReferencePriceSnapshot
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter

class ReferencePricesActivity : BaseActivity() {

    private val db by lazy { AppDatabase.get(this) }
    private val repo by lazy { ReferencePriceRepository(db) }
    private lateinit var container: LinearLayout
    private lateinit var listHolder: LinearLayout

    private val importCsv = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val text = runCatching {
                contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
            }.getOrNull()
            if (text == null) {
                toast("تعذر قراءة الملف")
            } else {
                val n = repo.importCsv(text)
                AuditLogRepository(db).log("reference_price", null, "IMPORT_CSV", "استيراد " + n + " لقطة سعر")
                toast("تم استيراد " + n + " لقطة سعر")
                renderList()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_container)
        container = findViewById(R.id.llContainer)
        addTitle(container, getString(R.string.ref_title))
        addParagraph(container, getString(R.string.ref_note), Color.parseColor("#8B6508"))

        listHolder = LinearLayout(this)
        listHolder.orientation = LinearLayout.VERTICAL
        container.addView(listHolder)

        buildForm()
        addButton(container, getString(R.string.btn_export_csv)) { exportCsv() }
        addButton(container, getString(R.string.btn_import_csv)) {
            importCsv.launch(arrayOf("text/*", "text/comma-separated-values", "application/csv"))
        }
        addButton(container, getString(R.string.btn_back)) { finish() }
        renderList()
    }

    private fun buildForm() {
        addSection(container, "إضافة لقطة سعر تاريخية")

        val karatSpinner = Spinner(this)
        karatSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, Karat.values().map { it.arabic })
        container.addView(karatSpinner)

        val etPrice = editText("سعر الجرام", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        val etDateTime = editText(getString(R.string.ref_hint_datetime), InputType.TYPE_CLASS_TEXT)
        etDateTime.setText(LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")))
        val etSource = editText(getString(R.string.ref_hint_source), InputType.TYPE_CLASS_TEXT)
        val etSourceUpdated = editText(getString(R.string.ref_hint_source_updated), InputType.TYPE_CLASS_TEXT)
        val etNotes = editText(getString(R.string.ref_hint_notes), InputType.TYPE_CLASS_TEXT)

        addParagraph(container, getString(R.string.ref_reliability))
        val reliabilitySpinner = Spinner(this)
        reliabilitySpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, Reliability.values().map { it.arabic })
        container.addView(reliabilitySpinner)

        addButton(container, getString(R.string.btn_save)) {
            val price = etPrice.text.toString().trim().toBigDecimalOrNull()
            if (price == null) {
                toast("أدخل سعر الجرام")
                return@addButton
            }
            val at = parseDateTime(etDateTime.text.toString().trim())
            if (at == null) {
                toast("التاريخ والوقت غير صالحين (yyyy-MM-dd HH:mm)")
                return@addButton
            }
            val snapshot = ReferencePriceSnapshot(
                karat = Karat.values()[karatSpinner.selectedItemPosition].value,
                pricePerGram = price,
                dateTime = at,
                source = etSource.text.toString().trim(),
                sourceUpdatedAt = parseDateTime(etSourceUpdated.text.toString().trim()),
                reliability = Reliability.values()[reliabilitySpinner.selectedItemPosition],
                notes = etNotes.text.toString().trim()
            )
            val id = repo.insert(snapshot)
            AuditLogRepository(db).log("reference_price", id.toString(), "CREATE", "إضافة لقطة سعر")
            toast(getString(R.string.msg_saved))
            etPrice.setText("")
            etNotes.setText("")
            renderList()
        }
    }

    private fun editText(hint: String, type: Int): EditText {
        val et = EditText(this)
        et.hint = hint
        et.inputType = type
        container.addView(et)
        return et
    }

    private fun renderList() {
        listHolder.removeAllViews()
        val all = repo.listAll()
        addSection(listHolder, "اللقطات المحفوظة (" + all.size + ")")
        if (all.isEmpty()) {
            addParagraph(listHolder, "لا توجد لقطات بعد.")
            return
        }
        all.take(50).forEach { s ->
            val card = card()
            val title = TextView(this)
            title.text = Karat.label(s.karat) + " — " + s.pricePerGram.toPlainString() + " ج.م/جم"
            title.textSize = 15f
            title.setTextColor(Color.parseColor("#1C1B1F"))
            card.addView(title)
            val meta = TextView(this)
            meta.text = dt(s.dateTime) + " — المصدر: " + s.source.ifBlank { "غير مذكور" } + " — الموثوقية: " + s.reliability.arabic
            meta.textSize = 12f
            meta.setTextColor(Color.parseColor("#6B6B6B"))
            card.addView(meta)
            val del = Button(this)
            del.text = getString(R.string.btn_delete)
            del.setOnClickListener {
                repo.delete(s.id)
                renderList()
            }
            card.addView(del)
            val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            lp.topMargin = dp(8)
            listHolder.addView(card, lp)
        }
    }

    private fun exportCsv() {
        val csv = repo.exportCsv()
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_TEXT, csv)
            putExtra(Intent.EXTRA_SUBJECT, "mersad-gold-reference-prices.csv")
        }
        startActivity(Intent.createChooser(intent, "تصدير الأسعار المرجعية"))
    }

    private fun parseDateTime(text: String): LocalDateTime? {
        if (text.isBlank()) return null
        val patterns = listOf("yyyy-MM-dd HH:mm", "yyyy-MM-dd", "dd/MM/yyyy HH:mm", "dd/MM/yyyy")
        patterns.forEach { p ->
            runCatching { return LocalDateTime.parse(text, DateTimeFormatter.ofPattern(p)) }
            runCatching {
                val d = LocalDate.parse(text, DateTimeFormatter.ofPattern(p))
                return LocalDateTime.of(d, LocalTime.NOON)
            }
        }
        return null
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }
}
