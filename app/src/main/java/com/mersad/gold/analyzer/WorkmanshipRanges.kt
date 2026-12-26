package com.mersad.gold.analyzer

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * نطاق المصنعية المتعارف عليه في السوق المصري — **ج/جم شامل الدمغة** — حسب نوع القطعة.
 *
 * قرار المالك (٢٦ ديسمبر ٢٠٢٦): المقارنة بقت بالنطاق ده بدل نسبة ٥٪. الأرقام كلها هنا
 * في مكان واحد؛ لو المالك عدّل نطاق، بيتعدّل هنا بس وكل الشاشات بتبعها.
 *
 * تحذير مهم: دي **نطاقات سوق متعارف عليها**، مش أسعار منشورة من مصدر. ممنوع تتكتب
 * على الشاشة على إنها «منشورة» أو «سعر السوق الرسمي».
 */
object WorkmanshipRanges {

    private fun bd(v: String) = BigDecimal(v)

    /** نوع القطعة اللي المستخدم بيختاره — كل نوع له نطاقه وعياره. */
    enum class PieceType(
        val label: String,
        val karats: String,
        /** الحد الأدنى ج/جم (أو النسبة ٪ لو النوع بالنِسبة). */
        val minPerGram: BigDecimal,
        val maxPerGram: BigDecimal,
        /** النوع ده بيتقارن بنسبة من قيمة الذهب بدل ج/جم (البراندات العالمية). */
        val percentMode: Boolean = false
    ) {
        // قرار المالك النهائي: النطاقات للمشغولات بس. السبائك والعملات ليها جدول BTC المنشور.
        CLASSIC_21("مشغول ٢١ شعبي/سادة", "عيار ٢١", bd("100"), bd("200")),
        MODERN_21("مشغول ٢١ مودرن/شركات", "عيار ٢١", bd("180"), bd("350")),
        WORKED_18("مشغول ١٨", "عيار ١٨", bd("200"), bd("500")),
        ITALIAN("إيطالي عادي", "عيار ١٨", bd("250"), bd("450")),
        EGYPT_LUX("ماركات مصرية فاخرة", "عيار ١٨ و٢١", bd("220"), bd("380")),
        SCRAP("مستعمل/كسر بحالة ممتازة", "أي عيار", bd("30"), bd("70")),
        WORLD_BRAND("براند عالمي (نسبة من قيمة الذهب)", "نسبة ٪", bd("15"), bd("35"), percentMode = true);

        /** «من ١٠٠ لـ٢٠٠ ج/جم» أو «من ١٥٪ لـ٣٥٪ من قيمة الذهب». */
        val rangeLabel: String
            get() = if (percentMode) "من " + trim(minPerGram) + "٪ لـ" + trim(maxPerGram) + "٪ من قيمة الذهب"
            else "من " + trim(minPerGram) + " لـ" + trim(maxPerGram) + " ج/جم"

        /** النطاق ده شامل الدمغة — عشان كده الدمغة مش بتتضاف تاني في المقارنة. */
        val includesHallmark: Boolean get() = !percentMode

        private fun trim(v: BigDecimal): String =
            if (v.stripTrailingZeros().scale() <= 0) v.toBigInteger().toString() else v.toPlainString()

        companion object {
            /** فئات المصنعية بس — السبيكة والجنيه والعملة ليهم جدول BTC المنشور. */
            fun ranged(): List<PieceType> = values().toList()
        }
    }

    /** نتيجة المقارنة: مصنعية+دمغة للجرام مقابل النطاق. */
    data class RangeCheck(
        val type: PieceType,
        /** المصنعية للجرام اللي المستخدم كتبها. */
        val workmanshipPerGram: BigDecimal,
        /** الدمغة للجرام — داخلة في النطاق زي ما المالك قال. */
        val hallmarkPerGram: BigDecimal,
        /** المقارَن فعليًا = مصنعية + دمغة. */
        val perGram: BigDecimal,
        val min: BigDecimal,
        val max: BigDecimal?,
        /** «داخل النطاق» · «أعلى من النطاق» · «أقل من النطاق». */
        val verdict: String,
        /** الحد اللي الفرق بيتحسب عنه (null لو داخل النطاق). */
        val nearestBound: BigDecimal?,
        /** الفرق للجرام: موجب = فوق الحد، سالب = تحته. */
        val diffPerGram: BigDecimal?,
        /** الفرق بالجنيه للوزن كله. */
        val diffTotal: BigDecimal?
    ) {
        val inside: Boolean get() = verdict.startsWith("داخل")
    }

    const val INSIDE = "داخل النطاق"
    const val ABOVE = "أعلى من النطاق"
    const val BELOW = "أقل من النطاق"

    /**
     * null لو النوع مش محدد أو مفيش مصنعية/جم — وساعتها مفيش حكم خالص، والشاشة بتسأل
     * المستخدم يحدد النوع بدل ما تخمّن.
     */
    fun check(
        type: PieceType?,
        workmanshipPerGram: BigDecimal?,
        hallmarkPerGram: BigDecimal?,
        grams: BigDecimal?
    ): RangeCheck? {
        if (type == null || workmanshipPerGram == null) return null
        if (type.percentMode) return null // النسبة ليها checkPercent
        val min = type.minPerGram
        if (workmanshipPerGram.signum() < 0) return null
        val stamp = hallmarkPerGram ?: BigDecimal.ZERO
        val perGram = workmanshipPerGram.add(stamp).setScale(2, RoundingMode.HALF_UP)
        val max: BigDecimal? = type.maxPerGram
        val weight = grams?.takeIf { it.signum() > 0 }

        fun total(diff: BigDecimal) = weight?.let { diff.multiply(it).setScale(2, RoundingMode.HALF_UP) }

        return when {
            perGram < min -> {
                val d = perGram.subtract(min).setScale(2, RoundingMode.HALF_UP)
                RangeCheck(type, workmanshipPerGram, stamp, perGram, min, max, BELOW, min, d, total(d))
            }
            max != null && perGram > max -> {
                val d = perGram.subtract(max).setScale(2, RoundingMode.HALF_UP)
                RangeCheck(type, workmanshipPerGram, stamp, perGram, min, max, ABOVE, max, d, total(d))
            }
            else -> RangeCheck(type, workmanshipPerGram, stamp, perGram, min, max, INSIDE, null, null, null)
        }
    }

    /** مقارنة البراند العالمي: نسبة المصنعية من قيمة الذهب مقابل ١٥–٣٥٪. */
    fun checkPercent(
        type: PieceType?,
        workmanshipTotal: BigDecimal?,
        goldValue: BigDecimal?
    ): RangeCheck? {
        if (type == null || !type.percentMode) return null
        if (workmanshipTotal == null || goldValue == null || goldValue.signum() <= 0) return null
        val pct = workmanshipTotal.multiply(BigDecimal(100)).divide(goldValue, 2, RoundingMode.HALF_UP)
        val min = type.minPerGram
        val max = type.maxPerGram
        fun at(bound: BigDecimal) = bound.multiply(goldValue).divide(BigDecimal(100), 2, RoundingMode.HALF_UP)
        return when {
            pct < min -> {
                val d = workmanshipTotal.subtract(at(min)).setScale(2, RoundingMode.HALF_UP)
                RangeCheck(type, pct, BigDecimal.ZERO, pct, min, max, BELOW, min, d, d)
            }
            pct > max -> {
                val d = workmanshipTotal.subtract(at(max)).setScale(2, RoundingMode.HALF_UP)
                RangeCheck(type, pct, BigDecimal.ZERO, pct, min, max, ABOVE, max, d, d)
            }
            else -> RangeCheck(type, pct, BigDecimal.ZERO, pct, min, max, INSIDE, null, null, null)
        }
    }
}
