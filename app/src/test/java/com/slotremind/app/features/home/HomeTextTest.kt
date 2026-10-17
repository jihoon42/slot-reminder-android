package com.slotremind.app.features.home

import com.slotremind.app.model.Exam
import com.slotremind.app.support.EnUsLocale
import com.slotremind.app.support.JvmFormatters
import com.slotremind.app.support.XmlStrings
import com.slotremind.app.support.Zones
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/**
 * iOS `HomeTextTests`: the Home tab's words (docs/app-ios.md §4 "Home") in English, compared exactly with the test
 * formatters standing in for ICU: amounts of logtime, the month and the days, the footer sentences, an exam row's
 * second line.
 */
class HomeTextTest {
    @get:Rule
    val locale = EnUsLocale()

    private val strings = XmlStrings.en
    private val formatters = JvmFormatters.en

    /** Wednesday 2026-10-07 12:00 KST. */
    private val now: Instant = Instant.ofEpochSecond(1_791_342_000)

    @Test
    fun anAmountOfLogtimeInHoursAndMinutes() {
        val cases = listOf(0 to "0 min", 1800 to "30 min", 3600 to "1 hr", 171_000 to "47 hr, 30 min", -5 to "0 min")
        for ((seconds, expected) in cases) {
            assertEquals("$seconds", expected, HomeText.time(seconds, formatters))
        }
    }

    @Test
    fun wholeHoursForAMarkOrACapTheMonthAndADayInTheMonthsZone() {
        assertEquals("40 hr", HomeText.hours(40, formatters))
        assertEquals("12 hr", HomeText.hours(12, formatters))
        assertEquals("October 2026", HomeText.monthTitle(YearMonth.of(2026, 10), Zones.seoul, formatters))
        assertEquals("Mon, Oct 5", HomeText.dayTitle(LocalDate.of(2026, 10, 5), Zones.seoul, formatters))
    }

    @Test
    fun theSentencesLoggedUpdatedWhatIsLeftTheCapWhatWentOverItThePace() {
        assertEquals("48 hr, 55 min logged", HomeText.logged(176_100, strings, formatters))
        assertEquals("Updated 25 minutes ago", HomeText.updated(now.minusSeconds(1500), now, strings, formatters))
        assertEquals("Updated just now", HomeText.updated(now, now, strings, formatters))
        assertEquals("Not read from the intra yet.", HomeText.updated(null, now, strings, formatters))
        assertEquals("7 hr, 30 min to go", HomeText.remaining(27_000, strings, formatters))
        assertEquals("Reached", HomeText.reached(strings))
        assertEquals("Days count up to 12 hr each.", HomeText.capNote(12, strings, formatters))
        assertEquals("On 1 day, 1 hr, 25 min went over the cap and did not count.", HomeText.overCapNote(5100, 1, strings, formatters))
        assertEquals("On 2 days, 2 hr went over the cap and did not count.", HomeText.overCapNote(7200, 2, strings, formatters))
        assertEquals("15 days left · 2 hr, 10 min a day reaches 80 hr.", HomeText.paceNote(15, 7800, 80, strings, formatters))
        assertEquals("1 day left · 1 hr a day reaches 40 hr.", HomeText.paceNote(1, 3600, 40, strings, formatters))
        assertEquals("15 days left this month.", HomeText.daysLeftNote(15, strings))
        assertEquals("1 day left this month.", HomeText.daysLeftNote(1, strings))
    }

    private fun exam(from: Long, to: Long, location: String?): Exam = Exam(
        id = 1, name = "Exam Rank 02", beginAt = now.plusSeconds(from), endAt = now.plusSeconds(to), location = location, campusId = null,
        conflicts = emptyList(), openSlotWindows = emptyList(),
    )

    @Test
    fun anExamRowsSecondLineWhenWhereHowFarAwayWithoutAPlaceAndNowOnceBegun() {
        // Twenty-seven hours ahead is one whole day: the calendar's name for it, as on the Upcoming rows.
        val ahead = exam(27 * 3600, 30 * 3600, "Cluster 3")
        assertEquals("Thu, Oct 8, 3:00 – 6:00 PM · Cluster 3 · tomorrow", HomeText.examSubtitle(ahead, now, Zones.seoul, strings, formatters))
        val nowhere = exam(27 * 3600, 30 * 3600, null)
        assertEquals("Thu, Oct 8, 3:00 – 6:00 PM · tomorrow", HomeText.examSubtitle(nowhere, now, Zones.seoul, strings, formatters))
        assertEquals("an empty place is no place", "Thu, Oct 8, 3:00 – 6:00 PM · tomorrow", HomeText.examSubtitle(nowhere.copy(location = ""), now, Zones.seoul, strings, formatters))
        val underWay = exam(-1800, 7200, "Cluster 3")
        assertEquals("Wed, Oct 7, 11:30 AM – 2:00 PM · Cluster 3 · Now", HomeText.examSubtitle(underWay, now, Zones.seoul, strings, formatters))
        assertEquals("3 hr", HomeText.length(ahead, formatters))
        assertEquals("the display zone's", "Thu, Oct 8, 8:00 – 11:00 AM · Cluster 3 · tomorrow", HomeText.examSubtitle(ahead, now, Zones.paris, strings, formatters))
    }
}
