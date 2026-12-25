package com.mersad.gold.domain

import com.mersad.gold.ocr.InvoiceLineParser

/**
 * حقول شاشة المراجعة: قايمة ثابتة بكل حقل ممكن يطلع من فاتورة.
 *
 * القاعدة اللي الشاشة بتمشي عليها: اللي الصورة مقراتهوش بيتعرض «—»،
 * ومفيش رقم بيتحسب أو بيتخمّن بدال اللي مش مقروء.
 */
object ReviewFields {

    enum class Kind { TEXT, NUMBER }

    data class Spec(val key: String, val label: String, val kind: Kind)

    /** اللي الصورة مقراتهوش. نفس العلامة اللي BaseActivity.show() بتستخدمها. */
    const val MISSING = "—"

    val SPECS: List<Spec> = listOf(
        Spec("merchant", "اسم المحل/التاجر", Kind.TEXT),
        Spec("invoiceNumber", "رقم الفاتورة", Kind.TEXT),
        Spec("issuedAt", "تاريخ الفاتورة", Kind.TEXT),
        Spec("workType", "نوع المشغولات", Kind.TEXT),
        Spec("karat", "العيار", Kind.NUMBER),
        Spec("grossWeight", "الوزن الإجمالي (جم)", Kind.NUMBER),
        Spec("stoneWeight", "وزن الأحجار (جم)", Kind.NUMBER),
        Spec("netWeight", "الوزن الصافي (جم)", Kind.NUMBER),
        Spec("gramPrice", "سعر الجرام في الفاتورة", Kind.NUMBER),
        Spec("goldValue", "قيمة الذهب", Kind.NUMBER),
        Spec("workmanshipPerGram", "المصنعية لكل جرام", Kind.NUMBER),
        Spec("workmanshipTotal", "المصنعية الإجمالية", Kind.NUMBER),
        Spec("stamp", "الدمغة", Kind.NUMBER),
        Spec("tax", "الضرائب", Kind.NUMBER),
        Spec("fees", "رسوم إضافية", Kind.NUMBER),
        Spec("discount", "الخصم", Kind.NUMBER),
        Spec("totalBeforeDiscount", "الإجمالي قبل الخصم", Kind.NUMBER),
        Spec("totalDue", "إجمالي المبلغ المستحق", Kind.NUMBER)
    )

    /** حالة حقل واحد على الشاشة: القيمة، وثقتها، والسطر اللي اتقرا منه. */
    data class FieldState(
        val spec: Spec,
        val value: String? = null,
        val confidence: Double = 0.0,
        val rawLine: String = ""
    ) {
        val isMissing: Boolean get() = value.isNullOrBlank()

        /** اللي بيتعرض: القيمة، أو «—» لو مش مقروء. */
        val display: String get() = value?.takeIf { it.isNotBlank() } ?: MISSING

        /** مقروء بس بثقة أقل من 0.6 — بيتلوّن تحذيري. */
        val needsReview: Boolean get() = !isMissing && confidence in 0.0..0.599
    }

    fun specs(): List<Spec> = SPECS

    fun spec(key: String): Spec? = SPECS.firstOrNull { it.key == key }

    /** دمج نتيجة القراءة مع القايمة الثابتة: أي حقل مش موجود بيطلع «—». */
    fun merge(parsed: ParseResult?): List<FieldState> = SPECS.map { spec ->
        val f = parsed?.field(spec.key)
        FieldState(spec, f?.value, f?.confidence ?: 0.0, f?.rawLine.orEmpty())
    }

    fun missingCount(states: List<FieldState>): Int = states.count { it.isMissing }

    fun valueOf(states: List<FieldState>, key: String): String? =
        states.firstOrNull { it.spec.key == key }?.value?.takeIf { it.isNotBlank() }

    /**
     * مسودة بصيغة «محلل الفواتير» نفسه (`invoice_draft` في PriceStore)،
     * عشان شاشة المراجعة تسلّم للمحلل من غير ما المحلل يتغيّر ولا سطر.
     */
    fun draftJson(
        states: List<FieldState>,
        items: List<InvoiceLineParser.DraftItem> = emptyList(),
        mode: String = "BUY"
    ): String {
        val rows = StringBuilder()
        fun addRow(
            name: String, karat: Int, grams: String, millis: String, price: String,
            work: String, discount: String, stonesGrams: String, stonesMillis: String
        ) {
            if (rows.isNotEmpty()) rows.append(',')
            rows.append('{')
            rows.append("\"name\":").append(q(name)).append(',')
            rows.append("\"karat\":").append(karat).append(',')
            rows.append("\"grams\":").append(q(grams)).append(',')
            rows.append("\"millis\":").append(q(millis)).append(',')
            rows.append("\"count\":\"\",")
            rows.append("\"price\":").append(q(price)).append(',')
            rows.append("\"work\":").append(q(work)).append(',')
            rows.append("\"discount\":").append(q(discount)).append(',')
            rows.append("\"stonesGrams\":").append(q(stonesGrams)).append(',')
            rows.append("\"stonesMillis\":").append(q(stonesMillis)).append(',')
            rows.append("\"stonesKnown\":").append(stonesGrams.isNotBlank()).append(',')
            rows.append("\"cashbackPackaging\":\"\"")
            rows.append('}')
        }

        if (items.isEmpty()) {
            val weight = wholeAndMillis(valueOf(states, "grossWeight"))
            val stones = wholeAndMillis(valueOf(states, "stoneWeight"))
            addRow(
                name = valueOf(states, "workType") ?: "",
                karat = valueOf(states, "karat")?.toIntOrNull() ?: 21,
                grams = weight.first,
                millis = weight.second,
                price = valueOf(states, "gramPrice") ?: "",
                work = valueOf(states, "workmanshipTotal") ?: "",
                discount = valueOf(states, "discount") ?: "",
                stonesGrams = stones.first,
                stonesMillis = stones.second
            )
        } else {
            items.forEach { d ->
                val w = d.grossGrams?.toPlainString()
                val stones = wholeAndMillis(d.stonesGrams?.toPlainString())
                addRow(
                    name = d.name,
                    karat = if (d.karat == 0) 21 else d.karat,
                    grams = wholeAndMillis(w).first,
                    millis = wholeAndMillis(w).second,
                    price = d.gramPrice?.toPlainString() ?: "",
                    work = d.workmanshipTotal?.toPlainString() ?: "",
                    discount = "",
                    stonesGrams = stones.first,
                    stonesMillis = stones.second
                )
            }
        }

        val out = StringBuilder()
        out.append('{')
        out.append("\"rows\":[").append(rows).append("],")
        out.append("\"stated\":").append(q(valueOf(states, "totalDue") ?: "")).append(',')
        out.append("\"mode\":").append(q(mode)).append(',')
        out.append("\"metaMerchant\":").append(q(valueOf(states, "merchant") ?: "")).append(',')
        out.append("\"metaInvoiceNo\":").append(q(valueOf(states, "invoiceNumber") ?: "")).append(',')
        out.append("\"metaInvoiceDate\":").append(q(valueOf(states, "issuedAt") ?: "")).append(',')
        out.append("\"metaNotes\":\"\"")
        out.append('}')
        return out.toString()
    }

    /** اقتباس نص جوه JSON — الحقول اللي بيكتبها المستخدم ممكن يكون فيها علامات. */
    private fun q(value: String): String {
        val escaped = value
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
            .replace("\r", "\\r")
            .replace("\t", "\\t")
        return "\"" + escaped + "\""
    }

    /** «12.345» → جرام «12» ومليجم «345» — نفس تقسيم المحلل. */
    fun wholeAndMillis(value: String?): Pair<String, String> {
        val v = value?.trim()?.takeIf { it.isNotEmpty() } ?: return "" to ""
        val parsed = com.mersad.gold.ocr.ArabicNumbers.value(v) ?: return "" to ""
        val whole = parsed.setScale(0, java.math.RoundingMode.DOWN)
        val frac = parsed.subtract(whole).multiply(java.math.BigDecimal(1000))
            .setScale(0, java.math.RoundingMode.HALF_UP)
        return whole.toPlainString() to if (frac.signum() > 0) frac.toPlainString() else ""
    }
}
