package com.mersad.gold

import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.mersad.gold.prices.GoldJsonParser
import com.mersad.gold.util.DateText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * ١) كل عرض تاريخ/وقت/رقم إصدار لازم يتعزل اتجاهيًا — فحص واحد على مستوى الشاشات.
 * ٢) إسناد جراماتي لازم يظهر مع الأرقام، ويقول «غير مؤكد» لما الملف يقول كده.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-420dpi")
class DateAndAttributionTest {

    private val ctx: Context = ApplicationProvider.getApplicationContext()

    private val feed = """
    {
      "updated": 1798131588212,
      "updatedAt": "2026-12-24T18:59:48+02:00",
      "price_source": "bullion-live",
      "gold24": 6411, "gold21": 5610, "gold18": 4809, "goldPound": 44880,
      "ounceUsd": 3631.96,
      "silver999": 77.0, "silver925": 71.3,
      "silverQuarterKilo": 19250.0, "silverHalfKilo": 38500.0,
      "silverUpdatedAt": "2026-12-23T20:49:03+02:00", "silverStale": true, "silverSource": "dahabalyoum",
      "confirmed": true,
      "details": {"24": {"sell": 6411, "confirmed": true, "confirmed_by": "gramaty"}},
      "sources": {"confirmation": {"name": "gramaty", "ok": true}}
    }
    """

    private fun seed(json: String) {
        val snap = GoldJsonParser.parse(json, System.currentTimeMillis())
        val o = org.json.JSONObject()
        o.put("origin", snap.origin)
        o.put("priceSource", snap.priceSource ?: "")
        o.put("confirmed", snap.confirmed)
        o.put("confirmedBy", snap.confirmedBy ?: "")
        o.put("unconfirmedReason", snap.unconfirmedReason ?: "")
        o.put("silverUpdatedAt", snap.silverUpdatedAt ?: "")
        o.put("silverStale", snap.silverFlaggedStale)
        o.put("silverSource", snap.silverSource ?: "")
        o.put("updatedAt", snap.updatedAt ?: "")
        o.put("fetchedAt", System.currentTimeMillis())
        val g = org.json.JSONObject()
        snap.gold.forEach { (k, q) ->
            g.put(k, org.json.JSONObject().put("sell", q.sell?.toPlainString() ?: "")
                .put("buy", q.buy?.toPlainString() ?: "").put("label", q.label)
                .put("usdOz", q.usdPerOunce?.toPlainString() ?: "").put("estimate", q.isEstimate))
        }
        val si = org.json.JSONObject()
        snap.silver.forEach { (k, q) ->
            si.put(k, org.json.JSONObject().put("sell", q.sell?.toPlainString() ?: "")
                .put("label", q.label).put("estimate", q.isEstimate))
        }
        o.put("gold", g)
        o.put("silver", si)
        ctx.getSharedPreferences("mersad_prices_v1", Context.MODE_PRIVATE).edit()
            .putString("snap", o.toString()).putLong("last_fetch", System.currentTimeMillis()).apply()
    }

    @Test
    fun a_date_is_isolated_so_it_does_not_flip_in_arabic() {
        val out = DateText.ltr("2026-12-24 18:59")
        assertTrue(out.startsWith("\u2066"))
        assertTrue(out.endsWith("\u2069"))
        assertTrue(out.contains("2026-12-24 18:59"))
    }

    @Test
    fun a_version_number_is_isolated_too() {
        val out = DateText.ltr("3.0.0 (11)")
        assertTrue("رقم الإصدار بيتقلب كمان", out.startsWith("\u2066") && out.endsWith("\u2069"))
    }

    @Test
    fun plain_arabic_text_is_left_alone() {
        assertEquals("مجوهرات النور", DateText.ltr("مجوهرات النور"))
        assertEquals("", DateText.ltr(null))
    }

    @Test
    fun iso_timestamps_become_a_readable_isolated_date() {
        val out = DateText.iso("2026-12-24T18:59:48+02:00")
        assertTrue(out.contains("2026-12-24 18:59"))
        assertTrue(out.startsWith("\u2066"))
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

    private fun assertNoUnwrappedDates(screen: String, root: View) {
        val datePattern = Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")
        val bad = texts(root).filter { it.contains(datePattern) && !(it.contains('\u2066') && it.contains('\u2069')) }
        assertTrue("$screen: تاريخ من غير عزل اتجاهي → " + bad, bad.isEmpty())
    }

    @Test
    fun the_home_screen_shows_no_unwrapped_date() {
        seed(feed)
        val a = Robolectric.buildActivity(com.mersad.gold.ui.HomeActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        assertNoUnwrappedDates("الرئيسية", a.window.decorView)
    }

    @Test
    fun the_prices_screen_shows_no_unwrapped_date() {
        seed(feed)
        val a = Robolectric.buildActivity(com.mersad.gold.ui.PricesActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        assertNoUnwrappedDates("شاشة الذهب", a.window.decorView)
    }

    @Test
    fun the_gramaty_attribution_is_read_from_the_feed_and_shown_in_arabic() {
        val snap = GoldJsonParser.parse(feed, System.currentTimeMillis())
        assertEquals("gramaty", snap.confirmedBy)
        assertEquals("جراماتي", snap.confirmedByLabel)
        assertEquals("تأكيد الأسعار: جراماتي", snap.attributionLine)
    }

    @Test
    fun an_unconfirmed_feed_says_unconfirmed_instead_of_naming_a_source() {
        val json = feed.replace("\"confirmed\": true", "\"confirmed\": false")
        val snap = GoldJsonParser.parse(json, System.currentTimeMillis())
        assertFalse(snap.confirmed)
        assertEquals("الأسعار غير مؤكدة من مصدر تاني", snap.attributionLine)
    }

    /**
     * بنتحكم في مصدر البيانات نفسه (خطّاف Http) وبنمسح الكاش، فالنسخة اللي بتوصل
     * للشاشة هي الملف اللي إحنا حاطّينه — مفيش طلب شبكة حقيقي يقدر يغيّرها.
     * وبنستنى التحميل الكامل (الخيط + runOnUiThread) قبل ما نassert، مش أول رسم.
     */
    private fun withFeed(body: String, block: () -> Unit) {
        ctx.getSharedPreferences("mersad_prices_v1", Context.MODE_PRIVATE).edit().clear().commit()
        com.mersad.gold.prices.Http.override = { url ->
            if (url.contains("gold.json")) body else throw IllegalStateException("مفيش شبكة في الاختبار")
        }
        try {
            block()
        } finally {
            com.mersad.gold.prices.Http.override = null
        }
    }

    private fun waitForText(a: android.app.Activity, needle: String, ms: Long = 5000): Boolean {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) {
            shadowOf(Looper.getMainLooper()).idle()
            if (texts(a.window.decorView).any { it.contains(needle) }) return true
            Thread.sleep(20)
        }
        shadowOf(Looper.getMainLooper()).idle()
        return texts(a.window.decorView).any { it.contains(needle) }
    }

    @Test
    fun the_attribution_appears_on_the_home_screen_with_the_numbers() {
        withFeed(feed) {
            val c = Robolectric.buildActivity(com.mersad.gold.ui.HomeActivity::class.java).setup()
            val a = c.get()
            assertTrue("سطر الإسناد مش ظاهر في الرئيسية بعد تحميل البيانات. النصوص: " +
                texts(a.window.decorView).take(40),
                waitForText(a, "تأكيد الأسعار: جراماتي"))
            c.destroy()
        }
    }

    @Test
    fun the_attribution_appears_on_the_prices_screen() {
        withFeed(feed) {
            val c = Robolectric.buildActivity(com.mersad.gold.ui.PricesActivity::class.java).setup()
            val a = c.get()
            assertTrue("سطر الإسناد مش ظاهر في شاشة الذهب بعد تحميل البيانات. النصوص: " +
                texts(a.window.decorView).take(40),
                waitForText(a, "تأكيد الأسعار: جراماتي"))
            c.destroy()
        }
    }

    @Test
    fun silver_is_read_from_the_feed_instead_of_an_empty_map() {
        val snap = GoldJsonParser.parse(feed, System.currentTimeMillis())
        assertEquals(0, java.math.BigDecimal("77.0").compareTo(snap.silver("999")))
        assertEquals(0, java.math.BigDecimal("71.3").compareTo(snap.silver("925")))
        assertEquals(4, snap.silver.size)
        assertTrue(snap.silverIsStale)
    }
}
