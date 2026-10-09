package com.slotremind.app.model

import com.slotremind.app.api.ApiJson
import com.slotremind.app.api.LocalDateSerializer
import com.slotremind.app.api.parseApiDate
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * iOS `LocalDateTests`, the wire-format cases (docs/app-ios.md §5.4): `YYYY-MM-DD` both ways, and nothing looser.
 * The other iOS cases (a day's start in nine zones, the date line, ordering, adding months and days) exercise iOS's
 * own `LocalDate` type; here the type is `java.time.LocalDate` and that arithmetic is the platform's — not ported
 * (README, "옮기지 않은 케이스").
 */
class LocalDateTest {
    private val days = listOf(
        LocalDate.of(2026, 9, 1), LocalDate.of(2026, 12, 31), LocalDate.of(2027, 1, 1), LocalDate.of(2024, 2, 29),
        LocalDate.of(2026, 10, 25), // the clocks go back in Europe
        LocalDate.of(2026, 3, 8), // and forward in America
    )

    @Test
    fun theWireFormatIsYyyyMmDdAndReadsBackAsTheSameDay() {
        for (day in days) {
            val text = ApiJson.encodeToString(LocalDateSerializer, day)
            assertEquals("$day", 12, text.length) // ten characters and the quotes
            assertEquals("$day", day, ApiJson.decodeFromString(LocalDateSerializer, text))
            assertEquals("$day", day, parseApiDate(text.trim('"')))
        }
    }

    @Test
    fun theParserTakesTheSpecsFormAndNothingLooser() {
        val cases = listOf(
            "2026-09-01" to LocalDate.of(2026, 9, 1),
            "2024-02-29" to LocalDate.of(2024, 2, 29),
            "2026-02-30" to null, // a lenient parser would read the 2nd of March
            "2026-13-01" to null,
            "2026-9-1" to null,
            "20260901" to null,
            "2026-09-01T00:00:00Z" to null,
            "2026-09-01 " to null,
            "" to null,
        )
        for ((text, expected) in cases) {
            assertEquals(text, expected, parseApiDate(text))
        }
    }
}
