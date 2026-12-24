package com.mersad.gold.domain

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.LocalDateTime

/** أدوات حسابية موحدة: كل العمليات المالية بـ BigDecimal مع تقريب HALF_UP. */
object M {
    val ZERO: BigDecimal = BigDecimal("0")

    fun bd(v: String): BigDecimal = BigDecimal(v)
    fun bd(v: Long): BigDecimal = BigDecimal.valueOf(v)
    fun bd(v: Double): BigDecimal = BigDecimal.valueOf(v)

    fun div(a: BigDecimal, b: BigDecimal, scale: Int = 4): BigDecimal =
        if (b.compareTo(ZERO) == 0) ZERO else a.divide(b, scale, RoundingMode.HALF_UP)

    /** نسبة مئوية = (الجزء ÷ الكل) × 100 */
    fun pctOf(part: BigDecimal, whole: BigDecimal): BigDecimal =
        if (whole.compareTo(ZERO) == 0) ZERO else div(part.multiply(BigDecimal("100")), whole, 2).pct()

    fun isPositive(v: BigDecimal?): Boolean = v != null && v.compareTo(ZERO) > 0
    fun max(a: BigDecimal, b: BigDecimal): BigDecimal = if (a >= b) a else b
    fun abs(v: BigDecimal): BigDecimal = v.abs()
}

/** تقريب مالي إلى منزلتين. */
fun BigDecimal.money(): BigDecimal = this.setScale(2, RoundingMode.HALF_UP)

/** تقريب الكميات (أوزان) إلى ثلاث منازل. */
fun BigDecimal.qty(): BigDecimal = this.setScale(3, RoundingMode.HALF_UP)

/** تقريب النسب المئوية إلى منزلتين. */
fun BigDecimal.pct(): BigDecimal = this.setScale(2, RoundingMode.HALF_UP)

enum class Karat(val value: Int, val arabic: String) {
    K18(18, "عيار ١٨"),
    K21(21, "عيار ٢١"),
    K22(22, "عيار ٢٢"),
    K24(24, "عيار ٢٤");

    /** معامل النقاء النسبي مقابل عيار ٢٤، يستخدم فقط للتحويل الموثق بين الأعيرة. */
    val purity: BigDecimal get() = M.div(M.bd(value.toLong()), M.bd(24L), 6)

    companion object {
        fun of(v: Int?): Karat? = values().firstOrNull { it.value == v }
        fun label(v: Int?): String = of(v)?.arabic ?: "عيار غير محدد"
    }
}

enum class Reliability(val arabic: String) {
    VERIFIED("مؤكد"),
    ESTIMATED("تقديري"),
    UNVERIFIED("غير موثق")
}

/** لقطة سعر تاريخية. لا تُستبدل أبدًا بسعر اليوم. */
data class ReferencePriceSnapshot(
    val id: Long = 0,
    val karat: Int,
    val pricePerGram: BigDecimal,
    val dateTime: LocalDateTime,
    val source: String,
    val sourceUpdatedAt: LocalDateTime? = null,
    val reliability: Reliability = Reliability.ESTIMATED,
    val notes: String = ""
) {
    val karatLabel: String get() = Karat.label(karat)
}

data class InvoiceItem(
    val id: Long = 0,
    val description: String = "",
    val karat: Int? = null,
    val pieces: Int = 1,
    val grossWeight: BigDecimal? = null,
    val stoneWeight: BigDecimal? = null,
    val netGoldWeight: BigDecimal? = null,
    val declaredWorkmanshipTotal: BigDecimal? = null,
    val declaredWorkmanshipPerGram: BigDecimal? = null
) {
    /** الوزن الصافي: المذكور، أو الإجمالي ناقص الأحجار. */
    fun resolvedNetWeight(): BigDecimal? {
        netGoldWeight?.let { if (it.compareTo(M.ZERO) > 0) return it }
        val g = grossWeight ?: return null
        val s = stoneWeight ?: M.ZERO
        val net = g - s
        return if (net.compareTo(M.ZERO) > 0) net else null
    }
}

enum class AdjustmentType(val arabic: String, val isDiscount: Boolean) {
    STAMP("الدمغة", false),
    TAX("الضرائب", false),
    FEES("رسوم إضافية", false),
    OTHER("بند آخر", false),
    DISCOUNT("خصم", true),
    UNSPECIFIED("بند غير مفصل", false);

    companion object {
        fun of(name: String?): AdjustmentType = values().firstOrNull { it.name == name } ?: UNSPECIFIED
    }
}

data class Adjustment(
    val type: AdjustmentType,
    val label: String = type.arabic,
    val amount: BigDecimal,
    /** false = المبلغ مجهول أو البند غير مفصل، فيمنع النتيجة القطعية. */
    val known: Boolean = true
) {
    val isDiscount: Boolean get() = type.isDiscount
}

enum class Completeness(val arabic: String) {
    COMPLETE("بيانات مكتملة: يمكن إجراء الحساب"),
    ESTIMATED_INCOMPLETE("بيانات غير مكتملة: النتيجة تقديرية"),
    CONTRADICTORY("بيانات متعارضة: يلزم تصحيح الفاتورة"),
    INSUFFICIENT_DATA("لا توجد بيانات كافية: لا يمكن إصدار نتيجة موثوقة")
}

enum class IssueCode {
    WEIGHT_MISSING,
    KARAT_MISSING,
    NET_WEIGHT_UNKNOWN,
    REFERENCE_PRICE_MISSING,
    REFERENCE_PRICE_STALE,
    REFERENCE_PRICE_CONVERTED,
    TOTAL_MISSING,
    UNSPECIFIED_ADJUSTMENT,
    NEGATIVE_WORKMANSHIP,
    DECLARED_VS_TOTAL_MISMATCH,
    DECLARED_VS_PER_GRAM_MISMATCH,
    WEIGHT_IMPLAUSIBLE,
    PRICE_IMPLAUSIBLE,
    OCR_LOW_CONFIDENCE,
    OLD_INVOICE_CURRENT_PRICE_BLOCKED
}

data class Issue(
    val code: IssueCode,
    val message: String,
    val field: String? = null,
    val blocking: Boolean = false
)

data class CalcLine(val label: String, val amount: BigDecimal, val note: String? = null)

/** مسودة الفاتورة كما يدخلها المستخدم بعد المراجعة. */
data class InvoiceDraft(
    val merchantName: String = "",
    val invoiceNumber: String = "",
    val issuedAt: LocalDateTime? = null,
    val workType: String = "",
    val items: List<InvoiceItem> = emptyList(),
    val adjustments: List<Adjustment> = emptyList(),
    val declaredWorkmanshipTotal: BigDecimal? = null,
    val declaredWorkmanshipPerGram: BigDecimal? = null,
    val totalDue: BigDecimal? = null,
    val totalBeforeDiscount: BigDecimal? = null,
    val reference: ReferencePriceSnapshot? = null,
    val referenceConvertedFromKarat: Int? = null,
    val offeredGramPrice: BigDecimal? = null,
    val region: String = "",
    val designComplexity: String = "",
    val notes: String = ""
)

data class CalcResult(
    val netGoldWeightTotal: BigDecimal?,
    val goldValue: BigDecimal?,
    val declaredWorkmanship: BigDecimal?,
    val declaredWorkmanshipPerGram: BigDecimal?,
    val inferredWorkmanship: BigDecimal?,
    val inferredLabel: String,
    val workmanshipPerGram: BigDecimal?,
    val workmanshipRatioToGold: BigDecimal?,
    val workmanshipRatioToInvoice: BigDecimal?,
    val differenceDeclaredVsInferred: BigDecimal?,
    val totalCost: BigDecimal?,
    val totalCostPerGram: BigDecimal?,
    val completeness: Completeness,
    val definitive: Boolean,
    val issues: List<Issue>,
    val costLines: List<CalcLine>,
    val breakdown: List<CalcLine>
)
