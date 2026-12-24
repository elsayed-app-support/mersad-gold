package com.mersad.gold.ui

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.widget.LinearLayout
import com.mersad.gold.R
import com.mersad.gold.data.AppDatabase
import com.mersad.gold.data.InvoiceAnalysisRepository
import com.mersad.gold.domain.DealPassport
import com.mersad.gold.domain.Emphasis
import org.json.JSONObject

/**
 * جواز الصفقة: مستند ثابت بيتعرض زي ما اتحفظ وقت التحليل.
 * مفيش أي إعادة حساب هنا — ولو الجواز مش موجود بنقول كده صريح.
 */
class DealPassportActivity : BaseActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // جوازات الإصدار القديم بتتنقل للسجل الجديد أول ما حد يفتح جواز.
        runCatching { com.mersad.gold.data.LegacyPassportMigration.ensureMigrated(com.mersad.gold.data.AppDatabase.get(this)) }
        val body = scrollRoot()

        val recordId = intent.getLongExtra("recordId", -1L)
        val record = if (recordId > 0) InvoiceAnalysisRepository(AppDatabase.get(this)).get(recordId) else null
        if (record == null) {
            addParagraph(body, "مفيش جواز صفقة بالرقم ده على الجهاز.", col(R.color.danger))
            addButton(body, getString(R.string.btn_back)) { finish() }
            return
        }

        val raw = runCatching { JSONObject(record.snapshotJson).optString("passport", "") }.getOrDefault("")
        val passport = DealPassport.deserialize(raw)
        if (passport == null) {
            addParagraph(body, "الجواز ده محفوظ بنسخة أقدم من التطبيق ومش فيه المستند الكامل. " +
                "لقطة التحليل الأصلية محفوظة في السجل.", col(R.color.warn_text))
            addButton(body, getString(R.string.btn_back)) { finish() }
            return
        }

        addTitle(body, passport.title)
        addParagraph(body, "وقت الإصدار: " + ltr(passport.createdAt))
        addParagraph(body, "الحالة: " + passport.statusLine, statusColor(passport.statusLine))

        if (passport.meta.isNotEmpty()) {
            val card = addCard(body, "بيانات الفاتورة")
            passport.meta.forEach { addRow(card, it.label, ltr(it.value), color(it.emphasis)) }
        }

        passport.sections.forEach { section ->
            val card = addCard(body, section.title)
            section.rows.forEach { f ->
                val d = f.diff
                if (d == null) {
                    addRow(card, f.label, f.value, color(f.emphasis))
                } else {
                    // الجملة ثانوية والمبلغ بس ملوّن — نفس قاعدة بقية الشاشات.
                    addDiffLine(
                        card,
                        f.label + ": " + f.value,
                        d.amount,
                        when {
                            d.direction > 0 -> col(R.color.state_ok)
                            d.direction < 0 -> col(R.color.state_danger)
                            else -> col(R.color.text_primary)
                        })
                }
            }
            section.notes.forEach { addParagraph(card, "• " + it, col(R.color.warn_text)) }
        }

        if (passport.notes.isNotEmpty()) {
            val card = addCard(body, "ملاحظات")
            passport.notes.forEach { addParagraph(card, "• " + it) }
        }

        addDivider(body)
        addParagraph(body, passport.conclusion, statusColor(passport.statusLine))

        addButton(body, "مشاركة الجواز") { share(passport) }
        addButton(body, getString(R.string.btn_back)) { finish() }
    }

    private fun share(passport: DealPassport) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, passport.shareText())
            putExtra(Intent.EXTRA_SUBJECT, passport.title)
        }
        startActivity(Intent.createChooser(intent, "مشاركة جواز الصفقة"))
    }

    /** كل عرض تاريخ/وقت/إصدار بيمر من أداة واحدة عشان مايتقلبش في العربي. */
    private fun ltr(value: String): String = com.mersad.gold.util.DateText.ltr(value)

    private fun statusColor(status: String): Int = when {
        status.contains("مكتمل") && !status.contains("جزئي") -> col(R.color.success)
        status.contains("مراجعة") || status.contains("غير قابل") -> col(R.color.danger)
        else -> col(R.color.warn_text)
    }

    private fun color(e: Emphasis): Int = when (e) {
        Emphasis.NORMAL -> col(R.color.text_primary)
        Emphasis.GOOD -> col(R.color.success)
        Emphasis.WARN -> col(R.color.warn_text)
        Emphasis.BAD -> col(R.color.danger)
    }
}
