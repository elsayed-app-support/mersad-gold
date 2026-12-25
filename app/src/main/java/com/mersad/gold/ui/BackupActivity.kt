package com.mersad.gold.ui

import com.mersad.gold.R

import android.net.Uri
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import com.mersad.gold.data.AppDatabase
import com.mersad.gold.data.Backup
import org.json.JSONObject
import java.time.LocalDate

/**
 * نسخ احتياطي واسترجاع داخل التطبيق.
 * التصدير بيكتب ملف JSON فيه كل بياناتك. الاسترجاع بيمسح الموجود ويكتب الملف (مش دمج)،
 * وبيرفض أي ملف بصمته مش مطابقة قبل ما يكتب حرف واحد.
 */
class BackupActivity : BaseActivity() {

    private lateinit var body: android.widget.LinearLayout
    private val db get() = AppDatabase.get(this)

    private val createDoc = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri ?: return@registerForActivityResult
        writeBackup(uri)
    }

    private val openDoc = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@registerForActivityResult
        readBackup(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        body = scrollRoot()
        render()
    }

    private fun render() {
        body.removeAllViews()
        addTitle(body, "نسخة احتياطية")
        addParagraph(body, "الملف فيه كل حاجة: محفظتك، سجل الأسعار اليومي، لقطات الأسعار المرجعية، الفواتير وجوازات الصفقة، وإعداداتك. الاسترجاع بيمسح الموجود ويكتب الملف — مش دمج — وبيرفض أي ملف بصمته مش مطابقة.")
        addParagraph(
            body,
            "النسخة الاحتياطية موجودة بس غير مشفّرة: الملف JSON مقروء لأي حد يوصله، " +
                "فخزّنه في مكان آمن ومتشاركوش. فيه بصمة تحقق من السلامة (checksum) بتثبت إن الملف ماتغيّرش، " +
                "لكنها مش تشفير ومش سرية.",
            col(R.color.danger)
        )

        val c = addCard(body, "الموجود على جهازك دلوقتي")
        val counts = Backup.counts(this, db)
        addRow(c, "الفواتير", counts.tables["invoices"].toString())
        addRow(c, "القطع", counts.tables["invoice_items"].toString())
        addRow(c, "جوازات الصفقة", counts.tables["deal_passports"].toString())
        addRow(c, "لقطات الأسعار المرجعية", counts.tables["gold_reference_prices"].toString())
        addRow(c, "إعدادات محفوظة", counts.prefs.toString())
        addParagraph(c, counts.summary())

        addButton(body, "تصدير نسخة احتياطية", primary = true) {
            createDoc.launch("mersad-gold-backup-" + LocalDate.now() + ".json")
        }
        addButton(body, "استرجاع من ملف") {
            openDoc.launch(arrayOf("application/json", "text/plain", "*/*"))
        }
    }

    private fun writeBackup(uri: Uri) {
        runCatching {
            val json = Backup.export(this, db)
            contentResolver.openOutputStream(uri)?.use { out ->
                out.write(json.toString(2).toByteArray(Charsets.UTF_8))
            } ?: throw IllegalStateException("مقدرتش أفتح الملف للكتابة")
            json
        }.onSuccess { json ->
            val counts = json.optJSONObject("counts")
            toastMsg("اتحفظت النسخة الاحتياطية")
            val c = addCard(body, "آخر تصدير")
            addParagraph(c, "البصمة: " + json.optString("checksum").take(16) + "…")
            addParagraph(c, "العدد: " + (counts?.toString() ?: "غير معروف"))
        }.onFailure { toastMsg("فشل التصدير: " + (it.message ?: "خطأ غير معروف")) }
    }

    private fun readBackup(uri: Uri) {
        val text = runCatching {
            contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
                ?: throw IllegalStateException("مقدرتش أقرا الملف")
        }.getOrElse {
            toastMsg("تعذر قراءة الملف: " + (it.message ?: ""))
            return
        }
        val json = runCatching { JSONObject(text) }.getOrElse {
            toastMsg("الملف مش JSON صالح")
            return
        }
        val counts = json.optJSONObject("counts")
        val createdAt = json.optString("createdAt")
        val current = Backup.counts(this, db)
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("استرجاع نسخة احتياطية")
            .setMessage(
                "الملف متعمل في: " + (createdAt.ifBlank { "غير معروف" }) + "\n" +
                    "فيه: " + (counts?.toString() ?: "غير معروف") + "\n\n" +
                    "الموجود دلوقتي: " + current.summary() + "\n\n" +
                    "الاسترجاع هيمسح الموجود ويكتب اللي في الملف. متابعة؟"
            )
            .setNegativeButton("إلغاء", null)
            .setPositiveButton("امسح واسترجع") { _, _ -> doRestore(json) }
            .show()
    }

    private fun doRestore(json: JSONObject) {
        val report = Backup.restore(this, db, json)
        val c = addCard(body, if (report.ok) "الاسترجاع تمام" else "الاسترجاع وقف")
        addParagraph(c, report.message, if (report.ok) col(R.color.success) else col(R.color.danger))
        addRow(c, "قبل", report.before.summary())
        addRow(c, "بعد", report.after.summary())
        addParagraph(c, "البصمة قبل: " + report.checksumBefore.take(16) + "…")
        addParagraph(c, "البصمة بعد: " + report.checksumAfter.take(16) + "…")
        addParagraph(c, if (report.identical) "مطابقة: أيوه" else "مطابقة: لأ")
    }
}
