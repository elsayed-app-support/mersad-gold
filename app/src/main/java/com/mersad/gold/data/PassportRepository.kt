package com.mersad.gold.data

import android.content.ContentValues
import com.mersad.gold.domain.CalcResult
import com.mersad.gold.domain.Completeness
import com.mersad.gold.domain.MarketComparison
import com.mersad.gold.domain.MarketSample
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import org.json.JSONArray
import org.json.JSONObject

data class PassportSummary(
    val id: Long,
    val invoiceId: Long,
    val issuedAt: String,
    val completeness: String?,
    val merchantName: String?,
    val totalDue: String?
)

class PassportRepository(private val db: AppDatabase) {

    private val iso: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE_TIME

    fun saveCalculation(invoiceId: Long, referenceId: Long?, r: CalcResult): Long {
        val issues = JSONArray()
        r.issues.forEach { i ->
            issues.put(
                JSONObject()
                    .put("code", i.code.name)
                    .put("message", i.message)
                    .put("field", i.field ?: "")
                    .put("blocking", i.blocking)
            )
        }
        val cv = ContentValues().apply {
            put("invoice_id", invoiceId)
            put("reference_id", referenceId)
            put("net_weight_total", r.netGoldWeightTotal.toDb())
            put("gold_value", r.goldValue.toDb())
            put("declared_wm", r.declaredWorkmanship.toDb())
            put("inferred_wm", r.inferredWorkmanship.toDb())
            put("inferred_label", r.inferredLabel)
            put("wm_per_gram", r.workmanshipPerGram.toDb())
            put("ratio_to_gold", r.workmanshipRatioToGold.toDb())
            put("ratio_to_invoice", r.workmanshipRatioToInvoice.toDb())
            put("diff_declared_inferred", r.differenceDeclaredVsInferred.toDb())
            put("total_cost", r.totalCost.toDb())
            put("total_cost_per_gram", r.totalCostPerGram.toDb())
            put("completeness", r.completeness.name)
            put("definitive", r.definitive.toIntFlag())
            put("issues_json", issues.toString())
            put("computed_at", LocalDateTime.now().format(iso))
        }
        return db.writableDatabase.insertOrThrow("workmanship_calculations", null, cv)
    }

    fun saveComparison(invoiceId: Long, calcId: Long?, c: MarketComparison): Long {
        val cv = ContentValues().apply {
            put("invoice_id", invoiceId)
            put("calc_id", calcId)
            put("avg_wm", c.average.toDb())
            put("min_wm", c.min.toDb())
            put("max_wm", c.max.toDb())
            put("sample_count", c.sampleCount)
            put("region", c.region)
            put("last_updated", c.lastUpdated?.toString())
            put("diff_from_avg", c.differenceFromAverage.toDb())
            put("verdict", c.verdict)
            put("available", c.available.toIntFlag())
            put("created_at", LocalDateTime.now().format(iso))
        }
        return db.writableDatabase.insertOrThrow("local_market_comparisons", null, cv)
    }

    fun createPassport(
        invoiceId: Long,
        calcId: Long?,
        comparisonId: Long?,
        completeness: Completeness,
        payloadJson: String,
        correctionsJson: String
    ): Long {
        val now = LocalDateTime.now().format(iso)
        val cv = ContentValues().apply {
            put("invoice_id", invoiceId)
            put("calc_id", calcId)
            put("comparison_id", comparisonId)
            put("issued_at", now)
            put("completeness", completeness.name)
            put("payload_json", payloadJson)
            put("corrections_json", correctionsJson)
            put("created_at", now)
        }
        return db.writableDatabase.insertOrThrow("deal_passports", null, cv)
    }

    fun listPassports(limit: Int = 200): List<PassportSummary> {
        val out = mutableListOf<PassportSummary>()
        db.readableDatabase.rawQuery(
            "SELECT p.id, p.invoice_id, p.issued_at, p.completeness, i.merchant_name, i.total_due " +
                "FROM deal_passports p JOIN invoices i ON i.id = p.invoice_id ORDER BY p.id DESC LIMIT ?",
            arrayOf(limit.toString())
        ).use { c ->
            while (c.moveToNext()) {
                out += PassportSummary(
                    id = c.getLong(0),
                    invoiceId = c.getLong(1),
                    issuedAt = c.getString(2) ?: "",
                    completeness = c.getString(3),
                    merchantName = c.getString(4),
                    totalDue = c.getString(5)
                )
            }
        }
        return out
    }

    fun passportPayload(passportId: Long): String? {
        db.readableDatabase.rawQuery(
            "SELECT payload_json FROM deal_passports WHERE id = ?", arrayOf(passportId.toString())
        ).use { c -> if (c.moveToNext()) return c.getString(0) }
        return null
    }

    /** عينات المقارنة: معاملات المستخدم المعتمدة على الجهاز فقط. */
    fun loadSamples(): List<MarketSample> {
        val out = mutableListOf<MarketSample>()
        db.readableDatabase.rawQuery(
            "SELECT i.id, it.karat, it.net_weight, i.work_type, i.design_complexity, i.region, i.issued_at, " +
                "c.wm_per_gram FROM invoices i " +
                "JOIN invoice_items it ON it.invoice_id = i.id " +
                "JOIN workmanship_calculations c ON c.invoice_id = i.id " +
                "WHERE c.definitive = 1 AND it.karat IS NOT NULL AND it.net_weight IS NOT NULL " +
                "AND c.wm_per_gram IS NOT NULL GROUP BY i.id", null
        ).use { c ->
            while (c.moveToNext()) {
                val issued = c.getString(6)
                val date = runCatching { LocalDateTime.parse(issued, iso).toLocalDate() }
                    .getOrElse { runCatching { LocalDate.parse(issued) }.getOrDefault(LocalDate.now()) }
                out += MarketSample(
                    id = c.getLong(0),
                    karat = c.getInt(1),
                    netWeight = c.getString(2).toBd() ?: BigDecimal.ZERO,
                    workType = c.getString(3) ?: "",
                    designComplexity = c.getString(4) ?: "",
                    region = c.getString(5) ?: "",
                    transactionDate = date,
                    workmanshipPerGram = c.getString(7).toBd() ?: BigDecimal.ZERO
                )
            }
        }
        return out
    }

    /** حذف بيانات المستخدم بالكامل (سياسة الخصوصية). */
    fun deleteAllUserData() {
        val w = db.writableDatabase
        w.beginTransaction()
        try {
            listOf(
                "deal_passports", "local_market_comparisons", "workmanship_calculations",
                "transactions", "invoice_adjustments", "extracted_invoice_fields",
                "invoice_items", "invoices", "gold_reference_prices", "merchants", "audit_logs"
            ).forEach { w.delete(it, null, null) }
            w.setTransactionSuccessful()
        } finally {
            w.endTransaction()
        }
    }
}

class AuditLogRepository(private val db: AppDatabase) {

    private val iso: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE_TIME

    fun log(entity: String, entityId: String?, action: String, details: String) {
        val cv = ContentValues().apply {
            put("entity", entity)
            put("entity_id", entityId)
            put("action", action)
            put("details", details)
            put("created_at", LocalDateTime.now().format(iso))
        }
        db.writableDatabase.insert("audit_logs", null, cv)
    }

    fun recent(limit: Int = 100): List<String> {
        val out = mutableListOf<String>()
        db.readableDatabase.rawQuery(
            "SELECT created_at, entity, action, details FROM audit_logs ORDER BY id DESC LIMIT ?",
            arrayOf(limit.toString())
        ).use { c ->
            while (c.moveToNext()) {
                out += c.getString(0) + " | " + c.getString(1) + " | " + c.getString(2) + " | " + (c.getString(3) ?: "")
            }
        }
        return out
    }
}
