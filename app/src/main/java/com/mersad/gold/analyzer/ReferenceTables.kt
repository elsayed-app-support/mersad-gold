package com.mersad.gold.analyzer

import android.content.Context
import org.json.JSONObject
import java.math.BigDecimal

/**
 * جداول BTC المعلنة (أسعار المستهلك النهائي) من ملف جوه التطبيق.
 *
 * مهم: عمود «المصنعية+الدمغة» شامل الاتنين. فالمرجعية دي بتتقارن مع
 * (المصنعية المأخوذة + الدمغة) مش مع المصنعية لوحدها — وإلا الدمغة بتتحسب مرتين.
 */
object ReferenceTables {

    data class Row(
        val karat: Int,
        val group: String,
        val name: String,
        val grams: BigDecimal?,
        /** مصنعية + دمغة للجرام (شاملة الدمغة). */
        val workmanshipPerGram: BigDecimal,
        val cashbackWithBox: BigDecimal?,
        val cashbackWithoutBox: BigDecimal?,
        val cashbackSingle: BigDecimal? = null
    )

    data class Table(
        val label: String,
        val karat: Int,
        val rows: List<Row>,
        /** الفترة المطبوعة على الجدول نفسه: «2025 / 2026» أو «2025». */
        val periodLabel: String = "",
        /** تاريخ إدخال الجدول عندنا — منه بنحسب إذا كان محتاج تحديث. */
        val captured: String = ""
    ) {
        /** أقدم من ١٢ شهر من تاريخ الإدخال = محتاج تحديث. */
        val needsUpdate: Boolean
            get() {
                val d = runCatching { java.time.LocalDate.parse(captured) }.getOrNull() ?: return true
                return java.time.temporal.ChronoUnit.MONTHS.between(d, java.time.LocalDate.now()) >= 12
            }
    }

    @Volatile
    private var loaded: Map<Int, Table>? = null

    fun tables(context: Context): Map<Int, Table> {
        loaded?.let { return it }
        val text = context.assets.open("reference/btc-consumer-tables.json")
            .bufferedReader(Charsets.UTF_8).use { it.readText() }
        val root = JSONObject(text)
        val out = LinkedHashMap<Int, Table>()
        val tables = root.getJSONObject("tables")
        tables.keys().forEach { key ->
            val karat = when (key) {
                "gold24" -> 24
                "gold21" -> 21
                "silver" -> 0
                else -> return@forEach
            }
            val t = tables.getJSONObject(key)
            val rows = ArrayList<Row>()
            val arr = t.getJSONArray("rows")
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                rows.add(
                    Row(
                        karat = karat,
                        group = o.optString("group"),
                        name = o.optString("name"),
                        grams = o.optString("grams", "").toBigDecimalOrNull(),
                        workmanshipPerGram = o.optString("workmanship").toBigDecimalOrNull()
                            ?: BigDecimal.ZERO,
                        cashbackWithBox = o.optString("cashback_box", "").toBigDecimalOrNull(),
                        cashbackWithoutBox = o.optString("cashback_no_box", "").toBigDecimalOrNull(),
                        cashbackSingle = o.optString("cashback", "").toBigDecimalOrNull()
                    )
                )
            }
            out[karat] = Table(
                label = t.optString("label"),
                karat = karat,
                rows = rows,
                periodLabel = t.optString("period_label"),
                captured = t.optString("captured")
            )
        }
        loaded = out
        return out
    }

    /** المرشحون لعيار ووزن: مطابقة الوزن بالظبط الأول، وبعدين أقرب وزن. */
    /** كلمات دالة على نوع المنتج — عشان «خاتم» مايتقارنش بمرجعية «سبيكة». */
    private val KEYWORDS = listOf(
        "خاتم", "اسورة", "إسورة", "سلسلة", "تعليقة", "إطار", "اطار", "غريبة", "غريبات",
        "جنيه", "ربع", "نصف", "سبيكة", "بيضاوية", "كيلو", "خريطة", "خريطه", "قلب", "هدية", "اميرات", "ديزني"
    )

    private fun keywordsOf(text: String): Set<String> = KEYWORDS.filter { text.contains(it) }.toSet()

    /**
     * المرشحون: نفس العيار، ونفس نوع المنتج لو الاسم فيه كلمة نوع، وبعد كده أقرب وزن.
     */
    fun candidates(context: Context, karat: Int, grams: BigDecimal, name: String = ""): List<Row> {
        val table = tables(context)[karat] ?: return emptyList()
        val wanted = keywordsOf(name)
        // الصفوف اللي بتشترك مع اسم الصنف في أكبر عدد كلمات — مش أي كلمة.
        val sameType = if (wanted.isEmpty()) table.rows else {
            val scored = table.rows.map { it to keywordsOf(it.name).count { k -> k in wanted } }
            val best = scored.maxOfOrNull { it.second } ?: 0
            if (best == 0) emptyList() else scored.filter { it.second == best }.map { it.first }
        }
        if (sameType.isEmpty()) return emptyList()
        val exact = sameType.filter { it.grams != null && it.grams.compareTo(grams) == 0 }
        if (exact.isNotEmpty()) return exact
        val nearest = sameType.filter { it.grams != null }.minByOrNull { (it.grams!! - grams).abs() }
            ?: return emptyList()
        val limit = grams.multiply(BigDecimal("0.30")).max(BigDecimal("1"))
        return if ((nearest.grams!! - grams).abs() <= limit) listOf(nearest) else emptyList()
    }

    /** نطاق سوق عيار ١٨ المنشور + المتوسط المحاسبي (سطر ثانوي). */
    data class Range18(
        val min: BigDecimal,
        val max: BigDecimal,
        val source: String,
        val officialAverage: BigDecimal?,
        val officialLabel: String?
    )

    @Volatile
    private var range18: Range18? = null

    fun range18(context: Context): Range18? {
        range18?.let { return it }
        val r = runCatching {
            val text = context.assets.open("reference/karat18-range.json")
                .bufferedReader(Charsets.UTF_8).use { it.readText() }
            val root = JSONObject(text)
            val range = root.getJSONObject("market_range")
            val avg = root.optJSONObject("official_average")
            Range18(
                min = range.optString("min_per_gram").toBigDecimalOrNull() ?: BigDecimal.ZERO,
                max = range.optString("max_per_gram").toBigDecimalOrNull() ?: BigDecimal.ZERO,
                source = range.optString("source"),
                officialAverage = avg?.optString("value_per_gram")?.toBigDecimalOrNull(),
                officialLabel = avg?.optString("label")
            )
        }.getOrNull()
        range18 = r
        return r
    }

    /** true لو المرجعية اللي اتجابت مش بنفس الوزن بالظبط. */
    fun isApproximate(row: Row, grams: BigDecimal): Boolean =
        row.grams == null || row.grams.compareTo(grams) != 0

    /**
     * مطابقة بالاسم: المطابق بالظبط الأول، وبعده اللي بيبدأ بالكلمة،
     * وبعده أقصر اسم بيحتوي الكلمة — عشان «جنيه تعليقة» ماتتلبسش على «نصف جنيه تعليقة مارفل».
     */
    fun byName(context: Context, karat: Int, query: String): Row? {
        val table = tables(context)[karat] ?: return null
        val q = query.trim()
        val rows = table.rows.filter { it.name.contains(q) || q.contains(it.name) }
        return rows.firstOrNull { it.name == q }
            ?: rows.filter { it.name.startsWith(q) }.minByOrNull { it.name.length }
            ?: rows.minByOrNull { it.name.length }
    }
}
