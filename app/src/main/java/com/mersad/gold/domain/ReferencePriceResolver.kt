package com.mersad.gold.domain

import java.time.Duration
import java.time.LocalDateTime

/**
 * يختار لقطة السعر التاريخية المناسبة لوقت المعاملة.
 * قاعدة صارمة: لا يُستخدم سعر اليوم لتحليل فاتورة قديمة، ولا يُستبدل السعر الناقص بأحدث سعر.
 */
object ReferencePriceResolver {

    data class Resolution(
        val snapshot: ReferencePriceSnapshot?,
        val convertedFromKarat: Int? = null,
        val available: Boolean,
        val reason: String? = null,
        /** صحيح عندما توجد لقطات أحدث فقط من وقت المعاملة؛ هنا يتوقف الحساب ولا يُستخدم سعر اليوم. */
        val onlyNewerPricesExist: Boolean = false
    )

    const val REASON_NO_MATCH = "لا توجد لقطة سعر تاريخية مطابقة لوقت المعاملة. السعر المرجعي غير متاح، ولا يُستخدم سعر اليوم بدلًا منه."
    const val REASON_ONLY_NEWER = "اللقطات المتاحة كلها أحدث من وقت المعاملة. لا يُستخدم سعر اليوم لتحليل فاتورة قديمة، فالسعر المرجعي غير متاح."
    const val REASON_NO_SNAPSHOTS = "لا توجد لقطات سعر محفوظة. السعر المرجعي غير متاح."

    fun resolve(
        snapshots: List<ReferencePriceSnapshot>,
        karat: Int,
        at: LocalDateTime,
        maxAgeHours: Long = 24,
        allowCrossKaratConversion: Boolean = true
    ): Resolution {
        if (snapshots.isEmpty()) return Resolution(null, available = false, reason = REASON_NO_SNAPSHOTS)

        val window = Duration.ofHours(maxAgeHours)
        fun inWindow(s: ReferencePriceSnapshot): Boolean {
            if (s.dateTime.isAfter(at)) return false
            return Duration.between(s.dateTime, at) <= window
        }

        val sameKarat = snapshots.filter { it.karat == karat && inWindow(it) }
            .maxByOrNull { it.dateTime }
        if (sameKarat != null) return Resolution(sameKarat, available = true)

        if (allowCrossKaratConversion) {
            val other = snapshots.filter { it.karat != karat && inWindow(it) }
                .maxByOrNull { it.dateTime }
            if (other != null) {
                return Resolution(
                    other,
                    convertedFromKarat = other.karat,
                    available = true,
                    reason = "لا توجد لقطة لعيار " + karat + " في هذا التوقيت. استُخدم سعر " + Karat.label(other.karat) + " بعد تحويل حسابي موثق بنسبة النقاء."
                )
            }
        }

        val newer = snapshots.filter { it.dateTime.isAfter(at) }
        return if (newer.isNotEmpty()) {
            Resolution(null, available = false, reason = REASON_ONLY_NEWER, onlyNewerPricesExist = true)
        } else {
            Resolution(null, available = false, reason = REASON_NO_MATCH)
        }
    }
}
