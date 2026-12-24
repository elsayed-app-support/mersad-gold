package com.mersad.gold.data

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * نسخ احتياطي كامل داخل التطبيق: تصدير كل بيانات المستخدم لملف واحد، واسترجاع حقيقي
 * (مسح ثم كتابة، مش دمج) مع تحقق من السلامة قبل وبعد.
 *
 * الملف JSON فيه:
 *  - format + formatVersion (نسخة الصيغة)
 *  - prefs: كل إعدادات التطبيق (المحفظة، سجل الأسعار اليومي، آخر لقطة، إعدادات)
 *  - tables: كل صفوف قاعدة البيانات (الفواتير، القطع، الحقول المستخرجة، البنود،
 *    الأسعار المرجعية، الحسابات، المقارنات، الحركات، جوازات الصفقة، سجل التدقيق، تحليلات الفواتير)
 *  - counts: عدد الصفوف في كل جدول + عدد مفاتيح الإعدادات
 *  - checksum: SHA-256 على محتوى مُرتَّب، فلو الملف اتغيّر أو اتقطع بنعرف قبل ما نكتب
 */
object Backup {

    const val FORMAT = "mersad-gold-backup"
    const val FORMAT_VERSION = 2
    const val PREFS_NAME = "mersad_prices_v1"

    /** ترتيب الإدخال يحترم المفاتيح الأجنبية: الآباء الأول. */
    private val TABLES_PARENTS_FIRST = listOf(
        "merchants",
        "invoices",
        "invoice_items",
        "extracted_invoice_fields",
        "invoice_adjustments",
        "gold_reference_prices",
        "workmanship_calculations",
        "local_market_comparisons",
        "transactions",
        "deal_passports",
        "audit_logs",
        "analysis_records"
    )

    private val iso: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE_TIME

    data class Counts(val tables: Map<String, Int>, val prefs: Int) {
        val totalRows: Int get() = tables.values.sum()
        fun summary(): String =
            tables.entries.sortedBy { it.key }.joinToString(" · ") { "${it.key}=${it.value}" } +
                " · prefs=$prefs"
    }

    data class RestoreReport(
        val ok: Boolean,
        val message: String,
        val before: Counts,
        val after: Counts,
        val checksumBefore: String,
        val checksumAfter: String,
        val identical: Boolean
    )

    // ---------------------------------------------------------------- export

    fun export(context: Context, db: AppDatabase): JSONObject {
        val prefsJson = JSONObject()
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).all.forEach { (k, v) ->
            prefsJson.put(k, JSONObject().apply {
                put("type", prefType(v))
                put("value", v?.toString() ?: "")
            })
        }

        val tablesJson = JSONObject()
        val counts = LinkedHashMap<String, Int>()
        TABLES_PARENTS_FIRST.forEach { table ->
            val rows = JSONArray()
            db.readableDatabase.rawQuery("SELECT * FROM $table ORDER BY id ASC", null).use { c ->
                while (c.moveToNext()) rows.put(rowToJson(c))
            }
            tablesJson.put(table, rows)
            counts[table] = rows.length()
        }

        val countsJson = JSONObject()
        counts.forEach { (k, v) -> countsJson.put(k, v) }
        countsJson.put("_prefs", prefsJson.length())

        val payload = canonical(prefsJson, tablesJson, countsJson)
        return JSONObject().apply {
            put("format", FORMAT)
            put("formatVersion", FORMAT_VERSION)
            put("appVersion", appVersion(context))
            put("createdAt", LocalDateTime.now().format(iso))
            put("prefs", prefsJson)
            put("tables", tablesJson)
            put("counts", countsJson)
            put("checksum", sha256(payload))
        }
    }

    fun counts(context: Context, db: AppDatabase): Counts {
        val tables = TABLES_PARENTS_FIRST.associateWith { table ->
            db.readableDatabase.rawQuery("SELECT COUNT(*) FROM $table", null).use { c ->
                if (c.moveToFirst()) c.getInt(0) else 0
            }
        }
        return Counts(tables, context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).all.size)
    }

    // --------------------------------------------------------------- restore

    /** استرجاع حقيقي: مسح كل حاجة ثم كتابة الملف. مش دمج. */
    fun restore(context: Context, db: AppDatabase, json: JSONObject): RestoreReport {
        val before = counts(context, db)
        val checksumBefore = json.optString("checksum")

        if (json.optString("format") != FORMAT) {
            return RestoreReport(false, "الملف مش نسخة احتياطية من مرصد الذهب.", before, before,
                checksumBefore, "", false)
        }
        val backupVersion = json.optInt("formatVersion", -1)
        if (backupVersion !in 1..FORMAT_VERSION) {
            return RestoreReport(false,
                "نسخة الصيغة في الملف (" + backupVersion + ") مش مدعومة. المتوقع 1 أو " + FORMAT_VERSION + ".",
                before, before, checksumBefore, "", false)
        }
        val prefsJson = json.optJSONObject("prefs") ?: JSONObject()
        val tablesJson = json.optJSONObject("tables") ?: JSONObject()
        val countsJson = json.optJSONObject("counts") ?: JSONObject()

        val actual = sha256(canonical(prefsJson, tablesJson, countsJson))
        if (actual != checksumBefore) {
            return RestoreReport(false,
                "الملف تالف أو متعدّل: البصمة مش مطابقة (متوقع " + checksumBefore.take(12) + "…، موجود " + actual.take(12) + "…). مفيش أي حاجة اتكتبت.",
                before, before, checksumBefore, actual, false)
        }

        // التحقق من الأعداد قبل الكتابة: لو العدد في الملف مش مطابق لعدد الصفوف فعلاً، منكتبش.
        val tablesToRestore = if (backupVersion == 1)
            TABLES_PARENTS_FIRST.filter { it != "analysis_records" }
        else TABLES_PARENTS_FIRST
        tablesToRestore.forEach { table ->
            val declared = countsJson.optInt(table, -1)
            val inFile = tablesJson.optJSONArray(table)?.length() ?: 0
            if (declared != inFile) {
                return RestoreReport(false,
                    "عدد صفوف «$table» في الملف ($inFile) مش مطابق للمعلن ($declared). مفيش أي حاجة اتكتبت.",
                    before, before, checksumBefore, actual, false)
            }
        }

        val dbw = db.writableDatabase
        dbw.beginTransaction()
        try {
            // مسح الأولاد قبل الآباء
            tablesToRestore.reversed().forEach { table -> dbw.delete(table, "1", null) }
            // النسخة القديمة لا تحتوي سجل التحليل؛ لا نمسح أي سجل موجود عند استيرادها.
            tablesToRestore.forEach { table ->
                val rows = tablesJson.optJSONArray(table) ?: JSONArray()
                for (i in 0 until rows.length()) {
                    dbw.insertOrThrow(table, null, jsonToValues(rows.getJSONObject(i)))
                }
            }
            dbw.setTransactionSuccessful()
        } catch (e: Throwable) {
            return RestoreReport(false, "فشل الاسترجاع: " + (e.message ?: "خطأ غير معروف") + " — اترجع كل حاجة زي ما كانت.",
                before, counts(context, db), checksumBefore, actual, false)
        } finally {
            dbw.endTransaction()
        }

        // الإعدادات: مسح المفاتيح اللي عندنا ثم كتابة اللي في الملف
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val editor = prefs.edit()
        prefs.all.keys.forEach { editor.remove(it) }
        prefsJson.keys().forEach { k ->
            val entry = prefsJson.optJSONObject(k)
            val type = entry?.optString("type") ?: "string"
            val value = if (entry != null) entry.optString("value") else prefsJson.optString(k)
            when (type) {
                "long" -> value.toLongOrNull()?.let { editor.putLong(k, it) } ?: editor.remove(k)
                "int" -> value.toIntOrNull()?.let { editor.putInt(k, it) } ?: editor.remove(k)
                "float" -> value.toFloatOrNull()?.let { editor.putFloat(k, it) } ?: editor.remove(k)
                "boolean" -> editor.putBoolean(k, value.toBoolean())
                else -> editor.putString(k, value)
            }
        }
        editor.commit()

        val after = counts(context, db)
        val reExported = export(context, db)
        val afterTables = reExported.optJSONObject("tables") ?: JSONObject()
        val afterCounts = reExported.optJSONObject("counts") ?: JSONObject()
        if (backupVersion == 1) {
            afterTables.remove("analysis_records")
            afterCounts.remove("analysis_records")
        }
        val checksumAfter = sha256(
            canonical(
                reExported.optJSONObject("prefs") ?: JSONObject(),
                afterTables,
                afterCounts
            )
        )
        val identical = checksumAfter == checksumBefore
        return RestoreReport(
            ok = identical,
            message = if (identical) "الاسترجاع كامل ومطابق للملف بالبصمة."
            else "اتكتبت البيانات، لكن البصمة بعد الاسترجاع مش مطابقة — راجع الأعداد.",
            before = before,
            after = after,
            checksumBefore = checksumBefore,
            checksumAfter = checksumAfter,
            identical = identical
        )
    }

    // ---------------------------------------------------------------- helpers

    private fun prefType(v: Any?): String = when (v) {
        is Long -> "long"
        is Int -> "int"
        is Float -> "float"
        is Boolean -> "boolean"
        else -> "string"
    }

    private fun appVersion(context: Context): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: ""
    }.getOrDefault("")

    private fun rowToJson(c: Cursor): JSONObject {
        val o = JSONObject()
        for (i in 0 until c.columnCount) {
            val name = c.getColumnName(i)
            when (c.getType(i)) {
                Cursor.FIELD_TYPE_NULL -> o.put(name, JSONObject.NULL)
                Cursor.FIELD_TYPE_INTEGER -> o.put(name, c.getLong(i))
                Cursor.FIELD_TYPE_FLOAT -> o.put(name, c.getDouble(i))
                else -> o.put(name, c.getString(i) ?: "")
            }
        }
        return o
    }

    private fun jsonToValues(o: JSONObject): android.content.ContentValues {
        val cv = android.content.ContentValues()
        o.keys().forEach { k ->
            when (val v = o.get(k)) {
                is Int -> cv.put(k, v)
                is Long -> cv.put(k, v)
                is Double -> cv.put(k, v)
                is Boolean -> cv.put(k, if (v) 1 else 0)
                JSONObject.NULL -> cv.putNull(k)
                else -> cv.put(k, v.toString())
            }
        }
        return cv
    }

    /** تمثيل ثابت (مرتّب) للمحتوى، عشان البصمة تبقى قابلة للتكرار. */
    private fun canonical(prefs: JSONObject, tables: JSONObject, counts: JSONObject): String {
        val sb = StringBuilder()
        prefs.keys().asSequence().toList().sorted().forEach { k ->
            val e = prefs.optJSONObject(k)
            sb.append("p|").append(k).append('|')
                .append(e?.optString("type") ?: "string").append('=')
                .append(e?.optString("value") ?: prefs.optString(k)).append('\n')
        }
        tables.keys().asSequence().toList().sorted().forEach { table ->
            val rows = tables.optJSONArray(table) ?: JSONArray()
            for (i in 0 until rows.length()) {
                val row = rows.optJSONObject(i) ?: continue
                sb.append("t|").append(table).append('|')
                row.keys().asSequence().toList().sorted().forEach { col ->
                    sb.append(col).append('=').append(row.optString(col)).append(';')
                }
                sb.append('\n')
            }
        }
        counts.keys().asSequence().toList().sorted().forEach { k -> sb.append("c|").append(k).append('=').append(counts.optString(k)).append('\n') }
        return sb.toString()
    }

    fun sha256(s: String): String {
        val d = MessageDigest.getInstance("SHA-256").digest(s.toByteArray(Charsets.UTF_8))
        return d.joinToString("") { "%02x".format(it) }
    }
}
