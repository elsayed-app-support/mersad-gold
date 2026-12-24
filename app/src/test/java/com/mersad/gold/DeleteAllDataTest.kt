package com.mersad.gold

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.mersad.gold.data.AppDatabase
import com.mersad.gold.data.InvoiceAnalysisRepository
import com.mersad.gold.data.UserDataWipe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * C1 — «حذف كل بياناتي» بيتأكد إن مفيش أثر بيفضل على الجهاز.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DeleteAllDataTest {

    private val ctx: Context = ApplicationProvider.getApplicationContext()

    private fun prefs() = ctx.getSharedPreferences(UserDataWipe.PREFS_NAME, Context.MODE_PRIVATE)

    @Test
    fun everything_on_the_device_is_gone_after_the_wipe() {
        // إعدادات وأرقام المستخدم
        prefs().edit()
            .putString("wallet", """[{"id":1,"kind":"gold","karat":21,"grams":"20"}]""")
            .putString("snap", """{"origin":"goldjson","gold":{"21":{"sell":"5610"}}}""")
            .putLong("last_fetch", 1766000000000L)
            .putString("last_update_check", "2026-12-24")
            .putString("invoice_draft", """{"rows":[]}""")
            .apply()

        // سجل تحليلات (فيه جواز صفقة)
        val db = AppDatabase.get(ctx)
        InvoiceAnalysisRepository(db).save("BUY", "COMPLETE", "23646", """{"schema":"mersad-analysis-snapshot/v2","passport":"V|1"}""")
        assertTrue(InvoiceAnalysisRepository(db).list().isNotEmpty())

        // صور الفواتير وكاش الكاميرا
        val invoicesDir = File(ctx.filesDir, "invoices").apply { mkdirs() }
        File(invoicesDir, "invoice_1.jpg").writeText("x")
        val cameraDir = File(ctx.cacheDir, "camera").apply { mkdirs() }
        File(cameraDir, "shot.jpg").writeText("x")

        UserDataWipe.wipe(db, prefs(), ctx.filesDir, ctx.cacheDir)

        assertEquals("مفيش ولا إعداد فاضل", 0, prefs().all.size)
        assertTrue("سجل التحليلات لازم يتمسح", InvoiceAnalysisRepository(db).list().isEmpty())
        assertFalse("صور الفواتير لازم تتمسح", invoicesDir.exists())
        assertFalse("كاش الكاميرا لازم يتمسح", cameraDir.exists())
    }

    @Test
    fun wiping_twice_does_not_fail() {
        val db = AppDatabase.get(ctx)
        UserDataWipe.wipe(db, prefs(), ctx.filesDir, ctx.cacheDir)
        UserDataWipe.wipe(db, prefs(), ctx.filesDir, ctx.cacheDir)
        assertEquals(0, prefs().all.size)
    }
}
