package com.mersad.gold.ocr

import java.math.BigDecimal

/**
 * تفسير الأرقام في الفواتير المصرية: أرقام عربية/هندية، وفاصلة آلاف، وفاصلة عشرية.
 *
 * المشكلة اللي بيحلها: `١٬٢٥٠` كانت بتتحول لـ`1.250` (بدل ١٢٥٠)، و`1,5` كانت بتتحول لـ`15`.
 * القاعدة هنا:
 * - `٬` (فاصلة عربية) = فاصل آلاف → بيتشال.
 * - `٫` (علامة عشرية عربية) = نقطة عشرية.
 * - لو فيه `,` و`.` مع بعض: الأخير في النص هو العشري، والتاني آلاف.
 * - لو فيه `,` بس: خانات ٣-٣ يبقى آلاف، غير كده عشري.
 * - لو فيه `.` بس وخانته ٣ أرقام ورقم صغير قبله: نفترض آلاف **ونعلّم إنه ملتبس**
 *   عشان المستخدم يراجعه (مفيش تخمين صامت).
 */
object ArabicNumbers {

    data class Parsed(
        val value: BigDecimal?,
        /** true لما الرقم ممكن يتقرا بأكتر من طريقة — لازم يتراجع يدويًا. */
        val ambiguous: Boolean = false,
        val raw: String = ""
    )

    private const val ARABIC_INDIC = "٠١٢٣٤٥٦٧٨٩"
    private const val EXTENDED_INDIC = "۰۱۲۳۴۵۶۷۸۹"

    /** تطبيع الحروف والأرقام: أرقام لاتينية، وعشري بنقطة، وفواصل آلاف متشالة. */
    fun normalizeText(raw: String): String {
        val sb = StringBuilder(raw.length)
        raw.forEach { c ->
            val ai = ARABIC_INDIC.indexOf(c)
            val ei = EXTENDED_INDIC.indexOf(c)
            when {
                ai >= 0 -> sb.append(('0' + ai))
                ei >= 0 -> sb.append(('0' + ei))
                c == '\u066C' -> {}                       // فاصلة آلاف عربية: بتتشال
                c == '\u066B' -> sb.append('.')            // علامة عشرية عربية: نقطة
                c == '\u0640' -> {}
                c == '\u200f' || c == '\u200e' || c == '\u061c' -> {}
                else -> sb.append(c)
            }
        }
        return sb.toString()
    }

    /** بيقرا مبلغ/وزن من نص، وبيرجّع القيمة + هل الرقم ملتبس. */
    fun parse(raw: String?): Parsed {
        val original = raw ?: return Parsed(null, false, "")
        var s = normalizeText(original).trim()
        if (s.isEmpty()) return Parsed(null, false, original)

        // نشيل أي حاجة مش رقم أو فاصل
        s = s.replace(Regex("[^0-9.,\\u066B\\u066C-]"), "")
        if (s.isEmpty() || s == "-" || s == "." || s == ",") return Parsed(null, false, original)

        // الفاصلة العربية للآلاف بتتشال، والعلامة العشرية العربية بتبقى نقطة
        s = s.replace("\u066C", "").replace("\u066B", ".")
        val negative = s.startsWith("-")
        if (negative) s = s.substring(1)

        // العلامة العشرية العربية (٫) عشرية صريحة — مش فاصل آلاف.
        // قبل كده كانت بتتحول لنقطة، وبعدين فرع «٣ خانات = آلاف» كان بيقرا ١٫٢٥٠ كـ١٢٥٠ (×١٠٠٠).
        val arabicDecimal = original.contains('\u066B')

        val hasComma = s.contains(',')
        val hasDot = s.contains('.')

        var ambiguous = false
        val normalized: String = when {
            hasComma && hasDot -> {
                val lastComma = s.lastIndexOf(',')
                val lastDot = s.lastIndexOf('.')
                if (lastComma > lastDot) {
                    // الفاصلة هي العشرية
                    s.replace(".", "").replace(',', '.')
                } else {
                    // النقطة عشرية، والفواصل آلاف
                    s.replace(",", "")
                }
            }
            hasComma -> {
                val parts = s.split(',')
                val groupsOfThree = parts.size > 1 && parts.drop(1).all { it.length == 3 }
                if (groupsOfThree && parts.first().isNotEmpty()) s.replace(",", "")
                else {
                    if (parts.size > 2) s.replace(",", "")
                    else s.replace(',', '.')
                }
            }
            hasDot -> {
                val parts = s.split('.')
                when {
                    arabicDecimal -> s
                    // `0.125` مش آلاف (مفيش خانة آلاف بتبدأ بصفر)، و`12.345` مش آلاف
                    parts.size == 2 && parts[1].length == 3 && parts[0].length in 1..3 &&
                        parts[0] != "0" && !parts[0].startsWith("0") -> {
                        // ممكن 1.250 = ١٢٥٠ أو ١.٢٥٠ — نفترض آلاف ونعلّم الالتباس
                        ambiguous = true
                        parts[0] + parts[1]
                    }
                    parts.size > 2 -> s.replace(".", "")
                    else -> s
                }
            }
            else -> s
        }

        val cleaned = normalized.trimEnd('.', ',')
        val value = cleaned.toBigDecimalOrNull()?.let { if (negative) it.negate() else it }
        return Parsed(value, ambiguous, original)
    }

    /** للاستخدام المباشر لما نكون عايزين رقم بس. */
    fun value(raw: String?): BigDecimal? = parse(raw).value
}
