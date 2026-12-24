package com.mersad.gold

import com.mersad.gold.domain.ZakatMath
import com.mersad.gold.prices.PriceFreshness
import com.mersad.gold.prices.WalletAsset
import com.mersad.gold.prices.WalletMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/**
 * E1 (عمر السعر) · E2 (إجمالي المحفظة) · E3 (الزكاة بالفضة لوحدها).
 */
class PriceWalletZakatTest {

    private fun bd(v: String) = BigDecimal(v)
    private val hour = 60L * 60L * 1000L

    // ---------------- E1 ----------------

    @Test
    fun a_fresh_price_says_its_age_and_is_usable() {
        val now = 1_766_600_000_000L
        val info = PriceFreshness.of(now - 2 * hour, now)
        assertEquals(PriceFreshness.State.FRESH, info.state)
        assertFalse(info.isStale)
        assertTrue(info.usable)
        assertTrue(info.headline.contains("آخر تحديث"))
        assertTrue(info.headline.contains("قبل ساعتين"))
    }

    @Test
    fun an_old_price_is_marked_stale_and_says_it_is_not_the_current_price() {
        val now = 1_766_600_000_000L
        val info = PriceFreshness.of(now - 26 * hour, now)
        assertEquals(PriceFreshness.State.STALE, info.state)
        assertTrue(info.isStale)
        assertTrue("لازم يقول صريح إنه مش سعر اللحظة", info.detail.contains("مش سعر اللحظة"))
        assertTrue(info.headline.contains("قديمة"))
    }

    @Test
    fun the_boundary_is_twelve_hours() {
        val now = 1_766_600_000_000L
        assertEquals(PriceFreshness.State.FRESH, PriceFreshness.of(now - 12 * hour, now).state)
        assertEquals(PriceFreshness.State.STALE, PriceFreshness.of(now - 12 * hour - 60_000L, now).state)
    }

    @Test
    fun no_saved_price_is_reported_as_missing_not_as_zero_age() {
        val info = PriceFreshness.of(null, 1_766_600_000_000L)
        assertEquals(PriceFreshness.State.MISSING, info.state)
        assertNull(info.ageMinutes)
        assertFalse(info.usable)
        assertEquals(PriceFreshness.State.MISSING, PriceFreshness.of(0L, 1_766_600_000_000L).state)
    }

    @Test
    fun age_labels_read_naturally_in_arabic() {
        assertEquals("دلوقتي", PriceFreshness.label(0))
        assertEquals("قبل دقيقة", PriceFreshness.label(1))
        assertEquals("قبل دقيقتين", PriceFreshness.label(2))
        assertEquals("قبل 5 دقايق", PriceFreshness.label(5))
        assertEquals("قبل ساعة", PriceFreshness.label(60))
        assertEquals("قبل 3 ساعات", PriceFreshness.label(180))
        assertEquals("قبل 13 ساعة", PriceFreshness.label(13 * 60))
        assertEquals("قبل يوم", PriceFreshness.label(24 * 60))
        assertEquals("قبل يومين", PriceFreshness.label(48 * 60))
        assertEquals("قبل يوم و4 ساعات", PriceFreshness.label(28 * 60))
    }

    // ---------------- E2 ----------------

    private fun asset(id: Long, kind: String, karat: Int, grams: String, cost: String?) =
        WalletAsset(id, kind, karat, bd(grams), cost?.let { bd(it) })

    @Test
    fun the_cost_covers_every_asset_even_the_one_without_a_price() {
        val gold = asset(1, "gold", 21, "5", "20000")
        val silver = asset(2, "silver", 999, "100", "5000")
        val prices = mapOf(1L to bd("5610"))
        val s = WalletMath.summarize(listOf(gold, silver)) { prices[it.id] }

        assertEquals(bd("28050.00"), s.pricedValue)
        assertEquals("التكلفة لكل الأصول", bd("25000"), s.totalCost)
        assertEquals("التكلفة اللي ليها سعر بس", bd("20000"), s.pricedCost)
        assertEquals(1, s.pricedCount)
        assertEquals(1, s.unpricedCount)
        assertTrue(s.partial)
        assertEquals("الفرق محسوب على المجموعة المسعّرة", bd("8050.00"), s.profitOnPriced)
    }

    @Test
    fun a_fully_priced_wallet_is_not_partial() {
        val a = asset(1, "gold", 21, "5", "20000")
        val b = asset(2, "gold", 24, "10", "60000")
        val s = WalletMath.summarize(listOf(a, b)) { if (it.id == 1L) bd("5610") else bd("6411") }
        assertFalse(s.partial)
        assertEquals(2, s.pricedCount)
        assertEquals(bd("28050.00").add(bd("64110.00")), s.pricedValue)
    }

    @Test
    fun assets_without_cost_do_not_fake_a_profit() {
        val a = asset(1, "gold", 21, "5", null)
        val s = WalletMath.summarize(listOf(a)) { bd("5610") }
        assertEquals(bd("28050.00"), s.pricedValue)
        assertNull("مفيش تكلفة = مفيش ربح", s.profitOnPriced)
        assertFalse(s.partial)
    }

    // ---------------- E3 ----------------

    @Test
    fun silver_alone_is_calculated() {
        val r = ZakatMath.compute(
            goldGrams = null, karat = 21, goldPricePerGram = bd("5610"),
            silverGrams = bd("600"), silverPricePerGram = bd("77")
        )
        assertNull("مفيش ذهب مدخل", r.goldZakat)
        assertEquals(bd("46200.00"), r.silverValue)
        assertEquals(bd("1155.00"), r.silverZakat)
        assertEquals(bd("1155.00"), r.total)
        assertTrue(r.hasAnyNumber)
    }

    @Test
    fun gold_alone_is_calculated() {
        val r = ZakatMath.compute(bd("100"), 21, bd("5610"), null, bd("77"))
        assertEquals(bd("87.500"), r.pureGoldGrams)
        assertEquals(bd("561000.00"), r.goldValue)
        assertEquals(bd("14025.00"), r.goldZakat)
        assertNull(r.silverZakat)
    }

    @Test
    fun the_gold_nisab_is_85_grams_of_pure_gold_not_85_grams_of_21k() {
        // ٨٥ جم عيار ٢١ = ٧٤٫٣٧٥ جم خالص → أقل من النصاب، مفيش زكاة.
        val r = ZakatMath.compute(bd("85"), 21, bd("5610"), null, null)
        assertEquals(bd("74.375"), r.pureGoldGrams)
        assertNull("٨٥ جم عيار ٢١ مش نصاب", r.goldZakat)
        assertNull(r.goldValue)
        assertTrue(r.notes.any { it.contains("أقل من النصاب") })
    }

    @Test
    fun exactly_85_pure_grams_is_due() {
        val r = ZakatMath.compute(bd("85"), 24, bd("6411"), null, null)
        assertEquals(bd("85.000"), r.pureGoldGrams)
        assertEquals(bd("544935.00"), r.goldValue)
        assertEquals(bd("13623.38"), r.goldZakat)
    }

    @Test
    fun just_below_the_nisab_is_not_due() {
        val r = ZakatMath.compute(bd("84.9"), 24, bd("6411"), null, null)
        assertEquals(bd("84.900"), r.pureGoldGrams)
        assertNull(r.goldZakat)
        assertTrue(r.notes.any { it.contains("أقل من النصاب") })
    }

    @Test
    fun ninety_seven_grams_of_21k_is_still_below_the_nisab() {
        // ٩٧ × ٢١ ÷ ٢٤ = ٨٤٫٨٧٥ جم خالص — لسه أقل من ٨٥.
        val r = ZakatMath.compute(bd("97"), 21, bd("5610"), null, null)
        assertEquals(bd("84.875"), r.pureGoldGrams)
        assertNull("٩٧ جم عيار ٢١ أقل من النصاب بفارق بسيط", r.goldZakat)
        assertTrue(r.notes.any { it.contains("أقل من النصاب") })
    }

    @Test
    fun ninety_eight_grams_of_21k_crosses_the_nisab() {
        // ٩٨ × ٢١ ÷ ٢٤ = ٨٥٫٧٥ جم خالص ≥ ٨٥ → واجبة.
        val r = ZakatMath.compute(bd("98"), 21, bd("5610"), null, null)
        assertEquals(bd("85.750"), r.pureGoldGrams)
        assertEquals(bd("549780.00"), r.goldValue)
        assertEquals(bd("13744.50"), r.goldZakat)
    }

    @Test
    fun the_nisab_in_karat_terms_is_stated_and_matches() {
        assertEquals(0, bd("85").compareTo(ZakatMath.NISAB_PURE_GOLD_GRAMS))
        assertEquals(0, bd("97.143").compareTo(ZakatMath.nisabGramsForKarat(21)))
        assertEquals(0, bd("113.333").compareTo(ZakatMath.nisabGramsForKarat(18)))
    }

    @Test
    fun the_gold_value_is_the_karat_price_times_the_karat_weight_and_says_so() {
        val r = ZakatMath.compute(bd("100"), 21, bd("5610"), null, null)
        assertEquals("القيمة على وزن العيار × سعر العيار", 0, bd("561000.00").compareTo(r.goldValue))
        assertTrue(r.notes.any { it.contains("وزنه بعياره") })
    }

    @Test
    fun both_are_added_and_each_keeps_its_own_nisab() {
        val r = ZakatMath.compute(bd("100"), 21, bd("5610"), bd("600"), bd("77"))
        assertEquals(bd("15180.00"), r.total)
        assertTrue(r.notes.any { it.contains("نصابه لوحده") })
    }

    @Test
    fun below_the_nisab_says_so_and_gives_no_number() {
        val r = ZakatMath.compute(bd("10"), 21, bd("5610"), bd("100"), bd("77"))
        assertNull(r.goldZakat)
        assertNull(r.silverZakat)
        assertTrue(r.notes.any { it.contains("مفيش زكاة واجبة على الذهب") })
        assertTrue(r.notes.any { it.contains("الفضة أقل من النصاب") })
        assertEquals(0, BigDecimal.ZERO.compareTo(r.total))
        assertFalse(r.hasAnyNumber)
    }

    @Test
    fun a_missing_silver_price_does_not_invent_a_number() {
        val r = ZakatMath.compute(bd("100"), 21, bd("5610"), bd("600"), null)
        assertNotNull(r.goldZakat)
        assertNull(r.silverZakat)
        assertNull(r.silverValue)
        assertTrue(r.notes.any { it.contains("سعر الفضة مش متاح") })
        assertEquals("الإجمالي = الذهب بس", r.goldZakat, r.total)
    }

    @Test
    fun the_calculator_states_its_limits() {
        val r = ZakatMath.compute(bd("100"), 21, bd("5610"), null, null)
        assertTrue(r.notes.any { it.contains("مش أموال ولا عروض تجارة ولا ديون") })
    }
}
