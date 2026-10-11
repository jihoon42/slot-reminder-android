package com.slotremind.app.text

import com.slotremind.app.support.JvmFormatters
import com.slotremind.app.support.october
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The unit a relative time is said in (docs/app-ios.md §4: the status line's "Updated …", an Upcoming row's time
 * left), and the words the test formatters put on it — the Android ones are ICU's (`FormattersIcuTest`).
 */
class RelativeSpanTest {
    private val now = october(7, 12)

    private data class Case(val offsetSeconds: Long, val count: Long, val unit: RelativeSpan.Unit, val words: String)

    @Test
    fun theLargestWholeUnitIsPickedAndNamedByTheCalendarWhenItIsOneAway() {
        val minute = 60L
        val hour = 3_600L
        val day = 86_400L
        val cases = listOf(
            Case(0, 0, RelativeSpan.Unit.SECONDS, "0 seconds ago"),
            Case(-59, 59, RelativeSpan.Unit.SECONDS, "59 seconds ago"),
            Case(30, 30, RelativeSpan.Unit.SECONDS, "in 30 seconds"),
            Case(-minute, 1, RelativeSpan.Unit.MINUTES, "1 minute ago"),
            Case(59 * minute + 59, 59, RelativeSpan.Unit.MINUTES, "in 59 minutes"),
            Case(hour, 1, RelativeSpan.Unit.HOURS, "in 1 hour"),
            Case(-(23 * hour + 59 * minute), 23, RelativeSpan.Unit.HOURS, "23 hours ago"),
            Case(day, 1, RelativeSpan.Unit.DAYS, "tomorrow"),
            Case(-day, 1, RelativeSpan.Unit.DAYS, "yesterday"),
            Case(2 * day - 1, 1, RelativeSpan.Unit.DAYS, "tomorrow"),
            Case(6 * day + 23 * hour, 6, RelativeSpan.Unit.DAYS, "in 6 days"),
            Case(7 * day, 1, RelativeSpan.Unit.WEEKS, "next week"),
            Case(-13 * day, 1, RelativeSpan.Unit.WEEKS, "last week"),
            Case(14 * day, 2, RelativeSpan.Unit.WEEKS, "in 2 weeks"),
            Case(-29 * day, 4, RelativeSpan.Unit.WEEKS, "4 weeks ago"), // September 8: not yet a calendar month
            Case(-30 * day, 1, RelativeSpan.Unit.MONTHS, "last month"), // September 7
            Case(31 * day, 1, RelativeSpan.Unit.MONTHS, "next month"), // November 7
            Case(-61 * day, 2, RelativeSpan.Unit.MONTHS, "2 months ago"), // August 7
            Case(365 * day, 1, RelativeSpan.Unit.YEARS, "next year"),
            Case(-800 * day, 2, RelativeSpan.Unit.YEARS, "2 years ago"),
        )
        for (case in cases) {
            val instant = now.plusSeconds(case.offsetSeconds)
            val name = "${case.offsetSeconds} s"
            assertEquals(name, RelativeSpan(case.count, case.unit, isPast = case.offsetSeconds <= 0), RelativeSpan.between(instant, now))
            assertEquals(name, case.words, JvmFormatters.en.relative(instant, now))
        }
    }
}
