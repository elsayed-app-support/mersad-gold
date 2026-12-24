package com.mersad.gold

import android.content.ComponentName
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.mersad.gold.prices.Quote
import com.mersad.gold.prices.Snapshot
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** بيتحقق من حاجتين: كشف المصدر الواقف، وإن «فحص الأزرار» بيشوف شاشات التطبيق نفسه. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PriceSourceTest {

    private fun snap(updatedAt: String?) = Snapshot(
        gold = mapOf("21" to Quote("21", "21", BigDecimal("5615"))),
        silver = emptyMap(),
        updatedAt = updatedAt,
        fetchedAt = System.currentTimeMillis(),
        origin = "daha"
    )

    @Test
    fun old_source_is_stale() {
        assertTrue("آخر تحديث 23 ديسمبر 22:47 لازم يتعتبر واقف", snap("2026-12-23 22:47:23").isStale)
    }

    @Test
    fun fresh_source_is_not_stale() {
        val now = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
        assertFalse("آخر تحديث دلوقتي مش واقف", snap(now).isStale)
    }

    @Test
    fun missing_timestamp_is_stale() {
        assertTrue(snap(null).isStale)
    }

    @Test
    fun buttons_check_can_see_own_activities() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val screens = listOf(
            com.mersad.gold.ui.PricesActivity::class.java.name,
            com.mersad.gold.ui.ZakatActivity::class.java.name,
            com.mersad.gold.ui.PrivacyActivity::class.java.name,
            com.mersad.gold.ui.AboutActivity::class.java.name,
            com.mersad.gold.ui.InvoiceFormActivity::class.java.name,
            com.mersad.gold.ui.BackupActivity::class.java.name
        )
        screens.forEach { cls ->
            val info = ctx.packageManager.getActivityInfo(ComponentName(ctx.packageName, cls), 0)
            assertNotNull("الشاشة $cls لازم تكون مسجّلة", info)
        }
    }
}
