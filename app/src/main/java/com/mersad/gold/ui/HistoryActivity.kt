package com.mersad.gold.ui

import android.content.Intent
import androidx.appcompat.app.AlertDialog
import org.json.JSONObject
import android.graphics.Color
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.mersad.gold.R
import com.mersad.gold.data.AppDatabase
import com.mersad.gold.data.InvoiceAnalysisRepository
import com.mersad.gold.domain.DealPassport

class HistoryActivity : BaseActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // الترحيل قبل قراءة السجل، عشان الجوازات القديمة تبان من أول مرة.
        runCatching { com.mersad.gold.data.LegacyPassportMigration.ensureMigrated(com.mersad.gold.data.AppDatabase.get(this)) }
        setContentView(R.layout.activity_container)
        val container = findViewById<LinearLayout>(R.id.llContainer)
        addTitle(container, getString(R.string.history_title))

        val analysisRepo = InvoiceAnalysisRepository(AppDatabase.get(this))
        val analyses = analysisRepo.list()
        if (analyses.isNotEmpty()) {
            addTitle(container, "سجل تحليلات الفواتير")
            analyses.forEach { record ->
                val card = card()
                val title = TextView(this).apply {
                    text = "${record.createdAt.take(16)} — " +
                        (if (record.mode == "SELL") "بيع للمحل" else "شراء من محل")
                    textSize = 15f
                    setTextColor(col(R.color.text_primary))
                }
                card.addView(title)
                val meta = TextView(this).apply {
                    text = "الحالة: ${record.status} — الإجمالي المحفوظ: ${record.total ?: "غير متاح"} ج.م"
                    textSize = 12f
                    setTextColor(col(R.color.text_hint))
                }
                card.addView(meta)
                val passport = DealPassport.deserialize(
                    runCatching { JSONObject(record.snapshotJson).optString("passport", "") }.getOrDefault("")
                )
                if (passport != null) {
                    val openPassport = Button(this).apply {
                        text = "عرض جواز الصفقة"
                        setOnClickListener {
                            startActivity(
                                Intent(this@HistoryActivity, DealPassportActivity::class.java)
                                    .putExtra("recordId", record.id)
                            )
                        }
                    }
                    card.addView(openPassport)
                    val share = Button(this).apply {
                        text = "مشاركة الجواز"
                        setOnClickListener {
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, passport.shareText())
                                putExtra(Intent.EXTRA_SUBJECT, passport.title)
                            }
                            startActivity(Intent.createChooser(intent, "مشاركة جواز الصفقة"))
                        }
                    }
                    card.addView(share)
                }
                val open = Button(this).apply {
                    text = "عرض لقطة التحليل المحفوظة"
                    setOnClickListener { showAnalysisSnapshot(record.snapshotJson) }
                }
                card.addView(open)
                container.addView(card, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(8) })
            }
        }

        if (analyses.isEmpty()) {
            addParagraph(container, getString(R.string.history_empty))
        }
        addButton(container, getString(R.string.btn_back)) { finish() }
    }
    private fun showAnalysisSnapshot(raw: String) {
        val text = runCatching {
            val root = JSONObject(raw)
            val result = root.getJSONObject("result")
            val mode = if (root.optString("mode") == "SELL") "بيع للمحل" else "شراء من محل"
            buildString {
                append(mode).append("\n")
                append("تاريخ اللقطة: ").append(root.optString("capturedAt")).append("\n")
                append("الحالة: ").append(result.optString("status")).append("\n")
                append("الإجمالي وقت التحليل: ")
                    .append(if (result.isNull("payable")) "غير متاح — بيانات ناقصة" else result.optString("payable"))
                    .append(if (result.isNull("payable")) "" else " ج.م").append("\n\n")
                val items = result.optJSONArray("items")
                if (items != null) for (i in 0 until items.length()) {
                    val item = items.getJSONObject(i)
                    append("الصنف ").append(i + 1).append(" — ").append(item.optString("name", "بدون اسم"))
                        .append(" — الحالة: ").append(item.optString("status", ""))
                        .append("\nالوزن الصافي: ").append(if (item.isNull("netGrams")) "—" else item.optString("netGrams"))
                        .append(" جم، قيمة الذهب ").append(if (item.isNull("metalValue")) "—" else item.optString("metalValue")).append(" ج.م\n")
                    append("سعر الجرام المستخدم: ").append(if (item.isNull("gramPrice")) "—" else item.optString("gramPrice")).append(" ج.م\n")
                    if (root.optString("mode") == "BUY") {
                        append("المصنعية: ").append(item.optString("workmanship", "—"))
                            .append(" · الدمغة: ").append(item.optString("hallmark", "—"))
                            .append(" · الضريبة: ").append(item.optString("vat", "—")).append("\n")
                        append("الكاش باك: ").append(if (item.isNull("cashback")) "—" else item.optString("cashback"))
                            .append(" · ").append(item.optString("cashbackCondition", "")).append("\n")
                    }
                    val issues = item.optJSONArray("issues")
                    if (issues != null) for (j in 0 until issues.length()) {
                        val issue = issues.optJSONObject(j)
                        append("• ").append(issue?.optString("severity") ?: "")
                            .append(": ").append(issue?.optString("message") ?: issues.optString(j)).append("\n")
                    }
                    append("\n")
                }
                append("هذه لقطة ثابتة من وقت التحليل، وليست إعادة حساب بالأسعار الحالية.")
            }
        }.getOrElse { "تعذر قراءة لقطة التحليل المحفوظة." }
        AlertDialog.Builder(this)
            .setTitle("التحليل المحفوظ")
            .setMessage(text)
            .setPositiveButton("إغلاق", null)
            .show()
    }
}
