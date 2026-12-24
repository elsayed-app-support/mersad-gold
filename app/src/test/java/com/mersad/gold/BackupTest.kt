package com.mersad.gold

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.mersad.gold.data.AppDatabase
import com.mersad.gold.data.Backup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.json.JSONObject

/**
 * الاختبار اللي بيهم: تصدير → مسح → استرجاع → مقارنة الأعداد والقيم.
 * بيشتغل على قاعدة بيانات وإعدادات حقيقية في بيئة JVM.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BackupTest {

    private val ctx: Context get() = ApplicationProvider.getApplicationContext()
    private val prefs get() = ctx.getSharedPreferences(Backup.PREFS_NAME, Context.MODE_PRIVATE)
    private val appDb get() = AppDatabase.get(ctx)
    private val db get() = appDb.writableDatabase

    private fun seed() {
        wipe()
        prefs.edit()
            .putString("wallet", """[{"id":1,"kind":"gold","karat":21,"grams":"20","cost":"110000"}]""")
            .putString("hist_2026-12-21", "21=5790;24=6617;18=4963;usd_g=190.12;origin=daha")
            .putString("hist_2026-12-22", "21=5805;24=6634;18=4977;usd_g=191.40;origin=daha")
            .putString("snap", """{"origin":"daha","updatedAt":"2026-12-22 09:00:00","gold":{"21":{"sell":"5805"}}}""")
            .putLong("last_fetch", 1766400000000L)
            .putString("last_update_check", "2026-12-22 09:05")
            .commit()

        db.execSQL("INSERT INTO merchants(id,name,created_at) VALUES(1,'محل الفؤاد','2026-12-21T10:00:00')")
        db.execSQL(
            "INSERT INTO invoices(id,merchant_id,merchant_name,invoice_number,total_due,created_at,updated_at) " +
                "VALUES(1,1,'محل الفؤاد','INV-77','61750','2026-12-21T10:00:00','2026-12-21T10:00:00')"
        )
        db.execSQL(
            "INSERT INTO invoice_items(id,invoice_id,description,karat,pieces,gross_weight) " +
                "VALUES(1,1,'خاتم',21,1,'10')"
        )
        db.execSQL(
            "INSERT INTO invoice_adjustments(id,invoice_id,type,label,amount,known) " +
                "VALUES(1,1,'FEES','رسوم','150',1)"
        )
        db.execSQL(
            "INSERT INTO gold_reference_prices(id,karat,price_per_gram,price_date,price_time,source,reliability,created_at) " +
                "VALUES(1,21,'5800','2026-12-21','12:00','الذهب اليوم','VERIFIED','2026-12-21T12:00:00')"
        )
        db.execSQL(
            "INSERT INTO analysis_records(id,created_at,mode,status,total,snapshot_json) " +
                "VALUES(1,'2026-12-21T11:30:00','BUY','COMPLETE','61750','{\"result\":{\"payable\":\"61750\"}}')"
        )
        db.execSQL(
            "INSERT INTO deal_passports(id,invoice_id,issued_at,completeness,payload_json,created_at) " +
                "VALUES(1,1,'2026-12-21T11:00:00','COMPLETE','{}','2026-12-21T11:00:00')"
        )
    }

    private fun wipe() {
        listOf(
            "merchants", "invoices", "invoice_items", "extracted_invoice_fields", "invoice_adjustments",
            "gold_reference_prices", "workmanship_calculations", "local_market_comparisons",
            "transactions", "deal_passports", "audit_logs", "analysis_records"
        ).forEach { db.delete(it, "1", null) }
        prefs.edit().clear().commit()
    }

    @Test
    fun export_wipe_restore_is_identical() {
        seed()
        val before = Backup.counts(ctx, appDb)
        val exported = Backup.export(ctx, appDb)
        val checksum = exported.optString("checksum")

        assertTrue("البصمة لازم تكون ٦٤ حرف", checksum.length == 64)
        assertEquals("عدد الفواتير قبل التصدير", 1, before.tables["invoices"])
        assertEquals("عدد القطع", 1, before.tables["invoice_items"])
        assertEquals("سجل التحليل", 1, before.tables["analysis_records"])
        assertEquals("مفاتيح الإعدادات", 6, before.prefs)

        wipe()
        val wiped = Backup.counts(ctx, appDb)
        assertEquals("بعد المسح مفيش صفوف", 0, wiped.totalRows)
        assertEquals("بعد المسح مفيش إعدادات", 0, wiped.prefs)

        val report = Backup.restore(ctx, appDb, exported)
        println("RESTORE before=" + report.before.summary())
        println("RESTORE after =" + report.after.summary())
        println("RESTORE checksumBefore=" + report.checksumBefore)
        println("RESTORE checksumAfter =" + report.checksumAfter)
        println("RESTORE identical=" + report.identical)

        assertTrue("الاسترجاع لازم ينجح: " + report.message, report.ok)
        assertTrue("البصمة بعد الاسترجاع لازم تطابق قبل التصدير", report.identical)
        assertEquals(before.tables, report.after.tables)
        assertEquals(before.prefs, report.after.prefs)

        // القيم نفسها، مش الأعداد بس
        db.rawQuery("SELECT merchant_name, total_due FROM invoices WHERE id=1", null).use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("محل الفؤاد", c.getString(0))
            assertEquals("61750", c.getString(1))
        }
        db.rawQuery("SELECT gross_weight, karat FROM invoice_items WHERE invoice_id=1", null).use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("10", c.getString(0))
            assertEquals(21, c.getInt(1))
        }
        assertEquals(
            """[{"id":1,"kind":"gold","karat":21,"grams":"20","cost":"110000"}]""",
            prefs.getString("wallet", null)
        )
        assertEquals("21=5805;24=6634;18=4977;usd_g=191.40;origin=daha", prefs.getString("hist_2026-12-22", null))
        assertEquals(1766400000000L, prefs.getLong("last_fetch", 0))
        db.rawQuery("SELECT snapshot_json FROM analysis_records WHERE id=1", null).use { c ->
            assertTrue(c.moveToFirst())
            assertTrue(c.getString(0).contains("61750"))
        }
    }

    @Test
    fun tampered_file_is_refused_and_nothing_is_written() {
        seed()
        val exported = Backup.export(ctx, appDb)
        // تعديل صامت في صف: تغيير الإجمالي من غير تحديث البصمة
        exported.getJSONObject("tables").getJSONArray("invoices").getJSONObject(0).put("total_due", "1")
        wipe()
        db.execSQL("INSERT INTO merchants(id,name,created_at) VALUES(9,'موجود قبل الاسترجاع','2026-12-23T00:00:00')")

        val report = Backup.restore(ctx, appDb, exported)
        assertFalse("الملف المتعدّل لازم يترفض", report.ok)
        assertTrue(report.message.contains("البصمة"))
        // البيانات اللي كانت موجودة قبل المحاولة فضلت زي ما هي
        db.rawQuery("SELECT name FROM merchants WHERE id=9", null).use { c ->
            assertTrue("المكتوب قبل المحاولة لازم يفضل", c.moveToFirst())
            assertEquals("موجود قبل الاسترجاع", c.getString(0))
        }
        assertEquals("مفيش فواتير اتكتبت", 0, count("invoices"))
    }

    @Test
    fun wrong_format_is_refused() {
        seed()
        val junk = JSONObject().put("format", "something-else").put("formatVersion", 1)
        val report = Backup.restore(ctx, appDb, junk)
        assertFalse(report.ok)
        assertEquals("البيانات الأصلية ما اتلمستش", 1, count("invoices"))
    }

    private fun count(table: String): Int = db.rawQuery("SELECT COUNT(*) FROM $table", null).use {
        if (it.moveToFirst()) it.getInt(0) else 0
    }
}
