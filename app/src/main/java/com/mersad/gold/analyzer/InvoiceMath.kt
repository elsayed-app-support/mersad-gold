package com.mersad.gold.analyzer

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * حساب الفاتورة: المعدن + المصنعية + الدمغة + الضريبة، والمقارنة بالمرجعية، والكاش باك.
 *
 * الأرقام الرسمية من ملفَّين محفوظين في التطبيق:
 *   assets/reference/gold-tax-eg.json             — الدمغة والضريبة والمتوسطات الرسمية
 *   assets/reference/gold-retail-workmanship.json — جداول مصنعية بائعي التجزئة المعلنة
 *
 * قواعد ثابتة:
 * - المعدن نفسه مش عليه ضريبة. الضريبة ١٤٪ على المصنعية بس.
 * - الدمغة مبلغ ثابت للجرام، مفيش تفريق بالعيار.
 * - أكتر من مرجعية: بنعرضهم كلهم، والحكم على **أقل** مرجعية (الأرحم للتاجر).
 * - الكاش باك سطر منفصل دايماً، ومش داخل في الإجمالي غير لو شرطه متحقق ومذكور.
 * - مفيش رقم مخترع: المرجعية الناقصة معناها «مفيش مرجعية» مش صفر.
 */
object InvoiceMath {

    val VAT_RATE = BigDecimal("0.14")

    /**
     * المصنعية المتعارف عليها: **٥٪ من قيمة الذهب في الفاتورة**. رقم واحد في مكان واحد —
     * لو المالك قال رقم تاني، بيتغيّر هنا بس وكل الشاشات بتتبعه.
     */
    val WORKMANSHIP_REFERENCE_PCT: BigDecimal = BigDecimal("5")

    /** نتيجة مقارنة المصنعية بالـ٥٪ المتعارف عليها. */
    data class WorkmanshipCheck(
        /** مرجع المصنعية بالجنيه = قيمة الذهب × ٥٪. */
        val referenceAmount: BigDecimal,
        /** نسبة المصنعية الفعلية من قيمة الذهب (٪). */
        val actualPct: BigDecimal,
        /** الفرق بالجنيه: المصنعية الفعلية − المرجع. موجب = أعلى من المتعارف. */
        val difference: BigDecimal,
        /** أقل من المتعارف · مطابق · أعلى من المتعارف */
        val verdict: String
    )

    /**
     * نفس المقارنة بس **بالجرام** زي ما الصايغ بيقولها: المصنعية ج/جم، والمرجع ٥٪ من
     * سعر الجرام، والفرق بالجنيه = (المصنعية/جم − المرجع/جم) × الوزن.
     */
    data class PerGramCheck(
        val workmanshipPerGram: BigDecimal,
        val referencePerGram: BigDecimal,
        val actualPct: BigDecimal,
        /** الفرق بالجنيه عن المرجع — موجب = أعلى من المتعارف. */
        val differenceTotal: BigDecimal,
        val verdict: String
    )

    fun checkWorkmanshipPerGram(
        gramPrice: BigDecimal?,
        workmanshipPerGram: BigDecimal?,
        grams: BigDecimal?
    ): PerGramCheck? {
        if (gramPrice == null || workmanshipPerGram == null || grams == null) return null
        if (gramPrice.signum() <= 0 || grams.signum() <= 0) return null
        // المرجع بيتعرض مقرّب لقرشين، لكن الفرق بيتحسب من الرقم قبل التقريب — وإلا
        // 391.285 تتحوّل 391.29 والفرق يطلع 956.45 بدل 956.43.
        val refExact = gramPrice.multiply(WORKMANSHIP_REFERENCE_PCT)
            .divide(BigDecimal(100), 6, RoundingMode.HALF_UP)
        val refPerGram = refExact.setScale(2, RoundingMode.HALF_UP)
        val pct = workmanshipPerGram.multiply(BigDecimal(100))
            .divide(gramPrice, 2, RoundingMode.HALF_UP)
        val diff = workmanshipPerGram.subtract(refExact)
            .multiply(grams).setScale(2, RoundingMode.HALF_UP)
        val verdict = when {
            pct.compareTo(WORKMANSHIP_REFERENCE_PCT) == 0 -> "مطابق للمتعارف عليه (٥٪)"
            pct < WORKMANSHIP_REFERENCE_PCT -> "أقل من المتعارف عليه (٥٪)"
            else -> "أعلى من المتعارف عليه (٥٪)"
        }
        return PerGramCheck(workmanshipPerGram, refPerGram, pct, diff, verdict)
    }

    /** null لو مفيش قيمة ذهب أو مفيش مصنعية — ساعتها مفيش مقارنة أصلًا. */
    fun checkWorkmanship(goldValue: BigDecimal?, workmanship: BigDecimal?): WorkmanshipCheck? {
        if (goldValue == null || workmanship == null) return null
        if (goldValue.signum() <= 0) return null
        val referenceExact = goldValue.multiply(WORKMANSHIP_REFERENCE_PCT)
            .divide(BigDecimal(100), 6, RoundingMode.HALF_UP)
        val reference = referenceExact.setScale(2, RoundingMode.HALF_UP)
        val pct = workmanship.multiply(BigDecimal(100))
            .divide(goldValue, 2, RoundingMode.HALF_UP)
        val diff = workmanship.subtract(referenceExact).setScale(2, RoundingMode.HALF_UP)
        val verdict = when {
            pct.compareTo(WORKMANSHIP_REFERENCE_PCT) == 0 -> "مطابق للمتعارف عليه (٥٪)"
            pct < WORKMANSHIP_REFERENCE_PCT -> "أقل من المتعارف عليه (٥٪)"
            else -> "أعلى من المتعارف عليه (٥٪)"
        }
        return WorkmanshipCheck(reference, pct, diff, verdict)
    }

    enum class Kind { WORKED, BAR, COIN, SCRAP }

    /** الدمغة للجرام حسب النوع والوزن. null = مفيش بند رسمي (الكسر). */
    fun hallmarkPerGram(kind: Kind, grams: BigDecimal): BigDecimal? = when (kind) {
        Kind.WORKED -> BigDecimal("1.50")
        Kind.COIN -> BigDecimal("1.50")
        Kind.BAR -> if (grams > BigDecimal("100")) BigDecimal("0.02") else BigDecimal("1.50")
        Kind.SCRAP -> null
    }

    /** كاش باك معلن: نسبة من المصنعية أو مبلغ للجرام، بشرط مكتوب. */
    data class Cashback(
        val label: String,
        val perGram: BigDecimal? = null,
        val percentOfWorkmanship: BigDecimal? = null,
        val condition: String,
        /** هل الشرط متحقق ومذكور في الفاتورة؟ */
        val conditionMet: Boolean
    )

    data class Line(
        val label: String,
        val kind: Kind,
        val karat: Int,
        val grossGrams: BigDecimal,
        /** وزن الفصوص لو مذكور — بيتخصم قبل حساب قيمة الذهب. */
        val stonesGrams: BigDecimal? = null,
        val gramPrice: BigDecimal,
        /** المصنعية اللي اتاخدت في الفاتورة (إجمالي السطر). */
        val chargedWorkmanship: BigDecimal?,
        /** مرجعية المصنعية للجرام لكل بائع: معرّف البائع ← سعر الجرام. */
        val refsPerGram: Map<String, BigDecimal> = emptyMap(),
        /**
         * true لو المرجعية شاملة الدمغة (جداول BTC). وقتها المقارنة بتتم مع
         * (المصنعية + الدمغة) عشان الدمغة ماتتحسبش مرتين.
         */
        val referenceIncludesHallmark: Boolean = false,
        /** الفترة المطبوعة على جدول المرجعية (مثلاً «2025 / 2026»). */
        val referencePeriod: String? = null,
        /** true لو جدول المرجعية محتاج تحديث (فترته خلصت أو بقاله أكتر من ١٢ شهر). */
        val referenceNeedsUpdate: Boolean = false,
        val cashback: Cashback? = null
    )

    data class Result(
        val label: String,
        val goldGrams: BigDecimal,
        val stonesGrams: BigDecimal?,
        val metalValue: BigDecimal,
        val chargedWorkmanship: BigDecimal?,
        /** إجمالي المرجعية لكل بائع. */
        val references: Map<String, BigDecimal>,
        /** المرجعية الحاكمة = أقل واحدة. */
        val governingReference: BigDecimal?,
        val workmanshipDiff: BigDecimal?,
        val diffPercent: BigDecimal?,
        val hallmark: BigDecimal?,
        val referenceIncludesHallmark: Boolean,
        val referencePeriod: String?,
        val referenceNeedsUpdate: Boolean,
        val vat: BigDecimal,
        val cashbackValue: BigDecimal?,
        val cashbackCounted: Boolean,
        val total: BigDecimal,
        val warnings: List<String>
    ) {
        val hasReference: Boolean get() = governingReference != null
    }

    fun line(l: Line): Result {
        val warnings = ArrayList<String>()
        val stones = l.stonesGrams
        if (stones != null && stones >= l.grossGrams) {
            warnings.add("وزن الفصوص أكبر من وزن القطعة — راجع الفاتورة.")
        }
        val goldGrams = if (stones != null && stones < l.grossGrams) l.grossGrams - stones else l.grossGrams
        val metalValue = goldGrams.multiply(l.gramPrice).setScale(2, RoundingMode.HALF_UP)

        val refs = l.refsPerGram.mapValues { (_, perGram) ->
            perGram.multiply(goldGrams).setScale(2, RoundingMode.HALF_UP)
        }
        val governing = refs.values.minOrNull()
        if (governing == null) warnings.add("مفيش مرجعية للنوع ده")

        val hallmark = hallmarkPerGram(l.kind, l.grossGrams)
            ?.multiply(l.grossGrams)?.setScale(2, RoundingMode.HALF_UP)
        if (hallmark == null) warnings.add("مفيش بند دمغة رسمي للنوع ده")

        // المرجعية الشاملة للدمغة بتتقارن مع (المصنعية + الدمغة) — مش مع المصنعية لوحدها.
        val extrasCharged = if (l.chargedWorkmanship == null) null
        else l.chargedWorkmanship.add(if (l.referenceIncludesHallmark) (hallmark ?: BigDecimal.ZERO) else BigDecimal.ZERO)
        if (l.referenceIncludesHallmark && l.chargedWorkmanship != null) {
            warnings.add("المرجعية شاملة الدمغة — المقارنة مع المصنعية + الدمغة")
        }
        if (l.referenceNeedsUpdate) {
            warnings.add("المرجعية محتاجة تحديث — فترة الجدول " +
                (l.referencePeriod ?: "غير مذكورة") + "، ومعدّي عليها أكتر من ١٢ شهر")
        }

        val diff = if (extrasCharged != null && governing != null) extrasCharged - governing else null
        val diffPct = if (diff != null && governing != null && governing.signum() != 0)
            diff.multiply(BigDecimal(100)).divide(governing, 1, RoundingMode.HALF_UP) else null

        val vat = (l.chargedWorkmanship ?: BigDecimal.ZERO)
            .multiply(VAT_RATE).setScale(2, RoundingMode.HALF_UP)

        // الكاش باك: بيتعرض دايماً، وبيتحسب بس لو الشرط متحقق.
        val cb = l.cashback
        val cbValue = when {
            cb == null -> null
            cb.perGram != null -> cb.perGram.multiply(goldGrams).setScale(2, RoundingMode.HALF_UP)
            cb.percentOfWorkmanship != null && l.chargedWorkmanship != null ->
                l.chargedWorkmanship.multiply(cb.percentOfWorkmanship)
                    .divide(BigDecimal(100), 2, RoundingMode.HALF_UP)
            else -> null
        }
        val cbCounted = cb != null && cb.conditionMet && cbValue != null
        if (cb != null && !cb.conditionMet) warnings.add("كاش باك مش محسوب — " + cb.condition)

        val total = metalValue
            .add(l.chargedWorkmanship ?: BigDecimal.ZERO)
            .add(hallmark ?: BigDecimal.ZERO)
            .add(vat)
            .subtract(if (cbCounted) cbValue!! else BigDecimal.ZERO)
            .setScale(2, RoundingMode.HALF_UP)

        return Result(
            label = l.label,
            goldGrams = goldGrams,
            stonesGrams = stones,
            metalValue = metalValue,
            chargedWorkmanship = l.chargedWorkmanship,
            references = refs,
            governingReference = governing,
            workmanshipDiff = diff,
            diffPercent = diffPct,
            hallmark = hallmark,
            referenceIncludesHallmark = l.referenceIncludesHallmark,
            referencePeriod = l.referencePeriod,
            referenceNeedsUpdate = l.referenceNeedsUpdate,
            vat = vat,
            cashbackValue = cbValue,
            cashbackCounted = cbCounted,
            total = total,
            warnings = warnings
        )
    }

    data class Invoice(val lines: List<Result>) {
        val charged: BigDecimal =
            lines.mapNotNull { it.chargedWorkmanship }.fold(BigDecimal.ZERO, BigDecimal::add)
        val reference: BigDecimal =
            lines.mapNotNull { it.governingReference }.fold(BigDecimal.ZERO, BigDecimal::add)
        val diff: BigDecimal = charged - reference
        val diffPercent: BigDecimal? =
            if (reference.signum() == 0) null
            else diff.multiply(BigDecimal(100)).divide(reference, 1, RoundingMode.HALF_UP)
        val total: BigDecimal = lines.fold(BigDecimal.ZERO) { a, r -> a + r.total }
        val linesWithoutReference: Int = lines.count { !it.hasReference }
        /** عدد السطور اللي فرقها كبير (أكتر من ٢٠٪ فوق المرجعية). */
        val flagged: Int = lines.count { (it.diffPercent ?: BigDecimal.ZERO) > BigDecimal("20") }

        /** فترات المرجعية المستخدمة — لو أكتر من واحدة يبقى في خلط فترات. */
        val periods: Set<String> = lines.mapNotNull { it.referencePeriod }.toSet()
        val mixesPeriods: Boolean = periods.size > 1
        val hasOutdatedReference: Boolean = lines.any { it.referenceNeedsUpdate }
    }

    fun invoice(lines: List<Line>): Invoice = Invoice(lines.map { line(it) })
}
