package com.slotremind.app.features.detail

import com.slotremind.app.model.AgendaItem
import com.slotremind.app.model.Evaluation
import com.slotremind.app.model.PersonalEvent
import com.slotremind.app.model.SlotWindow
import com.slotremind.app.support.EnUsLocale
import com.slotremind.app.support.JvmFormatters
import com.slotremind.app.support.XmlStrings
import com.slotremind.app.support.Zones
import com.slotremind.app.support.october
import java.time.Duration
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * iOS `DetailTextTests`: the detail sheet's words (docs/app-ios.md §4). English, compared exactly, with the test
 * formatters standing in for ICU; the iOS French containment check is ICU's and is not ported (README).
 */
class DetailTextTest {
    @get:Rule
    val locale = EnUsLocale()

    private val strings = XmlStrings.en
    private val formatters = JvmFormatters.en

    private fun window(start: Instant, end: Instant, chunks: Int): AgendaItem = SlotWindow(start, end, chunks, emptyList())

    private fun event(start: Instant, end: Instant, allDay: Boolean = false): AgendaItem =
        PersonalEvent(1, "Hackathon", start, end, allDay, null, null, null)

    @Test
    fun anItemIsDatedWithItsWeekdayItsDayAndItsTimesInTheDisplayZone() {
        val window = window(october(5, 16), october(5, 16, 30), 2)
        assertEquals("Mon, Oct 5, 4:00 – 4:30 PM", DetailText.timeRange(window, Zones.seoul, formatters))
        assertEquals("Mon, Oct 5, 9:00 – 9:30 AM", DetailText.timeRange(window, Zones.paris, formatters))
    }

    @Test
    fun anItemThatRunsPastMidnightNamesBothDays() {
        val night = event(october(8, 23), october(9, 0, 30))
        val text = DetailText.timeRange(night, Zones.seoul, formatters)
        assertTrue(text, text.startsWith("Thu, Oct 8"))
        assertTrue(text, "11:00 PM" in text && "Fri, Oct 9" in text && text.endsWith("12:30 AM"))
    }

    @Test
    fun anAllDayEventIsDatedWithItsDaysAndNoTimes() {
        val oneDay = event(october(9), october(10), allDay = true)
        assertEquals("Fri, Oct 9", DetailText.timeRange(oneDay, Zones.seoul, formatters))
        val twoDays = event(october(9), october(11), allDay = true)
        assertEquals("Fri, Oct 9 – Sat, Oct 10", DetailText.timeRange(twoDays, Zones.seoul, formatters))
    }

    @Test
    fun aConflictIsDatedLikeAnItemWithTheDayItIsOn() {
        assertEquals("Mon, Oct 5, 3:30 – 5:00 PM", DetailText.timeRange(october(5, 15, 30), october(5, 17), Zones.seoul, formatters))
    }

    @Test
    fun theLengthIsInHoursAndMinutes() {
        val cases = listOf(15 to "15 min", 30 to "30 min", 45 to "45 min", 60 to "1 hr", 90 to "1 hr, 30 min")
        for ((minutes, expected) in cases) {
            val start = october(5, 16)
            val window = window(start, start.plusSeconds(minutes * 60L), minutes / 15)
            assertEquals("$minutes min", expected, DetailText.length(window, formatters))
        }
    }

    @Test
    fun anAllDayEventLastsWholeDaysAlsoOnThe25HourDayThatEndsSummerTime() {
        val twoDays = event(october(9), october(11), allDay = true)
        assertEquals("2 days", DetailText.length(twoDays, formatters))
        val longSunday = event(october(25, zone = Zones.paris), october(26, zone = Zones.paris), allDay = true)
        assertEquals(Duration.ofHours(25), Duration.between(longSunday.startsAt, longSunday.endsAt))
        assertEquals("1 day", DetailText.length(longSunday, formatters))
    }

    @Test
    fun aSlotWindowIsCountedInIts15MinuteSlots() {
        assertEquals("1 × 15 min", DetailText.chunks(1, strings, formatters))
        assertEquals("4 × 15 min", DetailText.chunks(4, strings, formatters))
    }

    @Test
    fun anEvaluationsStatusHasAName() {
        assertEquals("Scheduled", DetailText.statusName(Evaluation.Status.SCHEDULED, strings))
        assertEquals("Completed", DetailText.statusName(Evaluation.Status.COMPLETED, strings))
        assertEquals("Cancelled", DetailText.statusName(Evaluation.Status.CANCELLED, strings))
    }
}
