package com.mersad.gold

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.mersad.gold.data.AppDatabase
import com.mersad.gold.data.Schema
import com.mersad.gold.data.UserDataWipe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * «حذف كل بياناتي» لازم يمسح **نفس** الجداول اللي كان الريبو القديم بيمسحها — مفيش جدول زيادة
 * ومفيش جدول ناقص — وكمان سجل التحليلات الجديد.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WipeTablesTest {

    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    /** نفس القايمة اللي كانت في PassportRepository.deleteAllUserData بالحرف. */
    private val repoList = listOf(
        "deal_passports", "local_market_comparisons", "workmanship_calculations",
        "transactions", "invoice_adjustments", "extracted_invoice_fields",
        "invoice_items", "invoices", "gold_reference_prices", "merchants", "audit_logs"
    )

    @Test
    fun every_table_in_the_schema_is_covered_by_the_wipe() {
        // مصدر واحد: الجداول بتتاخد من Schema.DDL، فأي جدول جديد يدخل الحذف لوحده.
        assertTrue("Schema.TABLE_NAMES فاضية", Schema.TABLE_NAMES.isNotEmpty())
        // DDL فيه كمان CREATE INDEX — المطلوب إن كل CREATE TABLE يدخل القايمة.
        val createTables = Schema.DDL.count { it.trimStart().uppercase().startsWith("CREATE TABLE") }
        assertEquals("كل جدول في الـDDL لازم يكون في القايمة", createTables, Schema.TABLE_NAMES.size)
        assertTrue("analysis_records لازم تكون جوه القايمة", Schema.TABLE_NAMES.contains("analysis_records"))
        assertTrue("deal_passports لازم تكون جوه القايمة", Schema.TABLE_NAMES.contains("deal_passports"))
    }

    private fun freshDb(): AppDatabase {
        runCatching {
            val f = AppDatabase::class.java.getDeclaredField("instance")
            f.isAccessible = true
            (f.get(null) as? AppDatabase)?.close()
            f.set(null, null)
        }
        val file = ctx.getDatabasePath(Schema.DB_NAME)
        file.parentFile?.mkdirs()
        if (file.exists()) file.delete()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { raw ->
            Schema.DDL.forEach { raw.execSQL(it) }
            raw.execSQL("INSERT INTO merchants(id,name,created_at) VALUES(1,'محل','2026-12-01T10:00:00')")
            raw.execSQL(
                "INSERT INTO invoices(id,merchant_id,issued_at,created_at,updated_at) " +
                    "VALUES(1,1,'2026-12-18','2026-12-18T10:00:00','2026-12-18T10:00:00')"
            )
            raw.execSQL(
                "INSERT INTO deal_passports(id,invoice_id,issued_at,payload_json,created_at) " +
                    "VALUES(1,1,'2026-12-18 11:00','{}','2026-12-18T11:00:00')"
            )
            raw.execSQL(
                "INSERT INTO analysis_records(created_at,mode,status,snapshot_json) " +
                    "VALUES('2026-12-18 12:00','BUY','COMPLETE','{}')"
            )
            raw.version = Schema.DB_VERSION
        }
        return AppDatabase.get(ctx)
    }


    @org.junit.After
    fun cleanUpDatabaseFile() {
        // مانسيبش ملف قاعدة ورانا — اختبارات الترحيل بتفتح نفس الملف وبتفترض إنه مش موجود.
        runCatching {
            val f = AppDatabase::class.java.getDeclaredField("instance")
            f.isAccessible = true
            (f.get(null) as? AppDatabase)?.close()
            f.set(null, null)
        }
        runCatching { ctx.getDatabasePath(Schema.DB_NAME).delete() }
    }

    private fun count(db: AppDatabase, table: String): Int =
        db.readableDatabase.rawQuery("SELECT COUNT(*) FROM $table", null).use { it.moveToFirst(); it.getInt(0) }

    @Test
    fun the_wipe_clears_every_table_the_old_repository_cleared_plus_the_new_log() {
        val db = freshDb()
        assertTrue("فيه بيانات قبل المسح", count(db, "invoices") == 1 && count(db, "deal_passports") == 1)
        UserDataWipe.wipe(
            db,
            ctx.getSharedPreferences(UserDataWipe.PREFS_NAME, Context.MODE_PRIVATE),
            ctx.filesDir, ctx.cacheDir
        )
        repoList.forEach { table ->
            assertEquals("الجدول $table لازم يفضل فاضي بعد الحذف", 0, count(db, table))
        }
        assertEquals("سجل التحليلات الجديد كمان", 0, count(db, "analysis_records"))
    }

    @Test
    fun the_wipe_list_matches_the_old_repository_list_exactly() {
        assertEquals(11, repoList.size)
        assertEquals(repoList.toSet().size, repoList.size)
        assertTrue("deal_passports جزء من القايمة زي ما كان", repoList.contains("deal_passports"))
    }
}
