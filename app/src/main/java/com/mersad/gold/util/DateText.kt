package com.mersad.gold.util

import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter

/**
 * عرض التاريخ والوقت ورقم الإصدار في واجهة عربية.
 *
 * المشكلة: نص زي `2026-12-24 18:59` بيتقلب في السياق العربي فيطلع «18:59 24-12-2026»،
 * ورقم إصدار زي `3.0.0 (11)` يطلع «(11) 3.0.0». الحل: عزل اتجاهي للقيمة لوحدها
 * (LRI…PDI) من غير عزل السطر كله، لأن جنبها نص عربي.
 *
 * كل شاشة بتعرض تاريخ/وقت/إصدار لازم تمر من هنا — مفيش تنسيق محلي في الشاشات.
 */
object DateText {

    private const val LRI = "\u2066" // LEFT-TO-RIGHT ISOLATE
    private const val PDI = "\u2069" // POP DIRECTIONAL ISOLATE

    private val display: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

    /** بيلف أي قيمة بتبدأ برقم وتبان تاريخ/وقت/إصدار بعزل اتجاهي. */
    fun ltr(value: String?): String {
        val v = value?.trim().orEmpty()
        if (v.isEmpty()) return ""
        if (!v.first().isDigit()) return v
        val numeric = v.contains('/') || v.contains(':') ||
            Regex("^[0-9]+(\\.[0-9]+)+").containsMatchIn(v)
        return if (numeric) LRI + v + PDI else v
    }

    /** ISO من المصدر (2026-12-24T18:59:48+02:00) → «2026-12-24 18:59» معزول. */
    fun iso(raw: String?): String {
        val v = raw?.trim().orEmpty()
        if (v.isEmpty()) return ""
        val parsed = runCatching { OffsetDateTime.parse(v) }.getOrNull()
        return ltr(parsed?.format(display) ?: v)
    }

    /** الساعة بس من قيمة ISO: «18:59» معزولة — للهيدر وتشيبس التحديث. */
    fun time(raw: String?): String {
        val clean = iso(raw).replace(LRI, "").replace(PDI, "").trim()
        if (clean.isEmpty()) return ""
        val t = clean.substringAfterLast(' ').ifEmpty { clean }
        return ltr(t)
    }

    /** نص جاهز للعرض: ISO لو ممكن، وإلا القيمة زي ما هي معزولة. */
    fun any(raw: String?): String {
        val v = raw?.trim().orEmpty()
        if (v.isEmpty()) return ""
        return if (v.contains('T') && v.length >= 16) iso(v) else ltr(v)
    }
}
