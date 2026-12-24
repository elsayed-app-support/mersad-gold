package com.mersad.gold.util

/** CSV بسيط مع دعم علامات التنصيص. */
object Csv {

    fun write(rows: List<List<String>>): String = rows.joinToString("\n") { row ->
        row.joinToString(",") { cell ->
            if (cell.contains(',') || cell.contains('"') || cell.contains('\n')) {
                "\"" + cell.replace("\"", "\"\"") + "\""
            } else cell
        }
    }

    fun read(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val current = mutableListOf<String>()
        val cell = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                inQuotes && c == '"' && i + 1 < text.length && text[i + 1] == '"' -> {
                    cell.append('"'); i++
                }
                c == '"' -> inQuotes = !inQuotes
                c == ',' && !inQuotes -> {
                    current.add(cell.toString()); cell.clear()
                }
                (c == '\n' || c == '\r') && !inQuotes -> {
                    if (c == '\r' && i + 1 < text.length && text[i + 1] == '\n') i++
                    current.add(cell.toString()); cell.clear()
                    if (current.any { it.isNotBlank() }) rows.add(current.toList())
                    current.clear()
                }
                else -> cell.append(c)
            }
            i++
        }
        if (cell.isNotEmpty() || current.isNotEmpty()) {
            current.add(cell.toString())
            if (current.any { it.isNotBlank() }) rows.add(current.toList())
        }
        return rows
    }
}
