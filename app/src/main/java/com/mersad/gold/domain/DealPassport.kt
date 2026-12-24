package com.mersad.gold.domain

import com.mersad.gold.analyzer.InvoiceAnalyzer
import java.math.BigDecimal
import java.math.RoundingMode

/** تمييز بصري لسطر في الجواز: عادي · جيد · تحذير · خطأ. */
enum class Emphasis { NORMAL, GOOD, WARN, BAD }

data class PassportField(
    val label: String,
    val value: String,
    val emphasis: Emphasis = Emphasis.NORMAL,
    /** لو الحقل فرق بين مبلغين: المبلغ لوحده والاتجاه — الرندر هو اللي يلوّن، الـdomain مبيعرفش ألوان. */
    val diff: PassportDiff? = null
)

/** direction: +1 يعني المحسوب أعلى · −1 يعني المكتوب أعلى · 0 مطابق. */
data class PassportDiff(val amount: String, val direction: Int)

data class PassportSection(
    val title: String,
    val rows: List<PassportField> = emptyList(),
    val notes: List<String> = emptyList()
)

/** بيانات الفاتورة اللي بيكتبها المستخدم بنفسه — اختيارية، وبتظهر زي ما هي. */
data class PassportMeta(
    val merchantName: String = "",
    val invoiceNumber: String = "",
    val invoiceDate: String = "",
    val notes: String = "",
    val appVersion: String = ""
)

/**
 * جواز الصفقة: مستند ثابت بيلخّص تحليل فاتورة واحدة بكل مخرجاته.
 *
 * - **لقطة مش إعادة حساب**: القيم اللي فيه هي قيم وقت التحليل، ومابتتغيرش لما أسعار السوق تتحدث.
 * - **مفيش رقم مخترع**: أي حقل مش متاح بيتكتب «—»، ومفيش رقم محسوب بيتعرض كسعر عيار.
 * - بيتخزّن كنص بسطر لكل حقل (بدون أي مكتبة JSON) عشان يتقرا تاني بعد ما التطبيق يتقفل.
 */
data class DealPassport(
    val title: String,
    val createdAt: String,
    val mode: String,
    val statusLine: String,
    val conclusion: String,
    val meta: List<PassportField> = emptyList(),
    val sections: List<PassportSection> = emptyList(),
    val notes: List<String> = emptyList()
) {

    /** نص المشاركة: نفس محتوى الجواز بشكل مقروء في أي تطبيق. */
    fun shareText(): String {
        val sb = StringBuilder()
        sb.appendLine(title)
        sb.appendLine("وقت الإصدار: " + createdAt)
        sb.appendLine("الحالة: " + statusLine)
        if (meta.isNotEmpty()) {
            sb.appendLine()
            meta.forEach { sb.appendLine(it.label + ": " + it.value) }
        }
        sections.forEach { s ->
            sb.appendLine()
            sb.appendLine("— " + s.title)
            s.rows.forEach { sb.appendLine(it.label + ": " + it.value) }
            s.notes.forEach { sb.appendLine("• " + it) }
        }
        sb.appendLine()
        sb.appendLine(conclusion)
        notes.forEach { sb.appendLine("• " + it) }
        return sb.toString().trimEnd()
    }

    // ---------------- التخزين: سطر لكل عنصر ----------------

    fun serialize(): String {
        val sb = StringBuilder()
        fun esc(s: String): String = s
            .replace("\\", "\\\\")
            .replace("|", "\\P")
            .replace("\n", "\\N")
            .replace("\r", "")
        sb.appendLine("V|1")
        sb.appendLine(listOf("H", esc(title), esc(createdAt), esc(mode), esc(statusLine), esc(conclusion))
            .joinToString("|"))
        meta.forEach { sb.appendLine(listOf("M", esc(it.label), esc(it.value), it.emphasis.name).joinToString("|")) }
        sections.forEach { s ->
            sb.appendLine(listOf("S", esc(s.title)).joinToString("|"))
            s.rows.forEach {
                // الحقلين الأخيرين للفرق (المبلغ والاتجاه) — الجوازات القديمة مفيهاش، وبتتقرا عادي.
                sb.appendLine(
                    listOf(
                        "R", esc(it.label), esc(it.value), it.emphasis.name,
                        esc(it.diff?.amount ?: ""), it.diff?.direction?.toString() ?: ""
                    ).joinToString("|")
                )
            }
            s.notes.forEach { sb.appendLine(listOf("N", esc(it)).joinToString("|")) }
        }
        notes.forEach { sb.appendLine(listOf("E", esc(it)).joinToString("|")) }
        return sb.toString().trimEnd()
    }

    companion object {
        const val DASH = "—"

        private fun unesc(s: String): String = s
            .replace("\\P", "|")
            .replace("\\N", "\n")
            .replace("\\\\", "\\")

        private fun emphasis(name: String?): Emphasis =
            Emphasis.values().firstOrNull { it.name == name } ?: Emphasis.NORMAL

        fun deserialize(raw: String?): DealPassport? {
            if (raw.isNullOrBlank()) return null
            var title = ""
            var createdAt = ""
            var mode = ""
            var statusLine = ""
            var conclusion = ""
            val meta = mutableListOf<PassportField>()
            val sections = mutableListOf<PassportSection>()
            val notes = mutableListOf<String>()
            var currentTitle: String? = null
            var currentRows = mutableListOf<PassportField>()
            var currentNotes = mutableListOf<String>()

            fun closeSection() {
                val t = currentTitle ?: return
                sections.add(PassportSection(t, currentRows.toList(), currentNotes.toList()))
                currentRows = mutableListOf()
                currentNotes = mutableListOf()
                currentTitle = null
            }

            raw.lines().filter { it.isNotBlank() }.forEach { line ->
                val parts = line.split("|")
                when (parts[0]) {
                    "H" -> {
                        title = unesc(parts.getOrElse(1) { "" })
                        createdAt = unesc(parts.getOrElse(2) { "" })
                        mode = unesc(parts.getOrElse(3) { "" })
                        statusLine = unesc(parts.getOrElse(4) { "" })
                        conclusion = unesc(parts.getOrElse(5) { "" })
                    }
                    "M" -> meta.add(
                        PassportField(
                            unesc(parts.getOrElse(1) { "" }),
                            unesc(parts.getOrElse(2) { "" }),
                            emphasis(parts.getOrNull(3))
                        )
                    )
                    "S" -> {
                        closeSection()
                        currentTitle = unesc(parts.getOrElse(1) { "" })
                    }
                    "R" -> {
                        val diffAmount = unesc(parts.getOrElse(4) { "" })
                        val diffDirection = parts.getOrNull(5)?.toIntOrNull()
                        currentRows.add(
                            PassportField(
                                unesc(parts.getOrElse(1) { "" }),
                                unesc(parts.getOrElse(2) { "" }),
                                emphasis(parts.getOrNull(3)),
                                if (diffAmount.isNotBlank() && diffDirection != null)
                                    PassportDiff(diffAmount, diffDirection) else null
                            )
                        )
                    }
                    "N" -> currentNotes.add(unesc(parts.getOrElse(1) { "" }))
                    "E" -> notes.add(unesc(parts.getOrElse(1) { "" }))
                }
            }
            closeSection()
            if (title.isBlank()) return null
            return DealPassport(title, createdAt, mode, statusLine, conclusion, meta, sections, notes)
        }
    }
}

/**
 * بيبني الجواز من نتيجة التحليل. كل الحقول اللي بيدّيها المحلل بتتنقل، والناقص بيتكتب «—».
 * مفيش أي حكم على التاجر هنا: المقارنة استرشادية بس.
 */
object DealPassportBuilder {

    private const val DASH = DealPassport.DASH

    fun money(v: BigDecimal?): String =
        v?.setScale(2, RoundingMode.HALF_UP)?.toPlainString()?.plus(" ج.م") ?: DASH

    fun grams(v: BigDecimal?): String =
        v?.setScale(3, RoundingMode.HALF_UP)?.stripTrailingZeros()?.toPlainString()?.plus(" جم") ?: DASH

    fun percent(v: BigDecimal?): String =
        v?.setScale(2, RoundingMode.HALF_UP)?.toPlainString()?.plus("٪") ?: DASH

    /** الفرق بالكلام — مفيش إشارة + أو − على أي مبلغ في التطبيق. diff = المحسوب − المكتوب. */
    fun differenceSentence(diff: BigDecimal?): String = when {
        diff == null -> "المقارنة متوقفة — بيانات ناقصة"
        diff.abs() < BigDecimal("0.005") -> "مطابق"
        diff.signum() > 0 -> "المحسوب أكتر من المكتوب بـ " + money(diff.abs())
        else -> "المكتوب أكتر من المحسوب بـ " + money(diff.abs())
    }

    private fun text(v: String?): String = if (v.isNullOrBlank()) DASH else v

    fun title(mode: InvoiceAnalyzer.Mode): String =
        if (mode == InvoiceAnalyzer.Mode.SELL) "جواز صفقة — بيع للمحل" else "جواز صفقة — شراء من محل"

    fun conclusion(status: InvoiceAnalyzer.Status): String = when (status) {
        InvoiceAnalyzer.Status.COMPLETE -> "النتيجة مكتملة على البيانات المسجلة وقت التحليل."
        InvoiceAnalyzer.Status.PARTIAL -> "النتيجة مكتملة جزئيًا: بعض بنود المقارنة غير متاحة، والأرقام المحسوبة صحيحة على المدخلات."
        InvoiceAnalyzer.Status.NEEDS_REVIEW -> "النتيجة تحتاج مراجعة قبل الاعتماد: فيه أخطاء أو تعارض في البيانات — راجع قسم الملاحظات والتحذيرات."
        InvoiceAnalyzer.Status.NOT_ANALYZABLE -> "مفيش حكم على الفاتورة دي: البيانات الأساسية (الوزن أو سعر الجرام) ناقصة."
    }

    fun build(
        mode: InvoiceAnalyzer.Mode,
        result: InvoiceAnalyzer.InvoiceResult,
        meta: PassportMeta = PassportMeta(),
        createdAt: String
    ): DealPassport {
        val buy = mode == InvoiceAnalyzer.Mode.BUY
        val metaRows = mutableListOf(
            PassportField("اسم المحل", text(meta.merchantName)),
            PassportField("رقم الفاتورة", text(meta.invoiceNumber)),
            PassportField("تاريخ الفاتورة", text(meta.invoiceDate)),
            PassportField("وضع التحليل", if (buy) "شراء من محل" else "بيع للمحل"),
            PassportField("وقت إصدار الجواز", createdAt)
        )
        if (meta.appVersion.isNotBlank()) metaRows.add(PassportField("نسخة التطبيق", meta.appVersion))
        if (meta.notes.isNotBlank()) metaRows.add(PassportField("ملاحظات المستخدم", meta.notes))

        val sections = mutableListOf<PassportSection>()

        result.items.forEachIndexed { index, item ->
            val i = item.input
            val rows = mutableListOf<PassportField>()
            rows.add(PassportField("النوع", i.kind.label))
            rows.add(PassportField("عدد القطع", i.pieces.toString()))
            rows.add(PassportField("العيار", if (i.karat == 0) "فضة" else i.karat.toString()))
            rows.add(PassportField("الوزن الإجمالي", grams(i.grossGrams)))
            rows.add(
                PassportField(
                    "الفصوص",
                    if (i.stonesKnown) grams(i.stonesGrams) else "مش واضحة — الحساب من غير فصوص",
                    if (i.stonesKnown) Emphasis.NORMAL else Emphasis.WARN
                )
            )
            rows.add(PassportField("الوزن الصافي للذهب", grams(item.netGrams)))
            rows.add(PassportField(if (buy) "سعر الجرام المستخدم" else "سعر عرض المحل للجرام", money(i.gramPrice)))
            rows.add(PassportField(if (buy) "قيمة الذهب" else "قيمة الاسترداد", money(item.metalValue)))
            if (buy) {
                rows.add(PassportField("المصنعية", money(item.workmanship)))
                rows.add(PassportField("الدمغة", money(item.hallmark)))
                rows.add(PassportField("الضريبة", money(item.vat)))
                rows.add(PassportField("الكاش باك المحتمل", money(item.cashback), Emphasis.NORMAL))
            }
            rows.add(PassportField("الخصم", money(item.discount)))
            rows.add(
                PassportField(
                    if (buy) "إجمالي الصنف" else "صافي عرض الشراء",
                    money(item.total),
                    if (item.total == null) Emphasis.BAD else Emphasis.NORMAL
                )
            )
            if (buy && item.rangeMin != null && item.rangeMax != null) {
                rows.add(PassportField("نطاق السوق المنشور للمصنعية",
                    money(item.rangeMin) + " – " + money(item.rangeMax) + " لكل جرام"))
                item.rangeVerdict?.let {
                    rows.add(PassportField("المصنعية مقارنة بالنطاق", it.label,
                        if (it == InvoiceAnalyzer.RangeVerdict.IN_RANGE) Emphasis.GOOD else Emphasis.WARN))
                }
                item.officialAverage?.let {
                    rows.add(PassportField("متوسط محاسبي ضريبي (مش مصنعية سوق)", money(it)))
                }
            } else if (buy && item.referencePerGram != null) {
                rows.add(PassportField("المرجعية للجرام", money(item.referencePerGram)))
                rows.add(PassportField("الفرق عن المرجعية", money(item.referenceDiff)))
                item.referencePeriod?.let { rows.add(PassportField("فترة المرجعية", it)) }
                if (item.referenceNeedsUpdate) {
                    rows.add(PassportField("حالة المرجعية", "الجدول محتاج تحديث", Emphasis.WARN))
                }
            }
            rows.add(PassportField("حالة الصنف", item.status.label,
                if (item.status == InvoiceAnalyzer.Status.COMPLETE) Emphasis.GOOD else Emphasis.WARN))

            val notes = mutableListOf<String>()
            item.cashbackCondition?.let { notes.add("شرط الكاش باك: " + it) }
            item.issues.forEach { notes.add(severityMark(it.severity) + it.message) }

            val name = i.name.ifBlank { "" }
            sections.add(
                PassportSection(
                    "الصنف " + (index + 1) + (if (name.isBlank()) "" else " — " + name),
                    rows,
                    notes
                )
            )
        }

        // الإجماليات: لو أي صنف فيه قيمة ناقصة، الإجمالي بيتكتب «—» مش صفر —
        // الصفر معناه «مفيش»، والناقص معناه «مش معروف»، والاتنين مش حاجة واحدة.
        val items = result.items
        val anyMissing = items.isEmpty()
        fun gate(known: Boolean, value: BigDecimal?): String = if (known && !anyMissing) money(value) else DASH

        val totals = mutableListOf<PassportField>()
        totals.add(PassportField("قيمة الذهب", gate(items.all { it.metalValue != null }, result.metalTotal)))
        if (buy) {
            totals.add(PassportField("المصنعية", gate(items.all { it.workmanship != null }, result.workmanshipTotal)))
            totals.add(PassportField("الدمغة", gate(items.all { it.hallmark != null }, result.hallmarkTotal)))
            totals.add(PassportField("الضريبة", gate(items.all { it.vat != null }, result.vatTotal)))
            totals.add(PassportField("الخصم", money(result.discountTotal)))
            totals.add(
                PassportField(
                    "الكاش باك المحتمل (منفصل، مش مخصوم)",
                    if (items.any { it.cashback != null }) money(result.cashbackTotal) else "غير متاح"
                )
            )
            totals.add(
                PassportField(
                    "المطلوب دفعه",
                    gate(items.all { it.total != null }, result.payable),
                    if (items.all { it.total != null }) Emphasis.GOOD else Emphasis.BAD
                )
            )
        } else {
            totals.add(
                PassportField(
                    "صافي عرض الشراء",
                    gate(items.all { it.total != null }, result.payable),
                    if (items.all { it.total != null }) Emphasis.GOOD else Emphasis.BAD
                )
            )
        }
        result.statedInvoiceTotal?.let {
            totals.add(PassportField("المكتوب في الفاتورة", money(it)))
            val statedDiff = result.differenceFromStated
            totals.add(PassportField("الفرق بين المحسوب والمكتوب",
                differenceSentence(statedDiff),
                if (statedDiff == null) Emphasis.WARN else Emphasis.NORMAL,
                statedDiff?.let { PassportDiff(money(it.abs()), it.signum()) }))
        }
        totals.add(PassportField("حالة التحليل", result.status.label,
            if (result.status == InvoiceAnalyzer.Status.COMPLETE) Emphasis.GOOD else Emphasis.WARN))
        sections.add(PassportSection("الإجماليات", totals))

        val allIssues = mutableListOf<String>()
        result.issues.forEach { allIssues.add(severityMark(it.severity) + it.message) }
        result.items.forEachIndexed { idx, item ->
            item.issues.filter { it.severity == InvoiceAnalyzer.Severity.ERROR }.forEach {
                allIssues.add("صنف " + (idx + 1) + ": " + it.message)
            }
        }
        if (allIssues.isNotEmpty()) {
            sections.add(PassportSection("الملاحظات والتحذيرات", notes = allIssues))
        }

        val notes = mutableListOf<String>()
        notes.add("القيم دي لقطة ثابتة وقت التحليل، ومابتتعادش حسابها لما أسعار السوق تتحدث.")
        if (buy) {
            notes.add("الدمغة ١.٥٠ ج/جم للمشغول و٠.٠٢ ج/جم للسبائك فوق ١٠٠ جم، والضريبة ١٤٪ على المصنعية بس.")
            notes.add("المقارنة بالمرجعية استرشادية، ومش إثبات إن المحل مخالف.")
        } else {
            notes.add("وضع البيع: المصنعية المدفوعة والدمغة والضريبة لا تُضاف لقيمة الاسترداد.")
        }
        if (buy) notes.add("الكاش باك محتمل ومنفصل، ومش مخصوم من المطلوب دفعه.")

        return DealPassport(
            title = title(mode),
            createdAt = createdAt,
            mode = mode.name,
            statusLine = result.status.label,
            conclusion = conclusion(result.status),
            meta = metaRows,
            sections = sections,
            notes = notes
        )
    }

    private fun severityMark(severity: InvoiceAnalyzer.Severity): String = when (severity) {
        InvoiceAnalyzer.Severity.ERROR -> "خطأ: "
        InvoiceAnalyzer.Severity.WARNING -> "تحذير: "
        InvoiceAnalyzer.Severity.INFO -> "ملاحظة: "
    }
}
