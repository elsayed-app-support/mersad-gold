package com.mersad.gold.domain

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * E3 — حساب الزكاة.
 *
 * العيب القديم: الحاسبة كانت بترجع من غير حساب لو وزن الذهب ناقص أو غلط،
 * فمفيش طريقة تحسب الفضة لوحدها.
 *
 * القاعدة: الذهب والفضة بيتحسبوا كل واحد لوحده (لكل واحد نصابه)، والناتج بيتجمع،
 * ولو مفيش سعر لواحد منهم بنقول كده ونكمل بالتاني — مفيش رقم تقديري.
 */
data class ZakatResult(
    val pureGoldGrams: BigDecimal? = null,
    val goldValue: BigDecimal? = null,
    val goldZakat: BigDecimal? = null,
    val silverValue: BigDecimal? = null,
    val silverZakat: BigDecimal? = null,
    val total: BigDecimal = BigDecimal.ZERO,
    val notes: List<String> = emptyList()
) {
    val hasAnyNumber: Boolean get() = goldZakat != null || silverZakat != null
}

object ZakatMath {

    /**
     * نصاب الذهب = ٨٥ جم من الذهب **الخالص** (عيار ٢٤).
     * الغلط القديم: كان 74.375 = 85 × 21÷24، يعني كان بيحسب النصاب على عيار ٢١،
     * فكان بيطلع زكاة على ٧٤٫٣٧٥ جم خالص — وده أقل من النصاب.
     */
    val NISAB_PURE_GOLD_GRAMS: BigDecimal = BigDecimal("85")
    val NISAB_SILVER_GRAMS: BigDecimal = BigDecimal("595")
    val RATE: BigDecimal = BigDecimal("0.025")

    fun pureGold(grams: BigDecimal, karat: Int): BigDecimal =
        pureGoldExact(grams, karat).setScale(3, RoundingMode.HALF_UP)

    /**
     * الخالص **قبل أي تقريب**: فحص النصاب لازم يتم على الرقم ده.
     * التقريب لـ٣ خانات قبل المقارنة كان بيخلّي وزن أقل من ٨٥ بفتات يعدّي النصاب.
     */
    fun pureGoldExact(grams: BigDecimal, karat: Int): BigDecimal =
        grams.multiply(BigDecimal(karat)).divide(BigDecimal(24), 12, RoundingMode.HALF_UP)

    /** نفس النصاب معبّرًا عنه بعيار معيّن: ٨٥ جم خالص ≈ ٩٧٫١٤٣ جم عيار ٢١. */
    fun nisabGramsForKarat(karat: Int): BigDecimal =
        if (karat <= 0) NISAB_PURE_GOLD_GRAMS
        else NISAB_PURE_GOLD_GRAMS.multiply(BigDecimal(24))
            .divide(BigDecimal(karat), 3, RoundingMode.HALF_UP)

    fun compute(
        goldGrams: BigDecimal?,
        karat: Int,
        goldPricePerGram: BigDecimal?,
        silverGrams: BigDecimal?,
        silverPricePerGram: BigDecimal?
    ): ZakatResult {
        val notes = mutableListOf<String>()
        var pure: BigDecimal? = null
        var goldValue: BigDecimal? = null
        var goldZakat: BigDecimal? = null
        var silverValue: BigDecimal? = null
        var silverZakat: BigDecimal? = null

        if (goldGrams != null && goldGrams.signum() > 0) {
            val pureExact = pureGoldExact(goldGrams, karat)
            pure = pureGold(goldGrams, karat)
            if (goldPricePerGram == null) {
                notes.add("سعر الذهب مش متاح — مفيش حساب للذهب، ومفيش رقم تقديري مكانه.")
            } else if (pureExact < NISAB_PURE_GOLD_GRAMS) {
                notes.add(
                    "الوزن أقل من النصاب — مفيش زكاة واجبة على الذهب. " +
                        "الخالص " + pure.stripTrailingZeros().toPlainString() + " جم، والنصاب " +
                        NISAB_PURE_GOLD_GRAMS.stripTrailingZeros().toPlainString() + " جم خالص (عيار ٢٤)، " +
                        "يعني ناقص " + NISAB_PURE_GOLD_GRAMS.subtract(pureExact).setScale(4, RoundingMode.HALF_UP)
                            .stripTrailingZeros().toPlainString() + " جم خالص."
                )
            } else {
                goldValue = goldGrams.multiply(goldPricePerGram).setScale(2, RoundingMode.HALF_UP)
                goldZakat = goldValue.multiply(RATE).setScale(2, RoundingMode.HALF_UP)
            }
        }

        if (silverGrams != null && silverGrams.signum() > 0) {
            if (silverPricePerGram == null) {
                notes.add("سعر الفضة مش متاح — مفيش حساب للفضة.")
            } else if (silverGrams < NISAB_SILVER_GRAMS) {
                notes.add("الفضة أقل من النصاب (٥٩٥ جم) — مفيش زكاة عليها.")
            } else {
                silverValue = silverGrams.multiply(silverPricePerGram).setScale(2, RoundingMode.HALF_UP)
                silverZakat = silverValue.multiply(RATE).setScale(2, RoundingMode.HALF_UP)
            }
        }

        if (goldZakat != null) {
            notes.add(
                "قيمة الذهب = وزنه بعياره × سعر جرام نفس العيار المنشور، والنصاب بيتقاس على الذهب الخالص (٨٥ جم عيار ٢٤ ≈ ٩٧٫١٤٣ جم عيار ٢١)."
            )
        }
        if (goldZakat != null && silverZakat != null) {
            notes.add("الذهب والفضة لكل واحد نصابه لوحده، والزكاة بتتجمع — الحاسبة مش بتحسب أموال ولا عروض تجارة ولا ديون.")
        } else if (goldZakat != null || silverZakat != null) {
            notes.add("الحاسبة بتحسب الذهب والفضة بس — مش أموال ولا عروض تجارة ولا ديون.")
        }

        val total = (goldZakat ?: BigDecimal.ZERO).add(silverZakat ?: BigDecimal.ZERO)
        return ZakatResult(pure, goldValue, goldZakat, silverValue, silverZakat, total, notes)
    }
}
