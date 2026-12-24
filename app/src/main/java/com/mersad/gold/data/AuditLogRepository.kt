package com.mersad.gold.data

import android.content.ContentValues
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

class AuditLogRepository(private val db: AppDatabase) {

    private val iso: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE_TIME

    fun log(entity: String, entityId: String?, action: String, details: String) {
        val cv = ContentValues().apply {
            put("entity", entity)
            put("entity_id", entityId)
            put("action", action)
            put("details", details)
            put("created_at", LocalDateTime.now().format(iso))
        }
        db.writableDatabase.insert("audit_logs", null, cv)
    }

    fun recent(limit: Int = 100): List<String> {
        val out = mutableListOf<String>()
        db.readableDatabase.rawQuery(
            "SELECT created_at, entity, action, details FROM audit_logs ORDER BY id DESC LIMIT ?",
            arrayOf(limit.toString())
        ).use { c ->
            while (c.moveToNext()) {
                out += c.getString(0) + " | " + c.getString(1) + " | " + c.getString(2) + " | " + (c.getString(3) ?: "")
            }
        }
        return out
    }
}
