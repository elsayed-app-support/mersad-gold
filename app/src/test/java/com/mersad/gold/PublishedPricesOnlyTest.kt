package com.mersad.gold

import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * قرار المستخدم: «كل الأسعار تكون بسعر السوق» — يعني منشورة من المصدر، مش محسوبة.
 * الاختبارات دي بتتحقق من تلات حاجات: مفيش أي رقم محسوب، الأوزان اللي المصدر مش
 * ناشرها بتتعرض «—»، والفضة اتشالت من الواجهة.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-420dpi")
class PublishedPricesOnlyTest {

    private fun seed(json: String) {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val snap = com.mersad.gold.prices.GoldJsonParser.parse(json, System.currentTimeMillis())
        val o = org.json.JSONObject()
        o.put("origin", snap.origin)
        o.put("priceSource", snap.priceSource ?: "")
        o.put("confirmed", snap.confirmed)
        o.put("confirmedBy", snap.confirmedBy ?: "")
        o.put("unconfirmedReason", snap.unconfirmedReason ?: "")
        o.put("updatedAt", snap.updatedAt ?: "")
        o.put("fetchedAt", System.currentTimeMillis())
        o.put("usdPerGram21", snap.usdPerGram21?.toPlainString() ?: "")
        val g = org.json.JSONObject()
        snap.gold.forEach { (k, q) ->
            g.put(k, org.json.JSONObject().put("sell", q.sell?.toPlainString() ?: "")
                .put("buy", q.buy?.toPlainString() ?: "").put("label", q.label))
        }
        o.put("gold", g)
        val b = org.json.JSONObject()
        snap.bars.forEach { (k, bar) ->
            b.put(k, org.json.JSONObject().put("price_from", bar.priceFrom?.toPlainString() ?: "")
                .put("label", bar.label))
        }
        o.put("bars", b)
        ctx.getSharedPreferences("mersad_prices_v1", Context.MODE_PRIVATE).edit()
            .putString("snap", o.toString()).putLong("last_fetch", System.currentTimeMillis()).commit()
    }

    /** نفس شكل gold.json الجديد: نصف وربع منشورين، سبيكة ١٠ جم بس، ومفيش فضة. */
    private val feed = """
    {"updated":1798233900613,"updatedAt":"2026-12-26T10:46:00+02:00","price_source":"bullion-live",
     "gold24":6434,"gold21":5630,"gold18":4826,"goldPound":45040,
     "goldHalfPound":22520,"goldQuarterPound":11260,
     "usdGoldDollar":54.02,"usdPerGram21":104.22,
     "confirmed":true,"published_only":true,
     "bars":{"10g":{"price_from":64940,"currency":"EGP","karat":24,
       "label":"سبيكة ١٠ جرام — «من 64,940 ج»","source":"goldbullioneg"}}}
    """

    private fun texts(root: View): List<String> {
        val out = ArrayList<String>()
        fun walk(v: View) {
            if (v is TextView) out.add(v.text?.toString() ?: "")
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(root)
        return out
    }

    private fun screen(cls: Class<out android.app.Activity>): List<String> {
        val c = Robolectric.buildActivity(cls).create()
        val a = c.get()
        shadowOf(Looper.getMainLooper()).idle()
        val t = texts(a.window.decorView)
        c.destroy()
        return t
    }

    @Test
    fun the_prices_screen_has_no_computed_section_and_no_silver() {
        seed(feed)
        val t = screen(com.mersad.gold.ui.PricesActivity::class.java)
        assertTrue("لسه فيه قسم محسوب: " + t.filter { it.contains("محسوب") }, t.none { it.contains("أرقام محسوبة") && !it.contains("مش محسوبة") })
        assertTrue("لسه فيه فضة في شاشة الأسعار: " + t.filter { it.contains("فضة") }, t.none { it.contains("فضة") })
    }

    @Test
    fun half_and_quarter_pounds_come_from_the_published_fields() {
        seed(feed)
        val t = screen(com.mersad.gold.ui.PricesActivity::class.java)
        assertTrue("نصف الجنيه المنشور مش ظاهر: $t", t.any { it.contains("22,520") })
        assertTrue("ربع الجنيه المنشور مش ظاهر: $t", t.any { it.contains("11,260") })
    }

    @Test
    fun the_bars_screen_shows_the_published_weight_and_dashes_for_the_rest() {
        seed(feed)
        val t = screen(com.mersad.gold.ui.BarsActivity::class.java)
        assertTrue("سبيكة ١٠ جم المنشورة مش ظاهرة: $t", t.any { it.contains("64,940") })
        assertTrue("لازم أوزان كتير تتعرض «—»", t.count { it == "—" } >= 5)
        assertTrue("ممنوع أي رقم محسوب: " + t.filter { it.contains("محسوب") }, t.none { it.contains("أرقام محسوبة") && !it.contains("مش محسوبة") })
    }

    @Test
    fun the_coins_screen_shows_published_prices_only() {
        seed(feed)
        val t = screen(com.mersad.gold.ui.CoinsActivity::class.java)
        assertTrue("الجنيه المنشور مش ظاهر: $t", t.any { it.contains("45,040") })
        assertTrue("نصف الجنيه المنشور مش ظاهر: $t", t.any { it.contains("22,520") })
        assertTrue("ربع الجنيه المنشور مش ظاهر: $t", t.any { it.contains("11,260") })
        assertTrue("ممنوع أي رقم محسوب: " + t.filter { it.contains("محسوب") }, t.none { it.contains("أرقام محسوبة") && !it.contains("مش محسوبة") })
    }

    @Test
    fun the_silver_screen_says_unavailable_instead_of_a_number() {
        seed(feed)
        val t = screen(com.mersad.gold.ui.SilverActivity::class.java)
        assertTrue("شاشة الفضة لازم تقول إن المصدر مش بينشرها: $t",
            t.any { it.contains("مفيش أرقام فضة") })
        // الشاشة بقت سطر واحد + صف «—» بدل أربع شرطات، والمهم: مفيش أي رقم سعر.
        assertTrue("لازم يبان «—» مش رقم", t.any { it == "—" })
        assertTrue("فيه رقم سعر في شاشة الفضة: " + t.filter { it.matches(Regex(".*\\d{1,3}(,\\d{3})+.*")) },
            t.none { it.matches(Regex(".*\\d{1,3}(,\\d{3})+.*")) })
    }
}
