package com.mersad.gold.ocr

import com.mersad.gold.domain.ExtractedField
import com.mersad.gold.domain.ParseResult

/**
 * محلل نص الفاتورة. لا يعتمد على أي خدمة خارجية: يستقبل نص الـOCR ويستخرج مرشحات فقط.
 * كل حقل يخرج بدرجة ثقة ويُعرض للمستخدم للمراجعة قبل أي حساب.
 */
object InvoiceTextParser {

    /** تطبيع موحّد مع [ArabicNumbers] — `٬` فاصل آلاف مش علامة عشرية. */
    fun normalize(raw: String): String = ArabicNumbers.normalizeText(raw)

    private const val NUM = "([0-9]+(?:[.,][0-9]+)*)"

    /** العيارات المدعومة (قاعدة المالك): 24 · 21 · 18. */
    private val supportedKarats = listOf(24, 21, 18)

    /** بيرجّع الرقم كنص قانوني (بدون فواصل آلاف)، أو null لو مفيش رقم مفهوم. */
    private fun num(s: String?): String? {
        val parsed = ArabicNumbers.parse(s)
        return parsed.value?.stripTrailingZeros()?.toPlainString()
    }

    private class Rule(
        val key: String,
        val label: String,
        val regex: Regex,
        val confidence: Double,
        val perGram: Boolean = false
    )

    private val rules: List<Rule> = listOf(
        Rule("netWeight", "الوزن الصافي للذهب", Regex("(?:الوزن\\s*الصافي|صافي\\s*الوزن|وزن\\s*الذهب|صافي)\\s*[:\\-]?\\s*" + NUM), 0.9),
        Rule("stoneWeight", "وزن الأحجار/الفصوص", Regex("(?:وزن\\s*الأحجار|وزن\\s*الاحجار|الأحجار|الاحجار|الفصوص|فصوص|الحجر)\\s*[:\\-]?\\s*" + NUM), 0.8),
        Rule("grossWeight", "الوزن الإجمالي", Regex("(?:الوزن\\s*الإجمالي|الوزن\\s*الاجمالي|إجمالي\\s*الوزن|اجمالي\\s*الوزن|الوزن\\s*الكلي|الوزن)\\s*[:\\-]?\\s*" + NUM), 0.85),
        Rule("karat", "العيار", Regex("(?:عيار|العيار)\\s*[:\\-]?\\s*(24|21|18)(?![0-9])"), 0.9),
        Rule("karat", "العيار", Regex("(?:^|[^0-9])(24|21|18)\\s*(?:عيار|قيراط|K|k)"), 0.8),
        Rule("gramPrice", "سعر جرام الذهب في الفاتورة", Regex("(?:سعر\\s*الجرام|سعر\\s*جرام|الجرام)\\s*[:\\-]?\\s*" + NUM), 0.85),
        Rule("goldValue", "قيمة الذهب", Regex("(?:قيمة\\s*الذهب|إجمالي\\s*قيمة\\s*الذهب|اجمالي\\s*قيمة\\s*الذهب)\\s*[:\\-]?\\s*" + NUM), 0.85),
        Rule("workmanshipPerGram", "المصنعية لكل جرام", Regex("(?:مصنعية|المصنعية)\\s*[:\\-]?\\s*" + NUM + "\\s*(?:/\\s*جم|للجرام|لجم|لكل\\s*جرام)"), 0.9, perGram = true),
        Rule("workmanshipTotal", "المصنعية الإجمالية", Regex("(?:مصنعية|المصنعية)\\s*[:\\-]?\\s*" + NUM), 0.85),
        Rule("stamp", "الدمغة", Regex("(?:الدمغة|دمغة)\\s*[:\\-]?\\s*" + NUM), 0.85),
        Rule("tax", "الضرائب", Regex("(?:الضرائب|ضريبة|ضريبه|ض\\.?ق\\.?م|VAT)\\s*[:\\-]?\\s*" + NUM), 0.85),
        Rule("fees", "رسوم إضافية", Regex("(?:رسوم|مصاريف|خدمة|خدمات)\\s*[:\\-]?\\s*" + NUM), 0.8),
        Rule("discount", "الخصم", Regex("(?:خصم|الخصم)\\s*[:\\-]?\\s*" + NUM), 0.85),
        Rule("totalBeforeDiscount", "الإجمالي قبل الخصم", Regex("(?:الإجمالي\\s*قبل|الاجمالي\\s*قبل|قبل\\s*الخصم|المجموع\\s*قبل)\\s*[:\\-]?\\s*" + NUM), 0.85),
        Rule("totalDue", "إجمالي المبلغ المستحق", Regex("(?:الإجمالي\\s*المستحق|الاجمالي\\s*المستحق|إجمالي\\s*المبلغ|اجمالي\\s*المبلغ|المطلوب|الإجمالي|الاجمالي|إجمالي|اجمالي|المجموع)\\s*[:\\-]?\\s*" + NUM), 0.8),
        Rule("invoiceNumber", "رقم الفاتورة", Regex("(?:رقم\\s*الفاتورة|فاتورة\\s*رقم|رقم|No\\.?|#)\\s*[:\\-]?\\s*([A-Za-z0-9\\-/]{2,})"), 0.7)
    )

    private val dateRegex = Regex("([0-9]{1,4}[/\\-.][0-9]{1,2}[/\\-.][0-9]{1,4})")
    private val workTypes = listOf("خاتم", "سلسلة", "سلسله", "غويشة", "حلق", "عقد", "أسورة", "اسوره", "دبلة", "دبله", "طقم", "تعليقة")
    private val merchantHints = listOf("ذهب", "مجوهرات", "جواهر", "جولد", "gold", "الزين", "الالماس", "الألماس")

    fun parse(rawText: String): ParseResult {
        val text = normalize(rawText)
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val found = LinkedHashMap<String, ExtractedField>()
        val warnings = mutableListOf<String>()
        val ambiguousNumbers = LinkedHashSet<String>()

        // كل التطابقات من السطر بتتقرا (مش أول تطابق بس)، ومن غير ما حقل ياخد نص حقل تاني.
        for (line in lines) {
            val consumed = ArrayList<IntRange>()
            for (rule in rules) {
                val m = rule.regex.find(line) ?: continue
                val span = m.range
                if (consumed.any { it.first <= span.last && span.first <= it.last }) continue
                val rawValue = m.groupValues[1].trim()
                val value = if (rule.key == "invoiceNumber") {
                    if (rawValue.length < 2) continue else rawValue
                } else {
                    val parsed = ArabicNumbers.parse(rawValue)
                    if (parsed.ambiguous) ambiguousNumbers.add(rawValue)
                    num(rawValue) ?: continue
                }
                consumed.add(span)
                val existing = found[rule.key]
                val field = ExtractedField(
                    key = rule.key,
                    label = rule.label,
                    value = value,
                    rawLine = line,
                    confidence = if (existing == null) rule.confidence else maxOf(existing.confidence, rule.confidence),
                    needsReview = true
                )
                if (existing == null || field.confidence > existing.confidence) found[rule.key] = field
            }
        }

        // عيار مكتوب في الفاتورة ومش من العيارات المدعومة: تحذير صريح، ومفيش عيار مخترع.
        lines.forEach { line ->
            Regex("(?:عيار|قيراط)\\s*[:\\-]?\\s*([0-9]{1,2})(?![0-9])").findAll(line).forEach { m ->
                val k = m.groupValues[1].toIntOrNull()
                if (k != null && k !in supportedKarats) {
                    val msg = "الفاتورة مكتوب فيها عيار " + k +
                        " — العيارات المدعومة 24 · 21 · 18 بس، فمش بنحوّله لعيار تاني."
                    if (warnings.none { it == msg }) warnings.add(msg)
                    found.remove("karat")
                }
            }
        }
        if (ambiguousNumbers.isNotEmpty()) {
            warnings.add("أرقام ممكن تتقرا بأكتر من طريقة (" + ambiguousNumbers.joinToString(" · ") +
                "): فاصلة آلاف ولا عشرية؟ راجعها قبل الحساب.")
        }

        // التاريخ
        lines.forEach { line ->
            val m = dateRegex.find(line)
            if (m != null && !found.containsKey("issuedAt")) {
                found["issuedAt"] = ExtractedField(
                    "issuedAt", "تاريخ الفاتورة", m.groupValues[1], line, 0.8
                )
            }
        }

        // اسم المحل: أول سطر يحمل دلالة اسم متجر
        if (!found.containsKey("merchant")) {
            val candidate = lines.take(6).firstOrNull { l ->
                merchantHints.any { l.contains(it, ignoreCase = true) } && l.any { it.isLetter() }
            }
            if (candidate != null) {
                found["merchant"] = ExtractedField(
                    "merchant", "اسم المحل/التاجر", candidate, candidate, 0.5
                )
            }
        }

        // نوع المشغول
        lines.forEach { line ->
            if (!found.containsKey("workType")) {
                val wt = workTypes.firstOrNull { line.contains(it) }
                if (wt != null) found["workType"] = ExtractedField("workType", "نوع المشغولات", wt, line, 0.6)
            }
        }

        // إجمالي احتياطي: أكبر مبلغ في المستند إذا لم يوجد إجمالي صريح
        if (!found.containsKey("totalDue")) {
            val biggest = lines.mapNotNull { l -> Regex(NUM).find(l)?.groupValues?.get(1)?.let { num(it) } }
                .mapNotNull { it.toDoubleOrNull() }.maxOrNull()
            if (biggest != null) {
                found["totalDue"] = ExtractedField(
                    "totalDue", "إجمالي المبلغ المستحق (مرشح آلي، غير مؤكد)",
                    biggest.toBigDecimal().stripTrailingZeros().toPlainString(), "", 0.35
                )
                warnings += "الإجمالي لم يُذكر صراحة، فاختير أكبر رقم في الصورة كمرشح. راجعه قبل الاعتماد."
            }
        }

        if (found.isEmpty()) warnings += "لم يُستخرج أي حقل من الصورة. أدخل البيانات يدويًا."
        if (found.values.any { it.confidence < 0.6 }) {
            warnings += "بعض الحقول استُخرجت بثقة منخفضة ويلزم مراجعتها قبل الحساب."
        }

        return ParseResult(found.values.toList(), rawText, warnings)
    }
}
