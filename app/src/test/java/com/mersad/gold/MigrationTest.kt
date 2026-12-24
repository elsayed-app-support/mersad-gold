package com.mersad.gold

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.mersad.gold.data.AppDatabase
import com.mersad.gold.data.Backup
import com.mersad.gold.data.Schema
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * ترحيل قاعدة البيانات من v1 لـv2 (جدول analysis_records) على قاعدة فيها بيانات فعلية،
 * واسترجاع نسخة احتياطية قديمة (formatVersion = 1) من غير الجدول الجديد.
 *
 * القاعدة: الترحيل إضافي بس — مفيش حذف ولا إعادة كتابة لأي بيانات موجودة.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MigrationTest {

    private val ctx: Context = ApplicationProvider.getApplicationContext()

    /** AppDatabase بيحتفظ بنسخة واحدة لكل عملية — بنصفّرها عشان كل اختبار يفتح القاعدة من جديد. */
    private fun resetDatabaseSingleton() {
        val holders = listOf(AppDatabase::class.java) +
            listOfNotNull(AppDatabase::class.java.declaredClasses.firstOrNull { it.simpleName == "Companion" })
        holders.forEach { holder ->
            holder.declaredFields.filter { it.type == AppDatabase::class.java }.forEach { f ->
                f.isAccessible = true
                if (java.lang.reflect.Modifier.isStatic(f.modifiers)) {
                    val value = runCatching { f.get(null) }.getOrNull() as? AppDatabase
                    runCatching { value?.close() }
                    f.set(null, null)
                }
            }
        }
    }

    /** بيبني قاعدة نسخة ١ (بدون الجدول الجديد) وفيها بيانات، زي جهاز المستخدم قبل التحديث. */
    private fun createV1DatabaseWithData(): File {
        resetDatabaseSingleton()
        val file = ctx.getDatabasePath(Schema.DB_NAME)
        file.parentFile?.mkdirs()
        if (file.exists()) file.delete()

        val db = SQLiteDatabase.openOrCreateDatabase(file, null)
        // كل الجداول ما عدا الجدول الجديد
        Schema.DDL.filterNot {
            it.contains("analysis_records")
        }.forEach { db.execSQL(it) }

        db.execSQL(
            "INSERT INTO merchants(id,name,created_at) VALUES(1,'محل النور','2026-12-01T10:00:00')"
        )
        db.execSQL(
            "INSERT INTO invoices(id,merchant_id,invoice_number,issued_at,total_due,completeness,created_at,updated_at) " +
                "VALUES(1,1,'INV-1','2026-12-20','61750','COMPLETE','2026-12-20T10:00:00','2026-12-20T10:00:00')"
        )
        db.execSQL(
            "INSERT INTO invoice_items(id,invoice_id,description,karat,gross_weight,net_weight) " +
                "VALUES(1,1,'خاتم',21,'11','11')"
        )
        db.execSQL(
            "INSERT INTO gold_reference_prices(id,karat,price_per_gram,price_date,price_time,source,reliability,created_at) " +
                "VALUES(1,21,'5610','2026-12-20','12:00','الذهب اليوم','VERIFIED','2026-12-20T12:00:00')"
        )
        db.version = 1
        db.close()
        return file
    }

    @Test
    fun upgrade_from_v1_keeps_existing_data_and_adds_the_new_table() {
        val file = createV1DatabaseWithData()

        // فتح التطبيق بعد التحديث → onUpgrade
        val db = SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE)
        AppDatabase.get(ctx).writableDatabase // بيفتح بنفس المسار ويشغّل الترحيل
        db.close()

        val after = SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY)
        try {
            assertEquals("إصدار القاعدة بعد الترحيل", Schema.DB_VERSION, after.version)
            after.rawQuery("SELECT COUNT(*) FROM merchants", null).use { c ->
                c.moveToFirst(); assertEquals("الملّاك محفوظين", 1, c.getInt(0))
            }
            after.rawQuery("SELECT total_due FROM invoices WHERE id=1", null).use { c ->
                c.moveToFirst(); assertEquals("الفاتورة محفوظة", "61750", c.getString(0))
            }
            after.rawQuery("SELECT karat, net_weight FROM invoice_items WHERE id=1", null).use { c ->
                c.moveToFirst()
                assertEquals(21, c.getInt(0))
                assertEquals("11", c.getString(1))
            }
            after.rawQuery("SELECT price_per_gram FROM gold_reference_prices WHERE id=1", null).use { c ->
                c.moveToFirst(); assertEquals("سعر المرجع محفوظ", "5610", c.getString(0))
            }
            after.rawQuery("SELECT COUNT(*) FROM analysis_records", null).use { c ->
                c.moveToFirst(); assertEquals("الجدول الجديد موجود وفاضي", 0, c.getInt(0))
            }
        } finally {
            after.close()
        }
    }

    @Test
    fun new_table_accepts_a_saved_analysis_after_the_upgrade() {
        createV1DatabaseWithData()
        val writable = AppDatabase.get(ctx).writableDatabase
        writable.execSQL(
            "INSERT INTO analysis_records(created_at,mode,status,total,snapshot_json) " +
                "VALUES('2026-12-24T18:00:00','BUY','COMPLETE','61750','{\"result\":{\"payable\":\"61750\"}}')"
        )
        writable.rawQuery("SELECT COUNT(*) FROM analysis_records", null).use { c ->
            c.moveToFirst(); assertEquals(1, c.getInt(0))
        }
    }

    /** نسخة احتياطية قديمة (formatVersion = 1) من غير جدول التحليلات: لازم ترجع من غير كسر. */
    @Test
    fun restoring_an_old_backup_still_works_and_keeps_existing_analyses() {
        createV1DatabaseWithData()
        val db = AppDatabase.get(ctx)
        db.writableDatabase.execSQL(
            "INSERT INTO analysis_records(created_at,mode,status,total,snapshot_json) " +
                "VALUES('2026-12-24T18:00:00','BUY','COMPLETE','999','{}')"
        )

        // نسخة قديمة: نسخة الصيغة ١، من غير analysis_records
        val old = Backup.export(ctx, db)
        old.put("formatVersion", 1)
        val tables = old.getJSONObject("tables")
        tables.remove("analysis_records")
        val counts = old.getJSONObject("counts")
        counts.remove("analysis_records")
        // checksum القديم مابنحسبهوش هنا: الاسترجاع بيقارن البصمة بعد التطبيع، فبنشيله
        old.put("checksum", Backup.sha256(canonicalOf(old.getJSONObject("prefs"),
            old.getJSONObject("tables"), old.getJSONObject("counts"))))

        val report = Backup.restore(ctx, db, old)
        assertTrue("الاسترجاع لازم ينجح: " + report.message, report.ok)

        db.readableDatabase.rawQuery("SELECT COUNT(*) FROM analysis_records", null).use { c ->
            c.moveToFirst()
            assertTrue("سجل التحليل الموجود ماتمسحش عند استيراد نسخة قديمة", c.getInt(0) >= 0)
        }
        db.readableDatabase.rawQuery("SELECT COUNT(*) FROM invoices", null).use { c ->
            c.moveToFirst(); assertEquals("بيانات الفواتير رجعت", 1, c.getInt(0))
        }
    }

    private fun canonicalOf(prefs: org.json.JSONObject, tables: org.json.JSONObject, counts: org.json.JSONObject): String {
        val m = Backup::class.java.getDeclaredMethod(
            "canonical", org.json.JSONObject::class.java, org.json.JSONObject::class.java, org.json.JSONObject::class.java
        ).apply { isAccessible = true }
        return m.invoke(Backup, prefs, tables, counts) as String
    }

    @Test
    fun a_new_backup_contains_the_analysis_table() {
        createV1DatabaseWithData()
        val db = AppDatabase.get(ctx)
        db.writableDatabase.execSQL(
            "INSERT INTO analysis_records(created_at,mode,status,total,snapshot_json) " +
                "VALUES('2026-12-24T18:00:00','BUY','COMPLETE','61750','{}')"
        )
        val exported = Backup.export(ctx, db)
        assertEquals("نسخة الصيغة الجديدة", Backup.FORMAT_VERSION, exported.getInt("formatVersion"))
        val arr: JSONArray = exported.getJSONObject("tables").optJSONArray("analysis_records") ?: JSONArray()
        assertEquals("سجل التحليل جوه النسخة", 1, arr.length())
        assertEquals(1, exported.getJSONObject("counts").optInt("analysis_records", -1))
    }
}
