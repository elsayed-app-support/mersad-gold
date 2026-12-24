package com.mersad.gold

import com.mersad.gold.prices.ComputedPricing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/**
 * السبائك والعملات أرقام محسوبة من سعر الجرام. الاختبارات دي بتتأكد إن الحساب
 * مضبوط، وإن غياب سعر الجرام بيدي «—» مش صفر ولا رقم تقديري.
 */
class ComputedPricingTest {

    private val gram24 = BigDecimal("6411")
    private val gram21 = BigDecimal("5610")

    @Test
    fun ten_gram_bar_at_24k() {
        val bar = ComputedPricing.bars(gram24).first { it.grams.compareTo(BigDecimal("10")) == 0 }
        assertEquals(BigDecimal("64110"), bar.price)
    }

    @Test
    fun one_hundred_gram_bar_at_24k() {
        val bar = ComputedPricing.bars(gram24).first { it.grams.compareTo(BigDecimal("100")) == 0 }
        assertEquals(BigDecimal("641100"), bar.price)
    }

    @Test
    fun eight_gram_pound_at_21k_matches_the_published_pound() {
        // الجنيه المنشور في الملف = 44880، والجنيه ٨ جم عيار ٢١، فالحساب لازم يطلع نفس الرقم
        val pound = ComputedPricing.coins(gram21).first()
        assertEquals("جنيه ذهب", pound.label.substringBefore(" ("))
        assertEquals(BigDecimal("44880"), pound.price)
    }

    @Test
    fun half_and_quarter_pound() {
        val coins = ComputedPricing.coins(gram21)
        assertEquals(BigDecimal("22440"), coins[1].price)
        assertEquals(BigDecimal("11220"), coins[2].price)
    }

    @Test
    fun missing_gram_price_gives_no_number() {
        assertNull(ComputedPricing.mul(null, BigDecimal("10")))
        assertTrue(ComputedPricing.bars(null).all { it.price == null })
        assertTrue(ComputedPricing.coins(null).all { it.price == null })
    }

    @Test
    fun every_bar_is_24k_and_every_coin_is_21k() {
        assertTrue(ComputedPricing.bars(gram24).all { it.karat == 24 })
        assertTrue(ComputedPricing.coins(gram21).all { it.karat == 21 })
    }
}
