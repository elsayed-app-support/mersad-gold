package com.mersad.gold

import com.mersad.gold.util.Csv
import org.junit.Assert.assertEquals
import org.junit.Test

class CsvTest {

    @Test
    fun `round trip keeps commas and quotes`() {
        val rows = listOf(
            listOf("karat", "price_per_gram", "notes"),
            listOf("21", "5000.00", "سعر, مع فاصلة"),
            listOf("18", "4285.71", "بعلامة \"تنصيص\"")
        )
        val text = Csv.write(rows)
        val back = Csv.read(text)
        assertEquals(3, back.size)
        assertEquals("سعر, مع فاصلة", back[1][2])
        assertEquals("بعلامة \"تنصيص\"", back[2][2])
        assertEquals("5000.00", back[1][1])
    }

    @Test
    fun `empty input returns empty list`() {
        assertEquals(0, Csv.read("").size)
    }
}
