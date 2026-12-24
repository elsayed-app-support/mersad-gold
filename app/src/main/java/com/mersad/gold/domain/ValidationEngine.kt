package com.mersad.gold.domain

import java.math.BigDecimal

/** فحص معقولية الأرقام قبل أي حساب. لا يعتمد على ثقة الـOCR. */
object ValidationEngine {

    val MIN_PLAUSIBLE_GRAM_PRICE: BigDecimal = BigDecimal("100")
    val MAX_PLAUSIBLE_GRAM_PRICE: BigDecimal = BigDecimal("100000")
    val MAX_PLAUSIBLE_PIECE_WEIGHT: BigDecimal = BigDecimal("500")

    fun validateDraft(draft: InvoiceDraft): List<Issue> {
        val issues = mutableListOf<Issue>()

        draft.items.forEachIndexed { i, item ->
            val n = i + 1
            val w = item.grossWeight ?: item.netGoldWeight
            if (w != null && w > MAX_PLAUSIBLE_PIECE_WEIGHT) {
                issues += Issue(
                    IssueCode.WEIGHT_IMPLAUSIBLE,
                    "القطعة " + n + ": الوزن " + w + " جم يبدو غير معقول لقطعة واحدة. راجع الرقم قبل الحساب.",
                    "items[" + i + "].weight"
                )
            }
            if (w != null && w.compareTo(M.ZERO) <= 0) {
                issues += Issue(IssueCode.WEIGHT_IMPLAUSIBLE, "القطعة " + n + ": الوزن غير صالح.", "items[" + i + "].weight")
            }
            val k = item.karat
            if (k != null && (k < 18 || k > 24)) {
                issues += Issue(IssueCode.KARAT_MISSING, "القطعة " + n + ": العيار " + k + " خارج الأعيرة المعروفة (18-24).", "items[" + i + "].karat")
            }
            if (item.netGoldWeight == null && item.grossWeight == null) {
                issues += Issue(IssueCode.NET_WEIGHT_UNKNOWN, "القطعة " + n + ": الوزن الصافي غير محدد.", "items[" + i + "].net")
            }
        }

        draft.reference?.let { ref ->
            if (ref.pricePerGram < MIN_PLAUSIBLE_GRAM_PRICE || ref.pricePerGram > MAX_PLAUSIBLE_GRAM_PRICE) {
                issues += Issue(
                    IssueCode.PRICE_IMPLAUSIBLE,
                    "سعر الجرام المرجعي " + ref.pricePerGram + " يبدو غير معقول. راجع اللقطة قبل الحساب.",
                    "reference.pricePerGram"
                )
            }
        }

        draft.declaredWorkmanshipTotal?.let { declared ->
            val perGram = draft.declaredWorkmanshipPerGram
            val net = draft.items.mapNotNull { it.resolvedNetWeight() }.fold(M.ZERO) { a, b -> a + b }
            if (perGram != null && net > M.ZERO) {
                val expected = (perGram * net).money()
                if ((expected - declared).abs() > BigDecimal("1.00")) {
                    issues += Issue(
                        IssueCode.DECLARED_VS_PER_GRAM_MISMATCH,
                        "المصنعية المعلنة إجمالًا (" + declared + ") لا تساوي المصنعية لكل جرام (" + perGram + " × " + net + " = " + expected + ").",
                        "declaredWorkmanship"
                    )
                }
            }
        }

        return issues
    }

    fun lowConfidenceFields(fields: List<ExtractedField>, threshold: Double = 0.6): List<Issue> =
        fields.filter { it.confidence < threshold }.map {
            Issue(
                IssueCode.OCR_LOW_CONFIDENCE,
                "الحقل «" + it.label + "» استُخرج بثقة منخفضة (" + (it.confidence * 100).toInt() + "%). راجعه يدويًا.",
                it.key
            )
        }
}
