package com.mersad.gold

import com.mersad.gold.prices.GoldJsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal

/**
 * بيتحقق من قارئ الملف الموحّد gold.json على نفس شكل الرد الحقيقي:
 * كل العيارات (٢٤ · ٢٢ · ٢١ · ١٨ · ١٤) + الجنيه + confirmed=false + السبب بالحرف.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GoldJsonParserTest {

    private fun body(): String =
        javaClass.classLoader!!.getResourceAsStream("gold_feed.json")!!.bufferedReader(Charsets.UTF_8).readText()

    @Test
    fun parses_every_published_karat_and_the_pound() {
        val s = GoldJsonParser.parse(body())
        assertEquals(BigDecimal("6411"), s.gold("24"))
        assertEquals(BigDecimal("5877"), s.gold("22"))
        assertEquals(BigDecimal("5610"), s.gold("21"))
        assertEquals(BigDecimal("4809"), s.gold("18"))
        assertEquals(BigDecimal("3740"), s.gold("14"))
        assertEquals(BigDecimal("44880"), s.gold("pound"))
    }

    @Test
    fun keeps_unconfirmed_flag_and_reason_verbatim() {
        val s = GoldJsonParser.parse(body())
        assertFalse("الملف قال confirmed=false", s.confirmed)
        assertNotNull(s.unconfirmedReason)
        assertTrue("السبب لازم يتحفظ زي ما هو", s.unconfirmedReason!!.contains("جولد بيليون"))
    }

    @Test
    fun reads_source_from_the_file_not_a_constant() {
        val s = GoldJsonParser.parse(body())
        assertEquals("bullion-live", s.priceSource)
        assertEquals("جولد بيليون (Gold Bullion)", s.sourceLabel)
        assertEquals("goldjson", s.origin)
    }

    @Test
    fun buy_price_and_iso_timestamp_are_kept() {
        val s = GoldJsonParser.parse(body())
        assertEquals(BigDecimal("5590"), s.gold["21"]?.buy)
        assertEquals("2026-12-24T15:01:06+02:00", s.updatedAt)
    }

    @Test
    fun timestamp_older_than_twelve_hours_is_stale() {
        val old = body().replace("2026-12-24T15:01:06+02:00", "2026-12-23T22:47:23+02:00")
        assertTrue("٢٣ ديسمبر ٢٢:٤٧ لازم يتعتبر واقف", GoldJsonParser.parse(old).isStale)
    }

    @Test
    fun fresh_timestamp_is_not_stale() {
        val now = java.time.OffsetDateTime.now().withNano(0).toString()
        val fresh = body().replace("2026-12-24T15:01:06+02:00", now)
        assertFalse("آخر تحديث دلوقتي مش واقف", GoldJsonParser.parse(fresh).isStale)
    }

    @Test
    fun empty_payload_fails_instead_of_showing_zeroes() {
        var threw = false
        try {
            GoldJsonParser.parse("{\"updatedAt\":\"2026-12-24T15:01:06+02:00\"}")
        } catch (e: IllegalStateException) {
            threw = true
        }
        assertTrue("ملف من غير أي سعر لازم يفشل، مش يعرض صفر", threw)
    }

    @Test
    fun global_ounce_is_separate_from_egyptian_karats() {
        val s = GoldJsonParser.parse(body())
        assertEquals(BigDecimal("3638.83"), s.gold["ounce"]?.usdPerOunce)
        // المؤشر العالمي مش بيتعرض كسعر عيار مصري
        assertNull(s.gold("ounce"))
    }
}
