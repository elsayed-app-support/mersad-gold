package com.mersad.gold.analyzer

import android.content.Context
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * محلل الفاتورة: صنف صنف، وبعدها إجمالي الفاتورة.
 *
 * قواعد ثابتة (من العميل):
 * - المقارنة بالمرجعية استرشادية — ممنوع أي حكم بأن المحل غش أو إن السعر غير قانوني.
 * - ممنوع اختراع رقم: الناقص يبقى ناقص، والصنف اللي مش قادرين نحكم عليه بنقول ليه.
 * - الكاش باك مايتخصمش من المدفوع؛ بيتعرض كمبلغ محتمل الاسترداد.
 * - عيار ١٨: مفيش مرجعية منشورة → «مقارنة غير متاحة» مش تقدير.
 * - الصنف بيتحسب لوحده، وتغيير صنف مايأثرش على التاني.
 */
object InvoiceAnalyzer {

    enum class Kind(val label: String) { WORKED("مشغول"), BAR("سبيكة"), COIN("جنيه"), SILVER("فضة") }

    enum class Status(val label: String) {
        COMPLETE("مكتمل"),
        PARTIAL("مكتمل جزئيًا"),
        NEEDS_REVIEW("يحتاج مراجعة"),
        NOT_ANALYZABLE("غير قابل للتحليل")
    }

    enum class Severity { ERROR, WARNING, INFO }

    /** A3 — موثوقية السعر المرجعي اللي التحليل اتعمل بيه. */
    enum class ReferenceReliability(val label: String) {
        VERIFIED("مؤكدة"),
        ESTIMATED("غير مؤكدة"),
        STALE("قديمة")
    }

    enum class Mode { BUY, SELL }
    enum class CashbackPackaging { WITH_BOX, WITHOUT_BOX }

    enum class RangeVerdict(val label: String) {
        BELOW("أقل من نطاق السوق المنشور"),
        IN_RANGE("داخل نطاق السوق المنشور"),
        ABOVE("أعلى من نطاق السوق المنشور")
    }

    data class Issue(val severity: Severity, val message: String)

    data class ItemInput(
        val name: String = "",
        val kind: Kind = Kind.WORKED,
        val karat: Int = 21,
        /** عدد القطع — بيتسجل في الجواز؛ الوزن المدخل هو الإجمالي (تعريف A7 لسه مفتوح عند المالك). */
        val pieces: Int = 1,
        val grossGrams: BigDecimal? = null,
        /** false معناها الفاتورة مش مذكورة فيها الفصوص — بنحسب على إنها من غير فصوص مع تحذير. */
        val stonesKnown: Boolean = false,
        val stonesGrams: BigDecimal? = null,
        val gramPrice: BigDecimal? = null,
        val workmanshipTotal: BigDecimal? = null,
        val workmanshipPerGram: BigDecimal? = null,
        /** الدمغة لو الفاتورة فصلتها؛ لو null بنحسبها من الجدول الرسمي. */
        val hallmarkStated: BigDecimal? = null,
        /** الضريبة لو الفاتورة فصلتها؛ لو null بنحسبها ١٤٪ على المصنعية. */
        val vatStated: BigDecimal? = null,
        val discount: BigDecimal? = null,
        /** سعر الإجمالي المكتوب في الفاتورة لهذا السطر (لو موجود). */
        val statedLineTotal: BigDecimal? = null,
        val cashbackPackaging: CashbackPackaging? = null
    )

    data class ItemResult(
        val input: ItemInput,
        val netGrams: BigDecimal?,
        val metalValue: BigDecimal?,
        val workmanship: BigDecimal?,
        val hallmark: BigDecimal?,
        val vat: BigDecimal?,
        val discount: BigDecimal,
        val total: BigDecimal?,
        val referencePerGram: BigDecimal?,
        val referenceTotal: BigDecimal?,
        val referenceDiff: BigDecimal?,
        val referenceDiffPercent: BigDecimal?,
        val referencePeriod: String?,
        val referenceNeedsUpdate: Boolean,
        val referenceIncludesHallmark: Boolean,
        /** نطاق سوق عيار ١٨ المنشور — مرجع المقارنة الأساسي لع١٨. */
        val rangeMin: BigDecimal? = null,
        val rangeMax: BigDecimal? = null,
        val rangeVerdict: RangeVerdict? = null,
        /** المتوسط المحاسبي الضريبي — سطر ثانوي، مش مصنعية سوق. */
        val officialAverage: BigDecimal? = null,
        val officialAverageLabel: String? = null,
        val cashback: BigDecimal?,
        val cashbackCondition: String?,
        val status: Status,
        val issues: List<Issue>
    )

    data class InvoiceResult(
        val items: List<ItemResult>,
        val metalTotal: BigDecimal,
        val workmanshipTotal: BigDecimal,
        val hallmarkTotal: BigDecimal,
        val vatTotal: BigDecimal,
        val discountTotal: BigDecimal,
        val cashbackTotal: BigDecimal,
        val payable: BigDecimal,
        val statedInvoiceTotal: BigDecimal?,
        val differenceFromStated: BigDecimal?,
        val status: Status,
        val issues: List<Issue>
    )

    private fun bd(v: BigDecimal?): BigDecimal = v ?: BigDecimal.ZERO

    /** حدود المعقولية — منقولة من المسار القديم قبل إزالته، وبتتحقق هنا بدل ما تضيع. */
    val MIN_PLAUSIBLE_GRAM_PRICE: BigDecimal = BigDecimal("100")
    val MAX_PLAUSIBLE_GRAM_PRICE: BigDecimal = BigDecimal("100000")

    /** نطاق سعر جرام الفضة (٩٩٩ حاليًا حوالي ٧٧ ج.م/جم) — منفصل عن الذهب. */
    val MIN_PLAUSIBLE_SILVER_PRICE: BigDecimal = BigDecimal("5")
    val MAX_PLAUSIBLE_SILVER_PRICE: BigDecimal = BigDecimal("5000")
    val MAX_PLAUSIBLE_PIECE_WEIGHT: BigDecimal = BigDecimal("500")

    /** حد أقصى مطلق لأي سطر فاتورة — فوقه الرقم مستحيل مش «سبيكة كبيرة». */
    val MAX_ABSOLUTE_WEIGHT: BigDecimal = BigDecimal("100000")

    /** دقة الحسابات الوسيطة: ٨ خانات، والتقريب النهائي للمبلغ بس. */
    const val INTERMEDIATE_SCALE: Int = 8

    private fun scale8(v: BigDecimal): BigDecimal = v.setScale(INTERMEDIATE_SCALE, RoundingMode.HALF_UP)

    fun analyzeItem(context: Context?, item: ItemInput, mode: Mode = Mode.BUY): ItemResult {
        val issues = ArrayList<Issue>()

        // العيار المدعوم
        val supported = if (item.kind == Kind.SILVER) listOf(0) else listOf(24, 21, 18)
        if (item.karat !in supported) {
            issues.add(Issue(Severity.ERROR, "عيار غير مدعوم: " + item.karat))
        }

        if (item.grossGrams == null || item.grossGrams.signum() <= 0) {
            issues.add(Issue(Severity.ERROR, "الوزن الإجمالي ناقص — مش ممكن نحسب من غير وزن."))
        }

        // عدد القطع: صفر أو سالب مستحيل في فاتورة.
        if (item.pieces <= 0) {
            issues.add(Issue(Severity.ERROR, "عدد القطع لازم يكون ١ على الأقل — المكتوب " + item.pieces + "."))
        }

        // معقولية الأرقام: رقم غلط من القراءة أو كتابة مش هيعدي بصمت.
        // المشغول فوق ٥٠٠ جم في قطعة واحدة تحذير (السبائك الكبيرة طبيعية)، وسعر جرام خارج المدى خطأ مانع.
        val gross = item.grossGrams
        if (gross != null && gross > MAX_ABSOLUTE_WEIGHT) {
            issues.add(
                Issue(
                    Severity.ERROR,
                    "الوزن " + gross.stripTrailingZeros().toPlainString() +
                        " جم مستحيل على سطر فاتورة واحد — راجع الرقم."
                )
            )
        }
        if (gross != null && item.kind == Kind.WORKED && gross > MAX_PLAUSIBLE_PIECE_WEIGHT) {
            issues.add(
                Issue(
                    Severity.WARNING,
                    "الوزن " + gross.stripTrailingZeros().toPlainString() +
                        " جم كبير على قطعة مشغول واحدة — راجع الرقم قبل الاعتماد."
                )
            )
        }
        // نطاق معقولية سعر الجرام مختلف بين الذهب والفضة — سعر جرام الفضة أقل بكتير.
        val minPrice = if (item.kind == Kind.SILVER) MIN_PLAUSIBLE_SILVER_PRICE else MIN_PLAUSIBLE_GRAM_PRICE
        val maxPrice = if (item.kind == Kind.SILVER) MAX_PLAUSIBLE_SILVER_PRICE else MAX_PLAUSIBLE_GRAM_PRICE
        item.gramPrice?.let { price ->
            if (price < minPrice || price > maxPrice) {
                issues.add(
                    Issue(
                        Severity.ERROR,
                        "سعر الجرام " + price.stripTrailingZeros().toPlainString() +
                            " خارج المدى المعقول (" + minPrice.stripTrailingZeros().toPlainString() +
                            "–" + maxPrice.stripTrailingZeros().toPlainString() + " ج.م) — راجع الرقم."
                    )
                )
            }
        }

        // الفصوص
        var netGrams: BigDecimal? = null
        if (item.grossGrams != null) {
            if (!item.stonesKnown) {
                // قاعدة المالك: تحذير واضح والحساب على أساس إنها من غير فصوص — مش افتراض ومش منع للحكم.
                issues.add(Issue(Severity.WARNING,
                    "الفصوص مش واضحة في الفاتورة — الحساب على أساس إنها من غير فصوص."))
                netGrams = item.grossGrams
            } else {
                val stones = item.stonesGrams
                if (stones == null) {
                    issues.add(Issue(Severity.ERROR, "تم تأكيد معرفة الفصوص لكن وزنها غير مدخل."))
                    netGrams = null
                } else if (stones.signum() < 0) {
                    issues.add(Issue(Severity.ERROR, "وزن الفصوص لا يمكن أن يكون سالبًا."))
                    netGrams = null
                } else if (stones >= item.grossGrams) {
                    issues.add(Issue(Severity.ERROR, "وزن الفصوص أكبر من أو يساوي الوزن الإجمالي — راجع الفاتورة."))
                    netGrams = null
                } else {
                    netGrams = item.grossGrams - stones
                }
            }
        }

        // سعر الجرام
        if (item.gramPrice == null) {
            issues.add(Issue(Severity.ERROR, "سعر الجرام مش موجود — مفيش قيمة ذهب ولا مقارنة."))
        }

        val metalValue = if (netGrams != null && item.gramPrice != null)
            netGrams.multiply(item.gramPrice).setScale(2, RoundingMode.HALF_UP) else null

        // المصنعية: مبلغ ثابت أو لكل جرام
        val workmanship: BigDecimal? = if (mode == Mode.SELL) null else when {
            item.workmanshipTotal != null -> item.workmanshipTotal
            item.workmanshipPerGram != null && netGrams != null ->
                item.workmanshipPerGram.multiply(netGrams).setScale(2, RoundingMode.HALF_UP)
            else -> null
        }
        if (workmanship == null && mode == Mode.BUY) {
            issues.add(Issue(Severity.WARNING, "المصنعية مش مذكورة في الفاتورة — اكتبها عشان تتحسب."))
        }

        // الدمغة
        val hallmarkKind = when (item.kind) {
            Kind.WORKED -> InvoiceMath.Kind.WORKED
            Kind.BAR -> InvoiceMath.Kind.BAR
            Kind.COIN -> InvoiceMath.Kind.COIN
            Kind.SILVER -> InvoiceMath.Kind.WORKED
        }
        val hallmarkAuto = if (item.grossGrams != null)
            InvoiceMath.hallmarkPerGram(hallmarkKind, item.grossGrams)
                ?.multiply(item.grossGrams)?.setScale(2, RoundingMode.HALF_UP) else null
        val hallmark = if (mode == Mode.SELL) null else item.hallmarkStated ?: hallmarkAuto
        if (item.kind == Kind.SILVER) {
            issues.add(Issue(Severity.INFO, "الفضة الخام معفية من الضريبة — راجع بند الفاتورة."))
        }

        // الضريبة
        val vat = if (mode == Mode.SELL) null else item.vatStated ?: workmanship?.multiply(InvoiceMath.VAT_RATE)?.setScale(2, RoundingMode.HALF_UP)

        val discount = bd(item.discount)
        if (discount.signum() < 0) {
            issues.add(Issue(Severity.ERROR, "الخصم أو الاستقطاع لا يمكن أن يكون سالبًا."))
        }
        val hasBlockingInputError = issues.any { it.severity == Severity.ERROR }
        var total = if (!hasBlockingInputError && metalValue != null &&
            (mode == Mode.SELL || workmanship != null)) {
            if (mode == Mode.SELL) metalValue.subtract(discount).setScale(2, RoundingMode.HALF_UP)
            else bd(metalValue).add(bd(workmanship)).add(bd(hallmark)).add(bd(vat)).subtract(discount)
                .setScale(2, RoundingMode.HALF_UP)
        } else null
        // ٥: خصم أكبر من قيمة الصنف كان بيطلع صافي سالب ويتصنّف مكتمل.
        if (total != null && total.signum() < 0) {
            issues.add(Issue(Severity.ERROR,
                "الخصم أو الاستقطاع (" + discount.toPlainString() + ") أكبر من قيمة الصنف، فالصافي سالب — راجعه."))
            total = null
        }

        if (total != null && item.statedLineTotal != null) {
            val d = (total - item.statedLineTotal).abs()
            if (d > BigDecimal("1")) {
                issues.add(Issue(Severity.WARNING, "إجمالي الصنف في الفاتورة (" +
                    item.statedLineTotal.toPlainString() + ") مختلف عن المحسوب (" + total.toPlainString() + ")."))
            }
        }

        // المرجعية: BTC بس، وبنفس العيار — مفيش استعارة عيار أو نوع تاني
        var approxRef = false
        var refPerGram: BigDecimal? = null
        var refPeriod: String? = null
        var refNeedsUpdate = false
        if (mode == Mode.BUY && context != null && item.karat in supported) {
            val table = ReferenceTables.tables(context)[item.karat]
            if (table != null && table.rows.isNotEmpty()) {
                val candidates = if (item.grossGrams != null)
                    ReferenceTables.candidates(context, item.karat, item.grossGrams, item.name) else emptyList()
                val row = candidates.firstOrNull()
                if (row != null) {
                    refPerGram = row.workmanshipPerGram
                    refPeriod = table.periodLabel
                    refNeedsUpdate = table.needsUpdate
                    if (ReferenceTables.isApproximate(row, item.grossGrams!!)) {
                        approxRef = true
                        issues.add(Issue(Severity.INFO, "المرجعية لأقرب وزن منشور (" + row.name +
                            ") — مش نفس الوزن بالظبط."))
                    }
                }
            }
        }
        // عيار ١٨: المرجع الأساسي نطاق سوقي منشور، والمتوسط الرسمي سطر ثانوي.
        var rangeMin: BigDecimal? = null
        var rangeMax: BigDecimal? = null
        var verdict: RangeVerdict? = null
        var officialAvg: BigDecimal? = null
        var officialLabel: String? = null
        if (mode == Mode.BUY && context != null && item.karat == 18) {
            val r18 = ReferenceTables.range18(context)
            if (r18 != null) {
                rangeMin = r18.min
                rangeMax = r18.max
                officialAvg = r18.officialAverage
                officialLabel = r18.officialLabel
                val perGramCharged = when {
                    item.workmanshipPerGram != null -> item.workmanshipPerGram
                    workmanship != null && netGrams != null && netGrams.signum() != 0 ->
                        scale8(workmanship.divide(netGrams, INTERMEDIATE_SCALE, RoundingMode.HALF_UP))
                    else -> null
                }
                if (perGramCharged != null) {
                    verdict = when {
                        perGramCharged < r18.min -> RangeVerdict.BELOW
                        perGramCharged > r18.max -> RangeVerdict.ABOVE
                        else -> RangeVerdict.IN_RANGE
                    }
                    issues.add(Issue(Severity.INFO,
                        "المرجعية نطاق سوق منشور " + r18.min.toPlainString() + "–" + r18.max.toPlainString() +
                            " ج/جم — المصنعية في السطر " + perGramCharged.toPlainString() + " ج/جم"))
                }
                if (r18.officialAverage != null) {
                    issues.add(Issue(Severity.INFO,
                        (r18.officialLabel ?: "متوسط محاسبي") + ": " + r18.officialAverage.toPlainString() + " ج/جم"))
                }
            }
        }

        val refTotal = if (refPerGram != null && netGrams != null)
            refPerGram.multiply(netGrams).setScale(2, RoundingMode.HALF_UP) else null
        val refDiff = if (workmanship != null && refTotal != null) workmanship - refTotal else null
        val refDiffPct = if (refDiff != null && refTotal != null && refTotal.signum() != 0)
            refDiff.multiply(BigDecimal(100)).divide(refTotal, 1, RoundingMode.HALF_UP) else null
        if (workmanship != null && refTotal == null) {
            issues.add(Issue(Severity.INFO, "مفيش مرجعية منشورة مطابقة للنوع والعيار ده — المقارنة بالـ٥٪ المتعارف عليها."))
        }

        // الكاش باك من جدول BTC فقط؛ لا نفترض وجود العلبة أو غيابها.
        var cashback: BigDecimal? = null
        var cashbackCondition: String? = null
        if (mode == Mode.BUY && context != null && item.karat in listOf(21, 24) &&
            netGrams != null && issues.none { it.severity == Severity.ERROR }) {
            val cashbackCandidates = if (item.name.isNotBlank())
                ReferenceTables.candidates(context, item.karat, item.grossGrams ?: netGrams, item.name)
            else emptyList()
            val row = cashbackCandidates.singleOrNull()
            if (row != null) {
                val rate = when {
                    row.cashbackSingle != null -> row.cashbackSingle
                    item.cashbackPackaging == CashbackPackaging.WITH_BOX -> row.cashbackWithBox
                    item.cashbackPackaging == CashbackPackaging.WITHOUT_BOX -> row.cashbackWithoutBox
                    else -> null
                }
                if (rate != null) {
                    cashback = rate.multiply(netGrams).setScale(2, RoundingMode.HALF_UP)
                    cashbackCondition = when {
                        row.cashbackSingle != null -> "القيمة المعلنة في جدول BTC"
                        item.cashbackPackaging == CashbackPackaging.WITH_BOX -> "بشرط وجود العلبة الأصلية"
                        else -> "حسب جدول BTC بدون العلبة"
                    }
                } else if (item.cashbackPackaging == null &&
                    (row.cashbackWithBox != null || row.cashbackWithoutBox != null)) {
                    cashbackCondition = "حدد حالة العلبة لمعرفة قيمة الكاش باك"
                } else {
                    cashbackCondition = "لا توجد قيمة كاش باك منشورة لهذا الصنف/الشرط"
                }
            } else {
                cashbackCondition = if (cashbackCandidates.size > 1)
                    "الصنف له أكثر من مطابقة محتملة — الكاش باك غير محدد"
                else "مفيش مرجعية منشورة للكاش باك على الصنف ده"
            }
        } else if (mode == Mode.BUY && issues.any { it.severity == Severity.ERROR }) {
            cashbackCondition = "غير محسوب — راجع البيانات الناقصة أو غير الصحيحة"
        } else if (mode == Mode.BUY && netGrams == null) {
            cashbackCondition = "غير محسوب — وزن الذهب الصافي غير مؤكد"
        } else if (mode == Mode.BUY) {
            cashbackCondition = "الكاش باك غير متاح دون مرجعية مطابقة"
        }

        // الحالة
        val hasCore = netGrams != null && item.gramPrice != null
        val hasRawCore = item.grossGrams != null && item.grossGrams.signum() > 0 && item.gramPrice != null
        val status = when {
            !hasCore && !hasRawCore -> Status.NOT_ANALYZABLE
            issues.any { it.severity == Severity.ERROR } -> Status.NEEDS_REVIEW
            // ٤: وضع البيع مع فصوص غير معروفة بيحسب الوزن كله ذهب، فمينفعش يبقى «مكتمل».
            mode == Mode.SELL -> if (item.stonesKnown) Status.COMPLETE else Status.PARTIAL
            workmanship == null || (refTotal == null && verdict == null) || approxRef -> Status.PARTIAL
            else -> Status.COMPLETE
        }

        return ItemResult(
            input = item,
            netGrams = netGrams,
            metalValue = metalValue,
            workmanship = workmanship,
            hallmark = hallmark,
            vat = vat,
            discount = discount,
            total = total,
            referencePerGram = refPerGram,
            referenceTotal = refTotal,
            referenceDiff = refDiff,
            referenceDiffPercent = refDiffPct,
            referencePeriod = refPeriod,
            referenceNeedsUpdate = refNeedsUpdate,
            referenceIncludesHallmark = true,
            rangeMin = rangeMin,
            rangeMax = rangeMax,
            rangeVerdict = verdict,
            officialAverage = officialAvg,
            officialAverageLabel = officialLabel,
            cashback = cashback,
            cashbackCondition = cashbackCondition,
            status = status,
            issues = issues
        )
    }

    fun analyze(
        context: Context?,
        items: List<ItemInput>,
        statedInvoiceTotal: BigDecimal? = null,
        mode: Mode = Mode.BUY,
        reliability: ReferenceReliability = ReferenceReliability.VERIFIED
    ): InvoiceResult {
        val results = items.map { analyzeItem(context, it, mode) }
        val issues = ArrayList<Issue>()

        // A3: المرجعية غير المؤكدة أو القديمة مابتديش نتيجة مكتملة زي المؤكدة.
        if (reliability != ReferenceReliability.VERIFIED) {
            issues.add(
                Issue(
                    if (reliability == ReferenceReliability.STALE) Severity.WARNING else Severity.INFO,
                    "الأسعار المرجعية المستخدمة في المقارنة " + reliability.label +
                        " — النتيجة تقديرية ومش قطعية، وحدّث الأسعار لو عايز مقارنة موثوقة."
                )
            )
        }

        val metal = results.mapNotNull { it.metalValue }.fold(BigDecimal.ZERO, BigDecimal::add)
        val work = results.mapNotNull { it.workmanship }.fold(BigDecimal.ZERO, BigDecimal::add)
        val hallmark = results.mapNotNull { it.hallmark }.fold(BigDecimal.ZERO, BigDecimal::add)
        val vat = results.mapNotNull { it.vat }.fold(BigDecimal.ZERO, BigDecimal::add)
        val discount = results.map { it.discount }.fold(BigDecimal.ZERO, BigDecimal::add)
        val payable = results.mapNotNull { it.total }.fold(BigDecimal.ZERO, BigDecimal::add)

        val allItemTotalsAvailable = results.isNotEmpty() && results.all { it.total != null }
        val diff = if (statedInvoiceTotal != null && allItemTotalsAvailable)
            payable - statedInvoiceTotal else null
        if (diff != null && diff.abs() > BigDecimal("1")) {
            issues.add(Issue(Severity.WARNING, "مجموع الأصناف (" + payable.toPlainString() +
                ") مش مطابق لإجمالي الفاتورة المكتوب (" + statedInvoiceTotal!!.toPlainString() + ")."))
        }
        if (results.isEmpty()) {
            issues.add(Issue(Severity.ERROR, "مفيش أصناف — مش ممكن تحليل فاتورة فاضية."))
        }
        results.forEachIndexed { i, r ->
            r.issues.filter { it.severity == Severity.ERROR }.forEach {
                issues.add(Issue(Severity.ERROR, "صنف " + (i + 1) + ": " + it.message))
            }
        }

        val status = when {
            results.isEmpty() || results.all { it.status == Status.NOT_ANALYZABLE } -> Status.NOT_ANALYZABLE
            reliability != ReferenceReliability.VERIFIED && results.all { it.status == Status.COMPLETE } ->
                Status.PARTIAL
            results.any { it.status == Status.NEEDS_REVIEW } ||
                issues.any { it.severity == Severity.ERROR } ||
                (diff != null && diff.abs() > BigDecimal("1")) -> Status.NEEDS_REVIEW
            results.any { it.status == Status.PARTIAL } -> Status.PARTIAL
            else -> Status.COMPLETE
        }

        return InvoiceResult(
            items = results,
            metalTotal = metal,
            workmanshipTotal = work,
            hallmarkTotal = hallmark,
            vatTotal = vat,
            discountTotal = discount,
            cashbackTotal = results.mapNotNull { it.cashback }.fold(BigDecimal.ZERO, BigDecimal::add),
            payable = payable,
            statedInvoiceTotal = statedInvoiceTotal,
            differenceFromStated = diff,
            status = status,
            issues = issues
        )
    }
}
