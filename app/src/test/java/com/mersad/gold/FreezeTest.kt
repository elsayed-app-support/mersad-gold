package com.mersad.gold

import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.mersad.gold.analyzer.InvoiceAnalyzer
import com.mersad.gold.data.AppDatabase
import com.mersad.gold.data.InvoiceAnalysisRepository
import com.mersad.gold.domain.DealPassport
import com.mersad.gold.domain.DealPassportBuilder
import com.mersad.gold.domain.PassportMeta
import com.mersad.gold.prices.PriceStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.math.BigDecimal

/**
 * ثبات التحليل المحفوظ: تغيير سعر الجرام بعد الحفظ مايغيّرش أرقام التحليل القديم،
 * والشاشة بتعرض اللي اتحفظ بالحرف مش بتعيد الحساب.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-420dpi")
class FreezeTest {

    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private fun bd(v: String) = BigDecimal(v)

    private fun resultAt(price: String) = InvoiceAnalyzer.analyze(
        ctx,
        listOf(
            InvoiceAnalyzer.ItemInput(
                name = "خاتم نصف جنيه", karat = 21, grossGrams = bd("4"),
                stonesKnown = true, stonesGrams = bd("0"),
                gramPrice = bd(price), workmanshipTotal = bd("1200")
            )
        ),
        statedInvoiceTotal = bd("23814")
    )

    private fun snapshotOf(result: InvoiceAnalyzer.InvoiceResult): String {
        val passport = DealPassportBuilder.build(
            InvoiceAnalyzer.Mode.BUY, result,
            PassportMeta(merchantName = "مجوهرات النور", invoiceNumber = "12345", invoiceDate = "18/12/2026"),
            "2026-12-24 20:00"
        )
        return org.json.JSONObject()
            .put("schema", "mersad-analysis-snapshot/v2")
            .put("passport", passport.serialize())
            .put("mode", "BUY")
            .toString()
    }

    private fun texts(root: View): List<String> {
        val out = ArrayList<String>()
        fun walk(v: View) {
            if (v is TextView) v.text?.toString()?.let { out.add(it) }
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(root)
        return out
    }

    @Test
    fun a_saved_analysis_keeps_its_own_price_after_the_market_price_changes() {
        val repo = InvoiceAnalysisRepository(AppDatabase.get(ctx))
        val original = resultAt("5610")
        val snapshot = snapshotOf(original)
        val id = repo.save("BUY", original.status.name, original.payable.toPlainString(), snapshot)

        PriceStore(ctx).putString("snap", """{"updatedAt":"2026-12-24T21:00:00+02:00","fetchedAt":1798135200000,"gold":{"21":{"sell":"6411"}}}""")

        val loaded = repo.get(id)
        assertNotNull(loaded)
        assertEquals("نفس اللقطة بالحرف", snapshot, loaded!!.snapshotJson)
        assertEquals("الإجمالي المحفوظ ماتغيّرش", original.payable.toPlainString(), loaded.total)

        val passport = DealPassport.deserialize(org.json.JSONObject(loaded.snapshotJson).getString("passport"))
        assertNotNull(passport)
        val text = passport!!.shareText()
        assertTrue("السعر القديم لازم يفضل زي ما هو", text.contains("5610.00"))
        assertFalse("ممنوع يظهر السعر الجديد جوه تحليل قديم", text.contains("6411"))
    }

    @Test
    fun the_passport_screen_shows_the_saved_numbers_not_a_recalculation() {
        val repo = InvoiceAnalysisRepository(AppDatabase.get(ctx))
        val original = resultAt("5610")
        val id = repo.save("BUY", original.status.name, original.payable.toPlainString(), snapshotOf(original))

        PriceStore(ctx).putString("snap", """{"updatedAt":"2026-12-24T21:00:00+02:00","fetchedAt":1798135200000,"gold":{"21":{"sell":"6411"}}}""")

        val intent = android.content.Intent(ctx, com.mersad.gold.ui.DealPassportActivity::class.java)
            .putExtra("recordId", id)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        val a = Robolectric.buildActivity(com.mersad.gold.ui.DealPassportActivity::class.java, intent).setup().get()
        shadowOf(Looper.getMainLooper()).idle()

        val all = texts(a.window.decorView)
        assertTrue("الشاشة لازم تعرض سعر التحليل 5610", all.any { it.contains("5,610.00") || it.contains("5610.00") })
        assertFalse("الشاشة ممنوع تعرض السعر الجديد 6411", all.any { it.contains("6,411.00") || it.contains("6411") })
    }

    @Test
    fun editing_prices_does_not_touch_any_saved_record() {
        val repo = InvoiceAnalysisRepository(AppDatabase.get(ctx))
        val a = resultAt("5610")
        val b = resultAt("6411")
        val idA = repo.save("BUY", a.status.name, a.payable.toPlainString(), snapshotOf(a))
        val idB = repo.save("BUY", b.status.name, b.payable.toPlainString(), snapshotOf(b))

        val loadedA = repo.get(idA)!!
        val loadedB = repo.get(idB)!!
        assertTrue(loadedA.snapshotJson.contains("5610"))
        assertTrue(loadedB.snapshotJson.contains("6411"))
        assertFalse("سجل A ماتغيّرش بسبب B", loadedA.snapshotJson == loadedB.snapshotJson)
    }
}
