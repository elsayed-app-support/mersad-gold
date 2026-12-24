package com.mersad.gold

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.mersad.gold.data.AppDatabase
import com.mersad.gold.data.InvoiceAnalysisRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * D1 — جواز الصفقة بيتحفظ مرة واحدة: نفس اللقطة مش بتعمل سجل مكرر،
 * حتى لو المستخدم ضغط «حفظ» تاني بعد ما أندرويد قتل العملية.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SaveIdempotencyTest {

    private val ctx: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun the_same_snapshot_is_found_instead_of_saved_again() {
        val repo = InvoiceAnalysisRepository(AppDatabase.get(ctx))
        val snapshot = """{"schema":"mersad-analysis-snapshot/v2","passport":"V|1","mode":"BUY"}"""

        assertNull(repo.findBySnapshot(snapshot))
        val first = repo.save("BUY", "COMPLETE", "23646", snapshot)
        assertEquals(first, repo.findBySnapshot(snapshot))
    }

    @Test
    fun a_different_snapshot_is_a_different_passport() {
        val repo = InvoiceAnalysisRepository(AppDatabase.get(ctx))
        val a = repo.save("BUY", "COMPLETE", "100", """{"snapshot":"a"}""")
        val b = repo.save("BUY", "COMPLETE", "200", """{"snapshot":"b"}""")
        assertEquals(a, repo.findBySnapshot("""{"snapshot":"a"}"""))
        assertEquals(b, repo.findBySnapshot("""{"snapshot":"b"}"""))
        assertNotEquals("لقطتين مختلفتين = جوازين", a, b)
    }

    @Test
    fun a_saved_passport_survives_and_keeps_its_snapshot() {
        val repo = InvoiceAnalysisRepository(AppDatabase.get(ctx))
        val snapshot = """{"schema":"mersad-analysis-snapshot/v2","passport":"V|1"}"""
        val id = repo.save("SELL", "COMPLETE", "5000", snapshot)
        val loaded = repo.get(id)
        assertNotNull(loaded)
        assertEquals(snapshot, loaded!!.snapshotJson)
        assertEquals("SELL", loaded.mode)
    }
}
