package com.mersad.gold

import com.mersad.gold.domain.Adjustment
import com.mersad.gold.domain.AdjustmentType
import com.mersad.gold.domain.InvoiceDraft
import com.mersad.gold.domain.InvoiceItem
import com.mersad.gold.domain.Karat
import com.mersad.gold.domain.Reliability
import com.mersad.gold.domain.ReferencePriceSnapshot
import java.math.BigDecimal
import java.time.LocalDateTime

object Fx {

    val AT: LocalDateTime = LocalDateTime.of(2026, 12, 18, 14, 30)

    fun bd(v: String): BigDecimal = BigDecimal(v)

    fun ref21(price: String = "5000", at: LocalDateTime = AT, karat: Int = 21): ReferencePriceSnapshot =
        ReferencePriceSnapshot(
            id = 1,
            karat = karat,
            pricePerGram = bd(price),
            dateTime = at,
            source = "لقطة يدوية - البورصة المصرية",
            sourceUpdatedAt = at,
            reliability = Reliability.VERIFIED,
            notes = ""
        )

    fun item(
        karat: Int? = 21,
        gross: String? = "10",
        stones: String? = null,
        net: String? = null,
        wmTotal: String? = null,
        wmPerGram: String? = null
    ): InvoiceItem = InvoiceItem(
        description = "",
        karat = karat,
        pieces = 1,
        grossWeight = gross?.let { bd(it) },
        stoneWeight = stones?.let { bd(it) },
        netGoldWeight = net?.let { bd(it) },
        declaredWorkmanshipTotal = wmTotal?.let { bd(it) },
        declaredWorkmanshipPerGram = wmPerGram?.let { bd(it) }
    )

    fun draft(
        items: List<InvoiceItem> = listOf(item()),
        adjustments: List<Adjustment> = listOf(Adjustment(AdjustmentType.FEES, amount = bd("500"))),
        totalDue: String? = "54000",
        declaredWm: String? = null,
        declaredWmPerGram: String? = null,
        reference: ReferencePriceSnapshot? = ref21(),
        issuedAt: LocalDateTime? = AT,
        convertedFrom: Int? = null
    ): InvoiceDraft = InvoiceDraft(
        merchantName = "محل الذهب",
        invoiceNumber = "INV-1",
        issuedAt = issuedAt,
        workType = "خاتم",
        items = items,
        adjustments = adjustments,
        declaredWorkmanshipTotal = declaredWm?.let { bd(it) },
        declaredWorkmanshipPerGram = declaredWmPerGram?.let { bd(it) },
        totalDue = totalDue?.let { bd(it) },
        reference = reference,
        referenceConvertedFromKarat = convertedFrom,
        region = "القاهرة",
        designComplexity = "بسيط"
    )
}
