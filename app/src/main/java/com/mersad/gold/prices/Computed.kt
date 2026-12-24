package com.mersad.gold.prices

import java.math.BigDecimal

/**
 * سبائك وعملات — أرقام **محسوبة** من سعر الجرام المنشور × الوزن.
 *
 * قاعدة المالك: مفيش رقم محسوب يتخلط مع سعر السوق. عشان كده الحساب هنا في ملف لوحده،
 * والشاشة بتعرضه في قسم منفصل بلافتة واضحة إنه محسوب ومش سعر سوق، ومش داخل في جدول العيارات.
 */
object ComputedPricing {

    data class Item(
        val label: String,
        val karat: Int,
        val grams: BigDecimal,
        /** سعر محسوب = سعر الجرام المنشور × الوزن. null لو الجرام مش منشور. */
        val price: BigDecimal?
    )

    /** أوزان السبائك الشائعة بالجرام. سبائك الاستثمار عيار ٢٤. */
    private val BAR_WEIGHTS = listOf(
        "1", "2.5", "5", "10", "20", "31.1", "50", "100", "250", "500", "1000"
    )

    /** العملات المصرية: الجنيه ٨ جم عيار ٢١، ونصفه ٤ جم، وربعه ٢ جم. */
    private val COINS = listOf(
        Triple("جنيه ذهب", "8", 21),
        Triple("نصف جنيه", "4", 21),
        Triple("ربع جنيه", "2", 21)
    )

    fun bars(gram24: BigDecimal?): List<Item> = BAR_WEIGHTS.map { w ->
        val grams = BigDecimal(w)
        Item(label = "سبيكة " + trim(grams) + " جم عيار ٢٤", karat = 24, grams = grams, price = mul(gram24, grams))
    }

    fun coins(gram21: BigDecimal?): List<Item> = COINS.map { (name, w, k) ->
        val grams = BigDecimal(w)
        Item(label = name + " (" + trim(grams) + " جم عيار ٢١)", karat = k, grams = grams, price = mul(gram21, grams))
    }

    fun mul(gram: BigDecimal?, grams: BigDecimal): BigDecimal? =
        gram?.multiply(grams)?.setScale(0, java.math.RoundingMode.HALF_UP)

    private fun trim(v: BigDecimal): String = v.stripTrailingZeros().toPlainString()
}
