package com.mersad.gold.data

import android.content.ContentValues
import com.mersad.gold.domain.Adjustment
import com.mersad.gold.domain.AdjustmentType
import com.mersad.gold.domain.Completeness
import com.mersad.gold.domain.ExtractedField
import com.mersad.gold.domain.InvoiceDraft
import com.mersad.gold.domain.InvoiceItem
import com.mersad.gold.domain.M
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

data class InvoiceSummary(
    val id: Long,
    val merchantName: String,
    val invoiceNumber: String,
    val issuedAt: String?,
    val totalDue: String?,
    val completeness: String?,
    val createdAt: String
)

class InvoiceRepository(private val db: AppDatabase) {

    private val iso: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE_TIME

    fun insertInvoice(
        draft: InvoiceDraft,
        imagePath: String?,
        rawText: String,
        fields: List<ExtractedField>,
        completeness: Completeness,
        notes: String = ""
    ): Long {
        val w = db.writableDatabase
        w.beginTransaction()
        try {
            val now = LocalDateTime.now().format(iso)
            val merchantId = if (draft.merchantName.isNotBlank()) upsertMerchant(draft.merchantName) else null
            val cv = ContentValues().apply {
                put("merchant_id", merchantId)
                put("merchant_name", draft.merchantName)
                put("invoice_number", draft.invoiceNumber)
                put("issued_at", draft.issuedAt?.format(iso))
                put("work_type", draft.workType)
                put("region", draft.region)
                put("design_complexity", draft.designComplexity)
                put("image_path", imagePath)
                put("raw_text", rawText)
                put("total_before_discount", draft.totalBeforeDiscount.toDb())
                put("total_due", draft.totalDue.toDb())
                put("declared_wm_total", draft.declaredWorkmanshipTotal.toDb())
                put("declared_wm_per_gram", draft.declaredWorkmanshipPerGram.toDb())
                put("completeness", completeness.name)
                put("notes", notes)
                put("created_at", now)
                put("updated_at", now)
            }
            val invoiceId = w.insertOrThrow("invoices", null, cv)

            draft.items.forEach { item ->
                val icv = ContentValues().apply {
                    put("invoice_id", invoiceId)
                    put("description", item.description)
                    put("karat", item.karat)
                    put("pieces", item.pieces)
                    put("gross_weight", item.grossWeight.toDb())
                    put("stone_weight", item.stoneWeight.toDb())
                    put("net_weight", item.netGoldWeight.toDb())
                    put("declared_wm_total", item.declaredWorkmanshipTotal.toDb())
                    put("declared_wm_per_gram", item.declaredWorkmanshipPerGram.toDb())
                }
                w.insertOrThrow("invoice_items", null, icv)
            }

            draft.adjustments.forEach { a ->
                val acv = ContentValues().apply {
                    put("invoice_id", invoiceId)
                    put("type", a.type.name)
                    put("label", a.label)
                    put("amount", a.amount.toDb())
                    put("known", a.known.toIntFlag())
                }
                w.insertOrThrow("invoice_adjustments", null, acv)
            }

            fields.forEach { f ->
                val fcv = ContentValues().apply {
                    put("invoice_id", invoiceId)
                    put("field_key", f.key)
                    put("label", f.label)
                    put("value", f.value)
                    put("raw_line", f.rawLine)
                    put("confidence", f.confidence)
                    put("needs_review", f.needsReview.toIntFlag())
                    put("confirmed", 0)
                }
                w.insertOrThrow("extracted_invoice_fields", null, fcv)
            }

            val tcv = ContentValues().apply {
                put("invoice_id", invoiceId)
                put("kind", "PURCHASE")
                put("occurred_at", (draft.issuedAt ?: LocalDateTime.now()).format(iso))
                put("total_amount", draft.totalDue.toDb())
                put("notes", "")
            }
            w.insertOrThrow("transactions", null, tcv)

            w.setTransactionSuccessful()
            return invoiceId
        } finally {
            w.endTransaction()
        }
    }

    fun upsertMerchant(name: String): Long {
        val w = db.writableDatabase
        w.rawQuery("SELECT id FROM merchants WHERE name = ? LIMIT 1", arrayOf(name)).use { c ->
            if (c.moveToFirst()) return c.getLong(0)
        }
        val cv = ContentValues().apply {
            put("name", name)
            put("created_at", LocalDateTime.now().format(iso))
        }
        return w.insertOrThrow("merchants", null, cv)
    }

    fun listInvoices(limit: Int = 200): List<InvoiceSummary> {
        val out = mutableListOf<InvoiceSummary>()
        db.readableDatabase.rawQuery(
            "SELECT id, merchant_name, invoice_number, issued_at, total_due, completeness, created_at " +
                "FROM invoices ORDER BY id DESC LIMIT ?", arrayOf(limit.toString())
        ).use { c ->
            while (c.moveToNext()) {
                out += InvoiceSummary(
                    id = c.getLong(0),
                    merchantName = c.getString(1) ?: "",
                    invoiceNumber = c.getString(2) ?: "",
                    issuedAt = c.getString(3),
                    totalDue = c.getString(4),
                    completeness = c.getString(5),
                    createdAt = c.getString(6) ?: ""
                )
            }
        }
        return out
    }

    fun getDraft(invoiceId: Long): InvoiceDraft? {
        val r = db.readableDatabase
        var draft: InvoiceDraft? = null
        r.rawQuery(
            "SELECT merchant_name, invoice_number, issued_at, work_type, region, design_complexity, " +
                "total_before_discount, total_due, declared_wm_total, declared_wm_per_gram, notes " +
                "FROM invoices WHERE id = ?", arrayOf(invoiceId.toString())
        ).use { c ->
            if (c.moveToNext()) {
                draft = InvoiceDraft(
                    merchantName = c.getString(0) ?: "",
                    invoiceNumber = c.getString(1) ?: "",
                    issuedAt = c.getString(2)?.let { runCatching { LocalDateTime.parse(it, iso) }.getOrNull() },
                    workType = c.getString(3) ?: "",
                    region = c.getString(4) ?: "",
                    designComplexity = c.getString(5) ?: "",
                    totalBeforeDiscount = c.getString(6).toBd(),
                    totalDue = c.getString(7).toBd(),
                    declaredWorkmanshipTotal = c.getString(8).toBd(),
                    declaredWorkmanshipPerGram = c.getString(9).toBd(),
                    notes = c.getString(10) ?: ""
                )
            }
        }
        val base = draft ?: return null
        return base.copy(items = loadItems(invoiceId), adjustments = loadAdjustments(invoiceId))
    }

    fun loadItems(invoiceId: Long): List<InvoiceItem> {
        val out = mutableListOf<InvoiceItem>()
        db.readableDatabase.rawQuery(
            "SELECT id, description, karat, pieces, gross_weight, stone_weight, net_weight, " +
                "declared_wm_total, declared_wm_per_gram FROM invoice_items WHERE invoice_id = ? ORDER BY id",
            arrayOf(invoiceId.toString())
        ).use { c ->
            while (c.moveToNext()) {
                out += InvoiceItem(
                    id = c.getLong(0),
                    description = c.getString(1) ?: "",
                    karat = if (c.isNull(2)) null else c.getInt(2),
                    pieces = c.getInt(3),
                    grossWeight = c.getString(4).toBd(),
                    stoneWeight = c.getString(5).toBd(),
                    netGoldWeight = c.getString(6).toBd(),
                    declaredWorkmanshipTotal = c.getString(7).toBd(),
                    declaredWorkmanshipPerGram = c.getString(8).toBd()
                )
            }
        }
        return out
    }

    fun loadAdjustments(invoiceId: Long): List<Adjustment> {
        val out = mutableListOf<Adjustment>()
        db.readableDatabase.rawQuery(
            "SELECT type, label, amount, known FROM invoice_adjustments WHERE invoice_id = ? ORDER BY id",
            arrayOf(invoiceId.toString())
        ).use { c ->
            while (c.moveToNext()) {
                out += Adjustment(
                    type = AdjustmentType.of(c.getString(0)),
                    label = c.getString(1) ?: "",
                    amount = c.getString(2).toBd() ?: M.ZERO,
                    known = c.getInt(3) == 1
                )
            }
        }
        return out
    }

    fun loadFields(invoiceId: Long): List<ExtractedField> {
        val out = mutableListOf<ExtractedField>()
        db.readableDatabase.rawQuery(
            "SELECT field_key, label, value, raw_line, confidence, needs_review FROM extracted_invoice_fields " +
                "WHERE invoice_id = ? ORDER BY id", arrayOf(invoiceId.toString())
        ).use { c ->
            while (c.moveToNext()) {
                out += ExtractedField(
                    key = c.getString(0) ?: "",
                    label = c.getString(1) ?: "",
                    value = c.getString(2) ?: "",
                    rawLine = c.getString(3) ?: "",
                    confidence = c.getDouble(4),
                    needsReview = c.getInt(5) == 1
                )
            }
        }
        return out
    }

    fun deleteInvoice(invoiceId: Long) {
        db.writableDatabase.delete("invoices", "id = ?", arrayOf(invoiceId.toString()))
    }
}
