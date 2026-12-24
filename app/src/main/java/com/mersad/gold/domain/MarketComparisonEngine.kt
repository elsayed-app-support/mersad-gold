package com.mersad.gold.domain

import java.math.BigDecimal
import java.time.LocalDate

data class MarketSample(
    val id: Long = 0,
    val karat: Int,
    val netWeight: BigDecimal,
    val workType: String = "",
    val designComplexity: String = "",
    val region: String = "",
    val transactionDate: LocalDate,
    val workmanshipPerGram: BigDecimal
)

data class MarketComparison(
    val available: Boolean,
    val invoiceWorkmanshipPerGram: BigDecimal?,
    val average: BigDecimal? = null,
    val min: BigDecimal? = null,
    val max: BigDecimal? = null,
    val sampleCount: Int = 0,
    val region: String = "",
    val lastUpdated: LocalDate? = null,
    val differenceFromAverage: BigDecimal? = null,
    val differencePercent: BigDecimal? = null,
    val verdict: String,
    val notes: List<String> = emptyList()
)

/**
 * مقارنة المصنعية بالعينات المحلية المخزنة على الجهاز فقط.
 * حد أدنى ٥ عينات، وتوصيفات موضوعية بدون أي اتهام لتاجر.
 */
object MarketComparisonEngine {

    const val MIN_SAMPLES = 5
    const val MSG_INSUFFICIENT = "لا تتوفر عينات مقارنة كافية"
    const val VERDICT_ABOVE = "المصنعية أعلى من متوسط العينات المتاحة"
    const val VERDICT_WITHIN = "المصنعية ضمن النطاق المرصود"
    const val VERDICT_BELOW = "المصنعية أقل من متوسط العينات المتاحة"
    const val VERDICT_REVIEW = "يوجد فرق يحتاج إلى مراجعة"

    fun compare(
        invoiceWorkmanshipPerGram: BigDecimal?,
        karat: Int?,
        netWeight: BigDecimal?,
        workType: String,
        designComplexity: String,
        region: String,
        at: LocalDate,
        samples: List<MarketSample>,
        weightBandPercent: Int = 30,
        windowDays: Long = 365
    ): MarketComparison {
        val notes = mutableListOf<String>()
        if (invoiceWorkmanshipPerGram == null || karat == null || netWeight == null) {
            return MarketComparison(
                available = false,
                invoiceWorkmanshipPerGram = invoiceWorkmanshipPerGram,
                verdict = MSG_INSUFFICIENT,
                notes = listOf("بيانات الفاتورة غير مكتملة، فلا يمكن بناء مقارنة.")
            )
        }

        val band = M.div(netWeight.multiply(M.bd(weightBandPercent.toLong())), M.bd(100L), 3)
        val lowW = netWeight - band
        val highW = netWeight + band
        val from = at.minusDays(windowDays)

        val similar = samples.filter { s ->
            s.karat == karat &&
                s.netWeight >= lowW && s.netWeight <= highW &&
                (workType.isBlank() || s.workType.isBlank() || s.workType == workType) &&
                (designComplexity.isBlank() || s.designComplexity.isBlank() || s.designComplexity == designComplexity) &&
                (region.isBlank() || s.region.isBlank() || s.region == region) &&
                !s.transactionDate.isBefore(from) && !s.transactionDate.isAfter(at)
        }

        if (similar.size < MIN_SAMPLES) {
            return MarketComparison(
                available = false,
                invoiceWorkmanshipPerGram = invoiceWorkmanshipPerGram,
                sampleCount = similar.size,
                region = region,
                verdict = MSG_INSUFFICIENT,
                notes = listOf("عدد العينات المطابقة " + similar.size + " والحد الأدنى " + MIN_SAMPLES + ".")
            )
        }

        val values = similar.map { it.workmanshipPerGram }
        val sum = values.fold(M.ZERO) { a, b -> a + b }
        val avg = M.div(sum, M.bd(values.size.toLong()), 2)
        val minV = values.minOrNull()!!
        val maxV = values.maxOrNull()!!
        val diff = (invoiceWorkmanshipPerGram - avg).money()
        val diffPct = if (avg > M.ZERO) M.pctOf(diff, avg) else null
        val lastUpdated = similar.map { it.transactionDate }.maxOrNull()

        if (region.isBlank()) notes += "المقارنة تمت على كل المناطق المسجلة لعدم تحديد منطقة."

        val highThreshold = M.div(avg.multiply(M.bd(110L)), M.bd(100L), 2)
        val lowThreshold = M.div(avg.multiply(M.bd(90L)), M.bd(100L), 2)
        val verdict = when {
            invoiceWorkmanshipPerGram > maxV || invoiceWorkmanshipPerGram < minV -> VERDICT_REVIEW
            invoiceWorkmanshipPerGram > highThreshold -> VERDICT_ABOVE
            invoiceWorkmanshipPerGram < lowThreshold -> VERDICT_BELOW
            else -> VERDICT_WITHIN
        }

        return MarketComparison(
            available = true,
            invoiceWorkmanshipPerGram = invoiceWorkmanshipPerGram,
            average = avg,
            min = minV,
            max = maxV,
            sampleCount = similar.size,
            region = region,
            lastUpdated = lastUpdated,
            differenceFromAverage = diff,
            differencePercent = diffPct,
            verdict = verdict,
            notes = notes
        )
    }
}
