package com.mersad.gold.prices

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * E2 — إجمالي المحفظة.
 *
 * العيب القديم: التكلفة كانت بتتجمع جوه فرع «فيه سعر»، فأصل ليه تكلفة وسعر ناقص
 * كان بيتستبعد من التكلفة كمان، والربح كان بيتحسب بين مجموعتين مختلفتين.
 *
 * القاعدة هنا: التكلفة لكل الأصول المعروفة، والقيمة الحالية للأصول اللي ليها سعر بس،
 * والربح/الخسارة على نفس المجموعة (اللي عندها قيمة وتكلفة)، والإجمالي بيتوسم جزئي لو فيه أصل بلا سعر.
 */
data class WalletSummary(
    val pricedValue: BigDecimal,
    val totalCost: BigDecimal,
    val pricedCost: BigDecimal,
    val pricedCount: Int,
    val unpricedCount: Int
) {
    val partial: Boolean get() = unpricedCount > 0

    /** الفرق عن التكلفة محسوب على الأصول اللي ليها سعر وتكلفة بس — مش على المجموع كله. */
    val profitOnPriced: BigDecimal? get() = if (pricedCost.signum() > 0) pricedValue.subtract(pricedCost) else null
}

object WalletMath {

    fun summarize(assets: List<WalletAsset>, priceOf: (WalletAsset) -> BigDecimal?): WalletSummary {
        var pricedValue = BigDecimal.ZERO
        var totalCost = BigDecimal.ZERO
        var pricedCost = BigDecimal.ZERO
        var pricedCount = 0
        var unpricedCount = 0

        assets.forEach { a ->
            a.cost?.let { totalCost = totalCost.add(it) }
            val price = priceOf(a)
            if (price == null) {
                unpricedCount++
            } else {
                pricedCount++
                pricedValue = pricedValue.add(a.grams.multiply(price).setScale(2, RoundingMode.HALF_UP))
                a.cost?.let { pricedCost = pricedCost.add(it) }
            }
        }

        return WalletSummary(pricedValue, totalCost, pricedCost, pricedCount, unpricedCount)
    }
}
