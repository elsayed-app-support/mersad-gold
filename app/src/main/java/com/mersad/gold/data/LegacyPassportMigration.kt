package com.mersad.gold.data

import android.content.ContentValues
import org.json.JSONObject
import java.time.LocalDateTime

/**
 * ترحيل جوازات الصفقة القديمة (`deal_passports`) إلى السجل الجديد (`analysis_records`).
 *
 * - **مافيش حذف**: الصف القديم بيفضل مكانه، والترحيل بيضيف لقطة جديدة في السجل الجديد.
 * - **مافيش إعادة حساب**: الأرقام اللي بتتكتب هي اللي كانت محفوظة وقت الصفقة، من غير أي سعر جديد.
 * - **idempotent**: كل صف قديم بيتعلّم بـ`legacyPassportId` جوه اللقطة، فلو الترحيل اشتغل تاني مابيتكررش.
 */
object LegacyPassportMigration {

    const val MARKER = "legacyPassportId"

    data class Result(val found: Int, val inserted: Int, val skipped: Int)

    @Volatile
    private var doneThisProcess = false

    /**
     * بيضمن إن الترحيل حصل مرة واحدة في عمر العملية. بيتنادى من الشاشات اللي بتقرا السجل
     * (الجواز والسجل) — مش من Application.onCreate، عشان مايفتحش القاعدة مع كل إقلاع.
     */
    fun ensureMigrated(db: AppDatabase): Result {
        if (doneThisProcess) return Result(0, 0, 0)
        val r = migrate(db)
        doneThisProcess = true
        return r
    }

    fun migrate(db: AppDatabase): Result {
        val readable = db.readableDatabase
        val writable = db.writableDatabase
        var found = 0
        var inserted = 0
        var skipped = 0

        val pending = mutableListOf<Legacy>()
        readable.rawQuery(
            // اسم المحل ممكن يكون في الفاتورة نفسها أو في جدول المحلات — بنجيب أي واحد متاح.
            "SELECT p.id, p.issued_at, p.completeness, p.payload_json, " +
                "COALESCE(NULLIF(i.merchant_name,''), m.name) AS merchant, i.total_due " +
                "FROM deal_passports p " +
                "LEFT JOIN invoices i ON i.id = p.invoice_id " +
                "LEFT JOIN merchants m ON m.id = i.merchant_id " +
                "ORDER BY p.id",
            null
        ).use { c ->
            while (c.moveToNext()) {
                found++
                pending += Legacy(
                    id = c.getLong(0),
                    issuedAt = c.getString(1) ?: "",
                    completeness = c.getString(2),
                    payload = c.getString(3) ?: "",
                    merchant = c.getString(4),
                    totalDue = c.getString(5)
                )
            }
        }

        pending.forEach { old ->
            val already = readable.rawQuery(
                "SELECT 1 FROM analysis_records WHERE snapshot_json LIKE ? LIMIT 1",
                arrayOf("%\"" + MARKER + "\":" + old.id + "%")
            ).use { it.moveToFirst() }
            if (already) {
                skipped++
                return@forEach
            }
            writable.insert("analysis_records", null, ContentValues().apply {
                put("created_at", old.issuedAt.ifBlank { LocalDateTime.now().toString() })
                put("mode", "BUY")
                put("status", "LEGACY")
                put("total", old.totalDue)
                put("snapshot_json", snapshotOf(old))
            })
            inserted++
        }
        return Result(found, inserted, skipped)
    }

    private data class Legacy(
        val id: Long,
        val issuedAt: String,
        val completeness: String?,
        val payload: String,
        val merchant: String?,
        val totalDue: String?
    )

    private fun esc(s: String): String = s
        .replace("\\", "\\\\")
        .replace("|", "\\P")
        .replace("\n", "\\N")
        .replace("\r", "")

    /** نفس صيغة الجواز (`V|1`) عشان شاشة الجواز الجديدة تعرضه من غير كود خاص. */
    private fun passportText(old: Legacy): String {
        val sb = StringBuilder()
        sb.appendLine("V|1")
        sb.appendLine(
            listOf(
                "H", esc("جواز صفقة — محفوظ من إصدار سابق"), esc(old.issuedAt), esc("شراء من محل"),
                esc(old.completeness ?: "غير محدد"),
                esc("جواز محفوظ وقت الصفقة، واتنقل للسجل الجديد من غير أي إعادة حساب.")
            ).joinToString("|")
        )
        if (!old.merchant.isNullOrBlank()) {
            sb.appendLine(listOf("M", esc("اسم المحل"), esc(old.merchant), "NORMAL").joinToString("|"))
        }
        if (!old.totalDue.isNullOrBlank()) {
            sb.appendLine(listOf("M", esc("الإجمالي المطلوب وقت الصفقة"), esc(old.totalDue), "NORMAL").joinToString("|"))
        }
        sb.appendLine(listOf("M", esc("تاريخ الإصدار"), esc(old.issuedAt), "NORMAL").joinToString("|"))
        sb.appendLine(listOf("S", esc("البيانات الأصلية")).joinToString("|"))
        sb.appendLine(listOf("N", esc("الأرقام دي محفوظة زي ما كانت — التطبيق مابيعيدش حساب الجوازات القديمة.")).joinToString("|"))
        sb.appendLine(listOf("N", esc("النسخة الأصلية محفوظة كما هي: " + old.payload.take(600))).joinToString("|"))
        sb.appendLine(listOf("E", esc("اتنقل تلقائيًا عند تحديث التطبيق. مفيش رقم اتغير ومفيش سجل اتمسح.")).joinToString("|"))
        return sb.toString().trimEnd()
    }

    private fun snapshotOf(old: Legacy): String = JSONObject().apply {
        put("schema", "mersad-analysis-snapshot/v2")
        put("mode", "BUY")
        put("passport", passportText(old))
        put(MARKER, old.id)
        put("migratedAt", LocalDateTime.now().toString())
        put("legacyPayload", old.payload)
        put("note", "جواز صفقة من الإصدار القديم — اتنقل للسجل الجديد من غير تغيير في أي رقم.")
    }.toString()
}
