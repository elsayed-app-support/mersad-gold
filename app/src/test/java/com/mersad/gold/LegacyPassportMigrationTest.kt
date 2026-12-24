package com.mersad.gold

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.mersad.gold.data.AppDatabase
import com.mersad.gold.data.LegacyPassportMigration
import com.mersad.gold.data.Schema
import com.mersad.gold.domain.DealPassport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.json.JSONObject

/**
 * ترحيل الجوازات القديمة: الأرقام تفضل زي ما هي، والسجل القديم مايتحذفش،
 * والترحيل مايتكررش لو اشتغل مرتين.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LegacyPassportMigrationTest {

    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    private fun freshDbWithOldPassport(): AppDatabase {
        runCatching {
            val f = AppDatabase::class.java.getDeclaredField("instance")
            f.isAccessible = true
            (f.get(null) as? AppDatabase)?.close()
            f.set(null, null)
        }
        val file = ctx.getDatabasePath(Schema.DB_NAME)
        file.parentFile?.mkdirs()
        if (file.exists()) file.delete()
        val raw = SQLiteDatabase.openOrCreateDatabase(file, null)
        Schema.DDL.forEach { raw.execSQL(it) }
        raw.execSQL("INSERT INTO merchants(id,name,created_at) VALUES(1,'محل النور','2026-12-01T10:00:00')")
        raw.execSQL(
            "INSERT INTO invoices(id,merchant_id,invoice_number,issued_at,total_due,completeness,created_at,updated_at) " +
                "VALUES(1,1,'INV-9','2026-12-18','61750','COMPLETE','2026-12-18T10:00:00','2026-12-18T10:00:00')"
        )
        raw.execSQL(
            "INSERT INTO deal_passports(id,invoice_id,issued_at,completeness,payload_json,created_at) " +
                "VALUES(1,1,'2026-12-18 11:00','COMPLETE','{\"old\":\"payload\"}','2026-12-18T11:00:00')"
        )
        raw.version = Schema.DB_VERSION
        raw.close()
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

    private fun count(db: AppDatabase, sql: String): Int =
        db.readableDatabase.rawQuery(sql, null).use { it.moveToFirst(); it.getInt(0) }

    @Test
    fun the_old_passport_moves_into_the_new_log_with_its_own_numbers() {
        val db = freshDbWithOldPassport()
        val r = LegacyPassportMigration.migrate(db)
        assertEquals(1, r.found)
        assertEquals(1, r.inserted)
        assertEquals(1, count(db, "SELECT COUNT(*) FROM analysis_records"))

        val snap = db.readableDatabase.rawQuery(
            "SELECT snapshot_json, total, created_at FROM analysis_records LIMIT 1", null
        ).use { c -> c.moveToFirst(); Triple(c.getString(0), c.getString(1), c.getString(2)) }
        assertEquals("الإجمالي القديم زي ما هو", "61750", snap.second)
        assertEquals("تاريخ الإصدار القديم زي ما هو", "2026-12-18 11:00", snap.third)

        val json = JSONObject(snap.first)
        assertNotNull("فيه علامة الترحيل", json.opt(LegacyPassportMigration.MARKER))
        val passport = DealPassport.deserialize(json.optString("passport"))
        assertNotNull("الجواز القديم بيتقرا في الشاشة الجديدة", passport)
        assertTrue("فيه اسم المحل", passport!!.meta.any { it.value.contains("محل النور") })
    }

    @Test
    fun running_the_migration_twice_does_not_duplicate_anything() {
        val db = freshDbWithOldPassport()
        LegacyPassportMigration.migrate(db)
        val second = LegacyPassportMigration.migrate(db)
        assertEquals(0, second.inserted)
        assertEquals(1, second.skipped)
        assertEquals(1, count(db, "SELECT COUNT(*) FROM analysis_records"))
    }

    @Test
    fun the_old_table_is_not_deleted_or_emptied() {
        val db = freshDbWithOldPassport()
        LegacyPassportMigration.migrate(db)
        assertEquals("الصف القديم لسه موجود", 1, count(db, "SELECT COUNT(*) FROM deal_passports"))
    }
}
