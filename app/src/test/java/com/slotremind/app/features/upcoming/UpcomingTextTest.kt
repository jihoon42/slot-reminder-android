package com.slotremind.app.features.upcoming

import com.slotremind.app.model.AgendaItem
import com.slotremind.app.model.ClassOccurrence
import com.slotremind.app.model.Evaluation
import com.slotremind.app.model.PersonalEvent
import com.slotremind.app.model.SlotWindow
import com.slotremind.app.support.EnUsLocale
import com.slotremind.app.support.JvmFormatters
import com.slotremind.app.support.XmlStrings
import com.slotremind.app.support.Zones
import com.slotremind.app.support.october
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

/**
 * The Upcoming list's words (docs/app-ios.md §4). iOS writes them inside `UpcomingView` and has no test for them;
 * here they are a pure function, in English with the test formatters. Now is Wednesday 2026-10-07 12:00 KST.
 */
class UpcomingTextTest {
    @get:Rule
    val locale = EnUsLocale()

    private val strings = XmlStrings.en
    private val formatters = JvmFormatters.en
    private val now = october(7, 12)

    private fun evaluation(start: Instant, role: Evaluation.Role): AgendaItem = Evaluation(
        id = 1, role = role, status = Evaluation.Status.SCHEDULED, beginAt = start, endAt = start.plusSeconds(1_800),
        durationSeconds = 1_800, team = Evaluation.Team(1), correctedLogins = emptyList(), conflicts = emptyList(),
    )

    private fun window(start: Instant, minutes: Long): AgendaItem =
        SlotWindow(start, start.plusSeconds(minutes * 60), (minutes / 15).toInt(), emptyList())

    private fun event(start: Instant, end: Instant, allDay: Boolean = false, location: String? = null): AgendaItem =
        PersonalEvent(1, "Dentist", start, end, allDay, location, null, null)

    private fun subtitle(item: AgendaItem, now: Instant = this.now): String =
        UpcomingText.subtitle(item, now, Zones.seoul, strings, formatters)

    @Test
    fun aDayIsTodayTomorrowOrItsWeekdayAndDate() {
        fun header(day: Int) = UpcomingText.dayHeader(october(day), now, Zones.seoul, strings, formatters)
        assertEquals("Today", header(7))
        assertEquals("Tomorrow", header(8))
        assertEquals("Friday, Oct 9", header(9))
        assertEquals("Wednesday, Oct 14", header(14))
        // The same days seen from Paris, where it is still 05:00 on the 7th: local midnights of that zone.
        val parisToday = october(7, zone = Zones.paris)
        assertEquals("Today", UpcomingText.dayHeader(parisToday, now, Zones.paris, strings, formatters))
        assertEquals("Tomorrow", UpcomingText.dayHeader(october(8, zone = Zones.paris), now, Zones.paris, strings, formatters))
    }

    @Test
    fun theLineIsTheTimeRangeTheDetailOfTheKindAndTheTimeLeft() {
        assertEquals("4:00 – 4:30 PM · Evaluator · in 4 hours", subtitle(evaluation(october(7, 16), Evaluation.Role.CORRECTOR)))
        assertEquals("9:30 – 10:00 AM · Being evaluated · tomorrow", subtitle(evaluation(october(9, 9, 30), Evaluation.Role.CORRECTED)))
        assertEquals("2:00 – 3:30 PM · 1 hr, 30 min · in 2 hours", subtitle(window(october(7, 14), 90)))
        assertEquals("11:45 AM – 12:00 PM · 15 min · next week", subtitle(window(october(15, 11, 45), 15)))
        assertEquals("6:00 – 7:00 PM · Gangnam · in 6 hours", subtitle(event(october(7, 18), october(7, 19), location = "Gangnam")))
    }

    @Test
    fun anItemWithoutADetailHasTwoParts() {
        assertEquals("6:00 – 7:00 PM · in 6 hours", subtitle(event(october(7, 18), october(7, 19))))
        assertEquals("an empty place is no place", "6:00 – 7:00 PM · in 6 hours", subtitle(event(october(7, 18), october(7, 19), location = "")))
        assertNull(UpcomingText.kindDetail(event(october(7, 18), october(7, 19)), strings, formatters))
    }

    @Test
    fun anAllDayEventSaysAllDayInsteadOfItsTimes() {
        assertEquals("All day · in 2 days", subtitle(event(october(10), october(11), allDay = true)))
        assertEquals("All day · Jeju · Now", subtitle(event(october(7), october(9), allDay = true, location = "Jeju")))
    }

    @Test
    fun anItemThatHasStartedIsNowUntilItIsOver() {
        val underWay = evaluation(october(7, 11, 45), Evaluation.Role.CORRECTOR)
        assertEquals("11:45 AM – 12:15 PM · Evaluator · Now", subtitle(underWay))
        assertEquals("starting this minute", "12:00 – 12:30 PM · Evaluator · Now", subtitle(evaluation(now, Evaluation.Role.CORRECTOR)))
        assertEquals("12:01 – 12:31 PM · Evaluator · in 1 minute", subtitle(evaluation(now.plusSeconds(60), Evaluation.Role.CORRECTOR)))
    }

    @Test
    fun theTimesAreTheDisplayZones() {
        val item = evaluation(october(7, 16), Evaluation.Role.CORRECTOR)
        assertEquals("9:00 – 9:30 AM · Evaluator · in 4 hours", UpcomingText.subtitle(item, now, Zones.paris, strings, formatters))
        assertEquals("16:00 – 16:30 · Evaluator · in 4 hours", UpcomingText.subtitle(item, now, Zones.seoul, strings, JvmFormatters.en24))
    }

    @Test
    fun aClassWouldSayItsPlace() {
        val lesson = ClassOccurrence(itemId = 1, timetableId = 1, title = "C", location = "E1", startsAt = october(7, 13), endsAt = october(7, 14))
        assertEquals("E1", UpcomingText.kindDetail(lesson, strings, formatters))
    }
}
