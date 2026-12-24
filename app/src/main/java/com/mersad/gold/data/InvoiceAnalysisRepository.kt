package com.mersad.gold.data

import android.content.ContentValues
import com.mersad.gold.domain.AnalysisRecord
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** تخزين لقطة تحليل غير قابلة لإعادة الحساب عند تحديث الأسعار. */
class InvoiceAnalysisRepository(private val database: AppDatabase) {
    private val formatter = DateTimeFormatter.ISO_LOCAL_DATE_TIME

    fun save(mode: String, status: String, total: String?, snapshotJson: String): Long {
        require(snapshotJson.isNotBlank()) { "لقطة التحليل فارغة" }
        val values = ContentValues().apply {
            put("created_at", LocalDateTime.now().format(formatter))
            put("mode", mode)
            put("status", status)
            put("total", total)
            put("snapshot_json", snapshotJson)
        }
        return database.writableDatabase.insertOrThrow("analysis_records", null, values)
    }

    fun list(limit: Int = 200): List<AnalysisRecord> {
        val result = mutableListOf<AnalysisRecord>()
        database.readableDatabase.rawQuery(
            "SELECT id, created_at, mode, status, total, snapshot_json " +
                "FROM analysis_records ORDER BY id DESC LIMIT ?",
            arrayOf(limit.toString())
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result += AnalysisRecord(
                    id = cursor.getLong(0),
                    createdAt = cursor.getString(1) ?: "",
                    mode = cursor.getString(2) ?: "",
                    status = cursor.getString(3) ?: "",
                    total = cursor.getString(4),
                    snapshotJson = cursor.getString(5) ?: "{}"
                )
            }
        }
        return result
    }

    fun get(id: Long): AnalysisRecord? =
        database.readableDatabase.rawQuery(
            "SELECT id, created_at, mode, status, total, snapshot_json FROM analysis_records WHERE id = ?",
            arrayOf(id.toString())
        ).use { c ->
            if (!c.moveToFirst()) null else AnalysisRecord(
                c.getLong(0), c.getString(1) ?: "", c.getString(2) ?: "",
                c.getString(3) ?: "", c.getString(4), c.getString(5) ?: "{}"
            )
        }

    /**
     * D1 — الحفظ مش بيتكرر: لو نفس اللقطة محفوظة بالفعل (حتى بعد ما أندرويد يقتل العملية)
     * بنرجّع رقمها بدل ما نضيف سجل مكرر.
     */
    fun findBySnapshot(snapshotJson: String): Long? =
        database.readableDatabase.rawQuery(
            "SELECT id FROM analysis_records WHERE snapshot_json = ? LIMIT 1",
            arrayOf(snapshotJson)
        ).use { c -> if (c.moveToFirst()) c.getLong(0) else null }

    fun delete(id: Long): Int =
        database.writableDatabase.delete("analysis_records", "id = ?", arrayOf(id.toString()))
}
