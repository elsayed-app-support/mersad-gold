package com.mersad.gold.data

import android.content.ContentValues
import com.mersad.gold.domain.M
import com.mersad.gold.domain.Reliability
import com.mersad.gold.domain.ReferencePriceSnapshot
import com.mersad.gold.util.Csv
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter

class ReferencePriceRepository(private val db: AppDatabase) {

    private val isoDate: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE
    private val isoDateTime: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE_TIME

    fun insert(s: ReferencePriceSnapshot): Long {
        val cv = ContentValues().apply {
            put("karat", s.karat)
            put("price_per_gram", s.pricePerGram.toDb())
            put("price_date", s.dateTime.toLocalDate().format(isoDate))
            put("price_time", s.dateTime.toLocalTime().toString())
            put("source", s.source)
            put("source_updated_at", s.sourceUpdatedAt?.format(isoDateTime))
            put("reliability", s.reliability.name)
            put("notes", s.notes)
            put("created_at", LocalDateTime.now().format(isoDateTime))
        }
        return db.writableDatabase.insertOrThrow("gold_reference_prices", null, cv)
    }

    fun listAll(): List<ReferencePriceSnapshot> {
        val out = mutableListOf<ReferencePriceSnapshot>()
        db.readableDatabase.rawQuery(
            "SELECT id, karat, price_per_gram, price_date, price_time, source, source_updated_at, reliability, notes " +
                "FROM gold_reference_prices ORDER BY price_date DESC, price_time DESC", null
        ).use { c ->
            while (c.moveToNext()) {
                out += ReferencePriceSnapshot(
                    id = c.getLong(0),
                    karat = c.getInt(1),
                    pricePerGram = c.getString(2).toBd() ?: M.ZERO,
                    dateTime = parseDateTime(c.getString(3), c.getString(4)),
                    source = c.getString(5) ?: "",
                    sourceUpdatedAt = c.getString(6)?.let { runCatching { LocalDateTime.parse(it, isoDateTime) }.getOrNull() },
                    reliability = runCatching { Reliability.valueOf(c.getString(7) ?: "ESTIMATED") }
                        .getOrDefault(Reliability.ESTIMATED),
                    notes = c.getString(8) ?: ""
                )
            }
        }
        return out
    }

    fun delete(id: Long) {
        db.writableDatabase.delete("gold_reference_prices", "id = ?", arrayOf(id.toString()))
    }

    fun exportCsv(): String {
        val rows = mutableListOf(
            listOf("karat", "price_per_gram", "date", "time", "source", "source_updated_at", "reliability", "notes")
        )
        listAll().forEach { s ->
            rows += listOf(
                s.karat.toString(),
                s.pricePerGram.toPlainString(),
                s.dateTime.toLocalDate().format(isoDate),
                s.dateTime.toLocalTime().toString(),
                s.source,
                s.sourceUpdatedAt?.format(isoDateTime) ?: "",
                s.reliability.name,
                s.notes
            )
        }
        return Csv.write(rows)
    }

    /** استيراد لقطات من CSV. يرجع عدد الصفوف المضافة. */
    fun importCsv(text: String): Int {
        val rows = Csv.read(text)
        if (rows.isEmpty()) return 0
        var added = 0
        val header = rows.first().map { it.trim().lowercase() }
        val start = if (header.contains("karat")) 1 else 0
        for (i in start until rows.size) {
            val r = rows[i]
            if (r.size < 4) continue
            val karat = r.getOrNull(0)?.trim()?.toIntOrNull() ?: continue
            val price = r.getOrNull(1)?.trim()?.toBigDecimalOrNull() ?: continue
            val date = runCatching { LocalDate.parse(r.getOrNull(2)?.trim(), isoDate) }.getOrNull() ?: continue
            val time = runCatching { LocalTime.parse(r.getOrNull(3)?.trim()) }.getOrDefault(LocalTime.NOON)
            insert(
                ReferencePriceSnapshot(
                    karat = karat,
                    pricePerGram = price,
                    dateTime = LocalDateTime.of(date, time),
                    source = r.getOrNull(4)?.trim() ?: "",
                    sourceUpdatedAt = r.getOrNull(5)?.trim()?.takeIf { it.isNotBlank() }
                        ?.let { runCatching { LocalDateTime.parse(it, isoDateTime) }.getOrNull() },
                    reliability = runCatching { Reliability.valueOf(r.getOrNull(6)?.trim() ?: "ESTIMATED") }
                        .getOrDefault(Reliability.ESTIMATED),
                    notes = r.getOrNull(7)?.trim() ?: ""
                )
            )
            added++
        }
        return added
    }

    private fun parseDateTime(date: String?, time: String?): LocalDateTime {
        val d = runCatching { LocalDate.parse(date, isoDate) }.getOrDefault(LocalDate.now())
        val t = runCatching { LocalTime.parse(time) }.getOrDefault(LocalTime.NOON)
        return LocalDateTime.of(d, t)
    }
}
