package com.mersad.gold.domain

import java.math.BigDecimal

data class CalcOptions(
    val toleranceAmount: BigDecimal = BigDecimal("1.00"),
    val tolerancePercent: BigDecimal = BigDecimal("0.005"),
    val includeValidation: Boolean = true
)

/**
 * محرك الحساب المالي. مستقل تمامًا عن الواجهة، وكل أرقامه BigDecimal.
 * لا يصدر نتيجة قطعية عند نقص البيانات، ويميّز دائمًا بين المعلن والمستنتج.
 */
object GoldCalculator {

    const val LABEL_INFERRED = "مصنعية مستنتجة"
    const val LABEL_INFERRED_ESTIMATE = "مصنعية مستنتجة تقديريًا – توجد بنود غير مفصلة"
    const val LABEL_UNDETERMINED = "لا يمكن تحديد المصنعية بدقة من البيانات الحالية"
    const val LABEL_CONTRADICTORY = "بيانات متعارضة – يلزم تصحيح الفاتورة قبل الحساب"

    /** سعر الجرام لعيار معيّن، مع تحويل موثق إذا كانت اللقطة لعيار آخر. */
    fun priceForKarat(ref: ReferencePriceSnapshot, karat: Int): BigDecimal =
        if (ref.karat == karat) ref.pricePerGram
        else M.div(ref.pricePerGram.multiply(M.bd(karat.toLong())), M.bd(ref.karat.toLong()), 2)

    fun calculate(draft: InvoiceDraft, options: CalcOptions = CalcOptions()): CalcResult {
        val issues = mutableListOf<Issue>()
        if (options.includeValidation) issues += ValidationEngine.validateDraft(draft)

        // 1) الأوزان الصافية
        var netTotal = M.ZERO
        var weightsComplete = draft.items.isNotEmpty()
        var karatsComplete = draft.items.isNotEmpty()
        if (draft.items.isEmpty()) {
            issues += Issue(IssueCode.NET_WEIGHT_UNKNOWN, "لا توجد قطع مسجلة في الفاتورة.", "items", blocking = true)
        }
        draft.items.forEachIndexed { i, item ->
            val net = item.resolvedNetWeight()
            if (net == null) {
                weightsComplete = false
                issues += Issue(
                    IssueCode.NET_WEIGHT_UNKNOWN,
                    "القطعة " + (i + 1) + ": الوزن الصافي غير محدد، فالحساب غير مكتمل.",
                    "items[" + i + "].net",
                    blocking = true
                )
            } else {
                netTotal += net
            }
            if (item.karat == null) {
                karatsComplete = false
                issues += Issue(
                    IssueCode.KARAT_MISSING,
                    "القطعة " + (i + 1) + ": العيار غير محدد، فلا يمكن تحديد سعر الجرام.",
                    "items[" + i + "].karat",
                    blocking = true
                )
            }
        }
        val netTotalR: BigDecimal? = if (weightsComplete && netTotal > M.ZERO) netTotal.qty() else null

        // 2) قيمة الذهب من السعر المرجعي التاريخي فقط
        val ref = draft.reference
        var goldValue: BigDecimal? = null
        if (ref == null) {
            issues += Issue(
                IssueCode.REFERENCE_PRICE_MISSING,
                "السعر المرجعي غير متاح لهذا التوقيت. لن تُستخدم قيمة سعر اليوم بدلًا منه.",
                "reference",
                blocking = true
            )
        } else if (weightsComplete && karatsComplete) {
            var sum = M.ZERO
            var convertedFrom: Int? = draft.referenceConvertedFromKarat
            draft.items.forEach { item ->
                val net = item.resolvedNetWeight()!!
                val k = item.karat!!
                if (k != ref.karat) convertedFrom = ref.karat
                sum += priceForKarat(ref, k).multiply(net)
            }
            goldValue = sum.money()
            convertedFrom?.let { from ->
                issues += Issue(
                    IssueCode.REFERENCE_PRICE_CONVERTED,
                    "استُخدم سعر " + Karat.label(from) + " بعد تحويل حسابي موثق إلى عيار الفاتورة بنسبة النقاء.",
                    "reference"
                )
            }
        }

        // 3) المصنعية المعلنة
        val declaredTotal: BigDecimal? = draft.declaredWorkmanshipTotal
            ?: draft.items.mapNotNull { it.declaredWorkmanshipTotal }.takeIf { it.isNotEmpty() }
                ?.fold(M.ZERO) { a, b -> a + b }?.money()
        val declaredPerGram: BigDecimal? = draft.declaredWorkmanshipPerGram
            ?: draft.items.mapNotNull { it.declaredWorkmanshipPerGram }.firstOrNull()

        // 4) الرسوم والخصومات
        var additions = M.ZERO
        var discounts = M.ZERO
        var hasUnspecified = false
        draft.adjustments.forEach { a ->
            if (!a.known || a.type == AdjustmentType.UNSPECIFIED) {
                hasUnspecified = true
                if (a.known && a.amount > M.ZERO) {
                    if (a.isDiscount) discounts += a.amount else additions += a.amount
                }
            } else if (a.isDiscount) {
                discounts += a.amount
            } else {
                additions += a.amount
            }
        }
        if (hasUnspecified) {
            issues += Issue(
                IssueCode.UNSPECIFIED_ADJUSTMENT,
                "توجد بنود غير مفصلة أو بمبالغ مجهولة، فالفرق لا يُصنّف بالكامل مصنعية مؤكدة.",
                "adjustments"
            )
        }

        // 5) المصنعية المستنتجة
        val totalDue = draft.totalDue
        if (totalDue == null) {
            issues += Issue(IssueCode.TOTAL_MISSING, "إجمالي الفاتورة المستحق غير محدد.", "totalDue", blocking = true)
        }
        var inferred: BigDecimal? = null
        if (goldValue != null && totalDue != null) {
            inferred = (totalDue - goldValue - additions + discounts).money()
        }

        // 6) التعارض الحسابي
        var contradictory = false
        if (inferred != null && inferred!! < M.ZERO) {
            contradictory = true
            issues += Issue(
                IssueCode.NEGATIVE_WORKMANSHIP,
                "المصنعية المستنتجة سالبة (" + inferred + "): الإجمالي أقل من قيمة الذهب والرسوم المعلومة. البيانات متعارضة.",
                "totalDue"
            )
        }
        if (declaredTotal != null && goldValue != null && totalDue != null && draft.totalBeforeDiscount == null) {
            val expected = goldValue + declaredTotal + additions - discounts
            val tol = M.max(options.toleranceAmount, M.div(totalDue.multiply(options.tolerancePercent), M.bd(1L), 2))
            if ((expected - totalDue).abs() > tol) {
                contradictory = true
                issues += Issue(
                    IssueCode.DECLARED_VS_TOTAL_MISMATCH,
                    "قيمة الذهب + المصنعية المعلنة + الرسوم = " + expected.money() + "، بينما إجمالي الفاتورة " + totalDue + ". البيانات متعارضة.",
                    "totalDue"
                )
            }
        }

        // 7) درجة اكتمال البيانات
        val completeness = when {
            contradictory -> Completeness.CONTRADICTORY
            ref == null || goldValue == null || totalDue == null -> Completeness.INSUFFICIENT_DATA
            hasUnspecified -> Completeness.ESTIMATED_INCOMPLETE
            else -> Completeness.COMPLETE
        }
        val definitive = completeness == Completeness.COMPLETE && inferred != null

        val label = when (completeness) {
            Completeness.COMPLETE -> LABEL_INFERRED
            Completeness.ESTIMATED_INCOMPLETE -> LABEL_INFERRED_ESTIMATE
            Completeness.CONTRADICTORY -> LABEL_CONTRADICTORY
            Completeness.INSUFFICIENT_DATA -> LABEL_UNDETERMINED
        }

        // 8) النتائج المشتقة
        val perGram = if (inferred != null && netTotalR != null) M.div(inferred, netTotalR, 2) else null
        val ratioGold = if (inferred != null && goldValue != null && goldValue > M.ZERO) M.pctOf(inferred, goldValue) else null
        val ratioInvoice = if (inferred != null && totalDue != null && totalDue > M.ZERO) M.pctOf(inferred, totalDue) else null
        val diff = if (declaredTotal != null && inferred != null) (declaredTotal - inferred).money() else null
        val totalCostPerGram = if (totalDue != null && netTotalR != null) M.div(totalDue, netTotalR, 2) else null

        val breakdown = mutableListOf<CalcLine>()
        goldValue?.let { breakdown += CalcLine("قيمة الذهب", it) }
        declaredTotal?.let { breakdown += CalcLine("المصنعية المعلنة في الفاتورة", it) }
        inferred?.let { breakdown += CalcLine("المصنعية المستنتجة", it, label) }
        draft.adjustments.filter { !it.isDiscount && it.known }.forEach {
            breakdown += CalcLine(it.label, it.amount)
        }
        draft.adjustments.filter { it.isDiscount }.forEach {
            breakdown += CalcLine(it.label, it.amount.negate())
        }
        totalDue?.let { breakdown += CalcLine("إجمالي المبلغ النهائي", it) }

        val costLines = mutableListOf<CalcLine>()
        if (netTotalR != null) {
            if (goldValue != null) costLines += CalcLine("تكلفة الذهب لكل جرام", M.div(goldValue, netTotalR, 2))
            if (inferred != null) costLines += CalcLine("المصنعية لكل جرام", M.div(inferred, netTotalR, 2))
            val addPerGram = M.div(additions, netTotalR, 2)
            if (addPerGram > M.ZERO) costLines += CalcLine("الرسوم والضرائب لكل جرام", addPerGram)
            val discPerGram = M.div(discounts, netTotalR, 2)
            if (discPerGram > M.ZERO) costLines += CalcLine("الخصم لكل جرام", discPerGram.negate())
            totalCostPerGram?.let { costLines += CalcLine("إجمالي تكلفة الشراء لكل جرام", it) }
        }

        return CalcResult(
            netGoldWeightTotal = netTotalR,
            goldValue = goldValue,
            declaredWorkmanship = declaredTotal,
            declaredWorkmanshipPerGram = declaredPerGram,
            inferredWorkmanship = inferred,
            inferredLabel = label,
            workmanshipPerGram = perGram,
            workmanshipRatioToGold = ratioGold,
            workmanshipRatioToInvoice = ratioInvoice,
            differenceDeclaredVsInferred = diff,
            totalCost = totalDue,
            totalCostPerGram = totalCostPerGram,
            completeness = completeness,
            definitive = definitive,
            issues = issues,
            costLines = costLines,
            breakdown = breakdown
        )
    }

    /** تحليل جاهز: يحل السعر المرجعي من اللقطات المحفوظة ثم يحسب. */
    fun resolveAndCalculate(
        draft: InvoiceDraft,
        snapshots: List<ReferencePriceSnapshot>,
        maxAgeHours: Long = 24,
        options: CalcOptions = CalcOptions()
    ): Pair<CalcResult, ReferencePriceResolver.Resolution?> {
        val karat = draft.items.mapNotNull { it.karat }.firstOrNull()
        if (draft.reference != null || karat == null || draft.issuedAt == null) {
            return calculate(draft, options) to null
        }
        val res = ReferencePriceResolver.resolve(snapshots, karat, draft.issuedAt, maxAgeHours)
        val withRef = draft.copy(
            reference = res.snapshot,
            referenceConvertedFromKarat = res.convertedFromKarat
        )
        return calculate(withRef, options) to res
    }
}
