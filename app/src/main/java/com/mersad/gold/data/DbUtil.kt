package com.mersad.gold.data

import java.math.BigDecimal
import java.math.RoundingMode

internal fun BigDecimal?.toDb(): String? =
    this?.setScale(4, RoundingMode.HALF_UP)?.stripTrailingZeros()?.toPlainString()

internal fun String?.toBd(): BigDecimal? =
    this?.takeIf { it.isNotBlank() }?.toBigDecimalOrNull()

internal fun Boolean.toIntFlag(): Int = if (this) 1 else 0
