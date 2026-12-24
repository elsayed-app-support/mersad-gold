package com.mersad.gold.prices

/**
 * E1 — عمر السعر المحفوظ.
 *
 * المشكلة اللي بيحلها: المحفظة والحاسبة والزكاة كانوا بيقروا آخر لقطة محفوظة مهما كان عمرها
 * ويقولوا «سعر اللحظة». سعر عمره يوم بيتعرض كأنه سعر دلوقتي = رقم غلط بثقة.
 *
 * القاعدة: أي شاشة بتستخدم سعر محفوظ بتقول عمره، ولو عدّى [MAX_AGE_HOURS] بتوسمه قديم صريح.
 */
object PriceFreshness {

    /** نفس حد «المصدر واقف» في شاشة الأسعار: ١٢ ساعة. */
    const val MAX_AGE_HOURS: Long = STALE_AFTER_HOURS

    enum class State { FRESH, STALE, MISSING }

    data class Info(
        val state: State,
        val ageMinutes: Long?,
        val headline: String,
        val detail: String
    ) {
        val isStale: Boolean get() = state == State.STALE
        val usable: Boolean get() = state != State.MISSING
    }

    fun of(fetchedAt: Long?, now: Long = System.currentTimeMillis()): Info {
        if (fetchedAt == null || fetchedAt <= 0L) {
            return Info(
                State.MISSING, null,
                "مفيش سعر محفوظ على الجهاز",
                "افتح شاشة الذهب وحمّل الأسعار الأول."
            )
        }
        val ageMinutes = ((now - fetchedAt) / 60000L).coerceAtLeast(0L)
        return if (ageMinutes > MAX_AGE_HOURS * 60L) {
            Info(
                State.STALE, ageMinutes,
                "الأسعار قديمة — آخر تحديث " + label(ageMinutes),
                "القيم تحت محسوبة بآخر سعر محفوظ، مش سعر اللحظة. حدّث الأسعار قبل ما تعتمد عليها."
            )
        } else {
            Info(
                State.FRESH, ageMinutes,
                "الأسعار محدثة — آخر تحديث " + label(ageMinutes),
                "القيم تحت محسوبة بآخر سعر من المصدر."
            )
        }
    }

    /** «دلوقتي» · «قبل دقيقة» · «قبل ٣ ساعات» · «قبل يوم و٤ ساعات». */
    fun label(ageMinutes: Long): String {
        val m = ageMinutes.coerceAtLeast(0L)
        return when {
            m < 1L -> "دلوقتي"
            m < 60L -> "قبل " + minutes(m)
            m < 60L * 24L -> "قبل " + hours(m / 60L)
            else -> {
                val d = m / (60L * 24L)
                val h = (m % (60L * 24L)) / 60L
                "قبل " + days(d) + if (h >= 1L) " و" + hours(h) else ""
            }
        }
    }

    private fun minutes(n: Long): String = when {
        n == 1L -> "دقيقة"
        n == 2L -> "دقيقتين"
        n in 3L..10L -> "$n دقايق"
        else -> "$n دقيقة"
    }

    private fun hours(n: Long): String = when {
        n == 1L -> "ساعة"
        n == 2L -> "ساعتين"
        n in 3L..10L -> "$n ساعات"
        else -> "$n ساعة"
    }

    private fun days(n: Long): String = when {
        n == 1L -> "يوم"
        n == 2L -> "يومين"
        n in 3L..10L -> "$n أيام"
        else -> "$n يوم"
    }
}
