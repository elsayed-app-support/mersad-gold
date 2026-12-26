package com.mersad.gold.ocr

import com.mersad.gold.analyzer.InvoiceAnalyzer
import java.math.BigDecimal

/**
 * تحويل نص الفاتورة (OCR) لسطور أصناف — **مسودة للمراجعة**، مش حكم.
 *
 * قواعد:
 * - الأرقام العربية والهندية بتتحول، والفاصلة العشرية بتتوحد.
 * - كل سطر فيه وزن أو سعر بيتحول لصنف مرشح؛ اللي مش مفهوم بيتساب للتصحيح اليدوي.
 * - مفيش رقم بيتخترع: أي حقل مش موجود في النص بيفضل null، والواجهة بتطلب من المستخدم يدخله.
 * - النتيجة لازم تتراجع وتتعدل قبل أي تحليل — ده شرط في البريف.
 */
object InvoiceLineParser {

    /** تطبيع موحّد مع [ArabicNumbers]: أرقام لاتينية، والفاصلة العربية آلاف مش عشرية. */
    fun normalize(raw: String): String = ArabicNumbers.normalizeText(raw)

    data class DraftItem(
        val name: String = "",
        val kind: InvoiceAnalyzer.Kind = InvoiceAnalyzer.Kind.WORKED,
        /** 0 = العيار مش مقروء من السطر — بيتوقف لحد ما المستخدم يختاره. مفيش ٢١ افتراضي. */
        val karat: Int = 0,
        val grossGrams: BigDecimal? = null,
        val stonesGrams: BigDecimal? = null,
        val gramPrice: BigDecimal? = null,
        val workmanshipTotal: BigDecimal? = null,
        /** السطر الأصلي اللي اتقرا — بيتعرض للمستخدم يراجعه. */
        val sourceLine: String = "",
        /** حقول ناقصة محتاجة تأكيد من المستخدم. */
        val missing: List<String> = emptyList(),
        /** تحذيرات على السطر نفسه: رقم ملتبس، عيار غير مدعوم. */
        val warnings: List<String> = emptyList()
    )

    private val weightRe = Regex("([0-9]+(?:[.,][0-9]+)*)\\s*(?:جم|جرام|جرامات|g|gr|gram)", RegexOption.IGNORE_CASE)
    /** العيارات المدعومة بس — 24 · 21 · 18 (قاعدة المالك: 22 مرفوض). */
    private val supportedKarats = listOf(24, 21, 18)
    private val karatRe = Regex("(?:عيار|قيراط|k|K)\\s*[:\\-]?\\s*(24|21|18)|\\b(24|21|18)\\s*(?:عيار|قيراط)")
    private val anyKaratRe = Regex("(?:عيار|قيراط)\\s*[:\\-]?\\s*([0-9]{1,2})|\\b([0-9]{1,2})\\s*(?:عيار|قيراط)")
    private val numberTokenRe = Regex("[0-9][0-9.,]*[0-9]|[0-9]")
    private val stonesRe = Regex("(?:فصوص|الفصوص|أحجار|احجار|الأحجار)\\s*[:\\-]?\\s*([0-9]+(?:[.,][0-9]+)*)")
    private val priceRe = Regex("([0-9][0-9.,]*)")
    private val workmanshipRe = Regex("(?:مصنعية|المصنعية|مصنعيه)\\s*[:\\-]?\\s*([0-9][0-9.,]*)")
    private val gramPriceRe = Regex("(?:سعر\\s*الجرام|سعر\\s*جرام|الجرام)\\s*[:\\-]?\\s*([0-9][0-9.,]*)")

    private val kindHints = listOf(
        "سبيكة" to InvoiceAnalyzer.Kind.BAR,
        "سبيكه" to InvoiceAnalyzer.Kind.BAR,
        "جنيه" to InvoiceAnalyzer.Kind.COIN,
        "فضة" to InvoiceAnalyzer.Kind.SILVER,
        "فضه" to InvoiceAnalyzer.Kind.SILVER
    )

    private fun bd(s: String?): BigDecimal? = ArabicNumbers.value(s)

    /** الأرقام اللي ممكن تتقرا بأكتر من طريقة في السطر — بتتعرض كتحذير، مش بتتخمّن بصمت. */
    private fun ambiguousNumbers(line: String): List<String> =
        numberTokenRe.findAll(line).map { it.value }.filter { ArabicNumbers.parse(it).ambiguous }
            .map { it }.distinct().toList()

    /** كل سطر فيه رقم وزن أو سعر بيتحول لصنف مرشح. */
    fun parseLines(rawText: String): List<DraftItem> {
        val text = normalize(rawText)
        val out = ArrayList<DraftItem>()
        text.lines().map { it.trim() }.filter { it.isNotEmpty() }.forEach { line ->
            val weight = weightRe.find(line)?.groupValues?.get(1)
            val hasKarat = karatRe.containsMatchIn(line)
            val hasPrice = line.any { it.isDigit() }
            // بناخد السطر لو فيه وزن أو عيار أو كلمة نوع
            val looksLikeItem = weight != null || hasKarat ||
                kindHints.any { line.contains(it.first) } ||
                listOf("خاتم", "اسورة", "أسورة", "سلسلة", "سلسله", "تعليقة", "دبلة", "عقد", "حلق").any { line.contains(it) }
            if (!looksLikeItem || !hasPrice) return@forEach

            val karatMatch = karatRe.find(line)
            val karat = (karatMatch?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
                ?: karatMatch?.groupValues?.getOrNull(2))?.toIntOrNull() ?: 0
            val lineWarnings = ArrayList<String>()
            var unsupportedKarat: Int? = null
            if (karatMatch == null) {
                val other = anyKaratRe.find(line)
                val otherKarat = (other?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
                    ?: other?.groupValues?.getOrNull(2))?.toIntOrNull()
                if (otherKarat != null && otherKarat !in supportedKarats) {
                    unsupportedKarat = otherKarat
                    lineWarnings.add("السطر مكتوب فيه عيار " + otherKarat +
                        " — العيارات المدعومة 24 · 21 · 18 بس. راجع العيار بنفسك.")
                }
            }
            ambiguousNumbers(line).forEach {
                lineWarnings.add("الرقم «" + it + "» ممكن يتقرا أكتر من قراءة (فاصلة آلاف/عشرية). راجعه.")
            }
            val kind = kindHints.firstOrNull { line.contains(it.first) }?.second ?: InvoiceAnalyzer.Kind.WORKED

            val workmanship = workmanshipRe.find(line)?.groupValues?.get(1)
            val gramPrice = gramPriceRe.find(line)?.groupValues?.get(1)
            val stones = stonesRe.find(line)?.groupValues?.get(1)

            // السعر: لو فيه «سعر الجرام» بناخده، وإلا أكبر رقم في السطر (مع استثناء الوزن)
            val price = if (gramPrice != null) bd(gramPrice) else {
                priceRe.findAll(line).mapNotNull { bd(it.groupValues[1]) }
                    .filter { weight == null || it.toPlainString() != bd(weight)?.toPlainString() }
                    .maxOrNull()
            }

            val name = line.replace(Regex("[0-9]"), "").trim().take(40)

            val missing = ArrayList<String>()
            unsupportedKarat?.let { missing.add("العيار (مكتوب " + it + " — مش مدعوم)") }
            if (karat == 0 && kind != InvoiceAnalyzer.Kind.SILVER) missing.add("العيار")
            if (weight == null) missing.add("الوزن")
            if (price == null) missing.add("سعر الجرام")
            if (workmanship == null) missing.add("المصنعية")

            out.add(
                DraftItem(
                    name = name,
                    kind = kind,
                    karat = if (kind == InvoiceAnalyzer.Kind.SILVER) 0 else karat,
                    grossGrams = bd(weight),
                    stonesGrams = bd(stones),
                    gramPrice = price,
                    workmanshipTotal = bd(workmanship),
                    sourceLine = line,
                    missing = missing,
                    warnings = lineWarnings
                )
            )
        }
        return out
    }

    /** تحويل المسودة لمدخلات المحلل — الحقول الناقصة تفضل ناقصة، مش بصفر. */
    fun toInputs(drafts: List<DraftItem>): List<InvoiceAnalyzer.ItemInput> = drafts.map { d ->
        InvoiceAnalyzer.ItemInput(
            name = d.name,
            kind = d.kind,
            karat = d.karat,
            grossGrams = d.grossGrams,
            stonesKnown = d.stonesGrams != null,
            stonesGrams = d.stonesGrams,
            gramPrice = d.gramPrice,
            workmanshipTotal = d.workmanshipTotal
        )
    }
}
