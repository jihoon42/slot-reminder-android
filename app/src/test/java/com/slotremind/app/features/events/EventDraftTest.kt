package com.slotremind.app.features.events

import com.slotremind.app.features.timetable.ColorChoice
import com.slotremind.app.features.timetable.FormIssue
import com.slotremind.app.model.PersonalEvent
import com.slotremind.app.model.PersonalEventInput
import com.slotremind.app.model.TimeRules
import com.slotremind.app.support.Zones
import com.slotremind.app.support.october
import com.slotremind.app.support.octoberDay
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * iOS `EventDraftTests`: the event editor's form logic (docs/app-ios.md §4, §5.4) as tables: a timed event's instants
 * in the device's zone, an all-day event's days as the server's midnights — in the server's zone, not the device's —
 * what the all-day switch keeps, and what is checked before a save. The draft is a value here: an edit gives a new one.
 */
class EventDraftTest {
    private fun event(
        title: String = "Dentist", starts: Instant, ends: Instant, allDay: Boolean = false,
        location: String? = null, memo: String? = null, color: String? = null,
    ) = PersonalEvent(id = 201, title = title, startsAt = starts, endsAt = ends, isAllDay = allDay, location = location, memo = memo, color = color)

    /** What the server checks of an all-day bound (iOS `FakeEventServer.isMidnight`). */
    private fun isMidnight(instant: Instant, zone: ZoneId): Boolean = TimeRules.startOfDay(instant, zone) == instant

    // The pickers (Android: a day and a time of day are picked one at a time — app-android.md §3.2)

    @Test
    fun theStartsDayOrTimeMovesTheWholeEvent() {
        val draft = EventDraft.newFrom(october(7, 10, 15), Zones.seoul)
        val nextDay = draft.settingStartDay(octoberDay(9), Zones.seoul)
        assertEquals(october(9, 10, 15), nextDay.start)
        assertEquals("the end follows", october(9, 11, 15), nextDay.end)
        val later = draft.settingStartMinute(23 * 60 + 30, Zones.seoul)
        assertEquals(october(7, 23, 30), later.start)
        assertEquals("past midnight", october(8, 0, 30), later.end)
        assertEquals("03:15 in Paris: the day and the time are the device's zone's", october(7, 23, 30, zone = Zones.paris), draft.settingStartMinute(23 * 60 + 30, Zones.paris).start)
    }

    @Test
    fun theEndsDayOrTimeMovesTheEndAloneAndNeverToWithinAMinuteOfTheStart() {
        val draft = EventDraft.newFrom(october(7, 10, 15), Zones.seoul)
        val longer = draft.settingEndMinute(13 * 60, Zones.seoul)
        assertEquals(october(7, 10, 15), longer.start)
        assertEquals(october(7, 13), longer.end)
        assertEquals(october(9, 11, 15), draft.settingEndDay(octoberDay(9), Zones.seoul).end)
        // What the iOS picker's lower bound does: a time at or before the start becomes the minute after it.
        assertEquals(october(7, 10, 16), draft.settingEndMinute(9 * 60, Zones.seoul).end)
        assertEquals(october(7, 10, 16), draft.settingEndMinute(10 * 60 + 15, Zones.seoul).end)
        assertEquals(october(7, 10, 16), draft.settingEndDay(octoberDay(5), Zones.seoul).end)
        assertTrue(draft.settingEndMinute(9 * 60, Zones.seoul).localErrors.time.isEmpty())
    }

    @Test
    fun anAllDayEventsLastDayIsNeverBeforeItsFirst() {
        val draft = EventDraft.newFrom(october(7, 10, 15), Zones.seoul).settingAllDay(true, Zones.seoul)
        assertEquals(octoberDay(9), draft.movingLastDay(octoberDay(9)).lastDay)
        assertEquals(octoberDay(7), draft.movingLastDay(octoberDay(5)).lastDay)
        val moved = draft.movingLastDay(octoberDay(9)).movingFirstDay(octoberDay(12))
        assertEquals(octoberDay(12), moved.lastDay)
    }

    // New and existing events

    @Test
    fun aNewEventRunsAnHourFromThePressedSpotOnThatDayWithTheDefaultOutline() {
        val draft = EventDraft.newFrom(october(7, 10, 15), Zones.seoul)
        assertTrue(draft.title.isEmpty() && draft.location.isEmpty() && draft.memo.isEmpty())
        assertFalse(draft.isAllDay)
        assertEquals(october(7, 10, 15), draft.start)
        assertEquals(october(7, 11, 15), draft.end)
        assertEquals(octoberDay(7), draft.firstDay)
        assertEquals(octoberDay(7), draft.lastDay)
        assertEquals(ColorChoice.Standard, draft.color)
        val input = draft.input(Zones.paris)
        assertEquals("instants, whatever zone", october(7, 10, 15), input.startsAt)
        assertEquals(october(7, 11, 15), input.endsAt)
        assertFalse(input.isAllDay)
        assertNull(input.color)
        assertNull(input.location)
        assertNull(input.memo)
        assertEquals(FormIssue.TitleMissing, draft.localErrors.title)
    }

    @Test
    fun anExistingTimedEventFillsTheFormAndGoesBackAsItCame() {
        val event = event(starts = october(6, 14, 30), ends = october(6, 16), location = "Clinic", memo = "Check-up", color = "#fbd5dc")
        val draft = EventDraft.of(event, Zones.seoul, Zones.paris)
        assertEquals("Dentist", draft.title)
        assertEquals("Clinic", draft.location)
        assertEquals("Check-up", draft.memo)
        assertEquals("the stored hex in lower case is still the rose palette entry", ColorChoice.PaletteEntry(0), draft.color)
        assertEquals(octoberDay(6), draft.firstDay)
        assertEquals(octoberDay(6), draft.lastDay)
        assertEquals(
            PersonalEventInput("Dentist", event.startsAt, event.endsAt, false, "Clinic", "Check-up", "#FBD5DC"),
            draft.input(Zones.paris),
        )
        assertFalse(draft.differs(EventDraft.of(event, Zones.seoul, Zones.paris)))
    }

    @Test
    fun anAllDayEventsDaysAreReadInTheServersZoneAndSentBackAsTheSameMidnights() {
        data class Case(val zone: ZoneId, val starts: Instant, val ends: Instant, val first: LocalDate, val last: LocalDate)
        val cases = listOf(
            Case(Zones.seoul, october(7), october(8), octoberDay(7), octoberDay(7)),
            // The device is in Seoul, the server in Paris: the days are the server's.
            Case(Zones.paris, october(7, zone = Zones.paris), october(8, zone = Zones.paris), octoberDay(7), octoberDay(7)),
            Case(Zones.seoul, october(9), october(11), octoberDay(9), octoberDay(10)),
            // The Sunday the clocks go back in Paris: 25 hours, one day.
            Case(Zones.paris, october(25, zone = Zones.paris), october(26, zone = Zones.paris), octoberDay(25), octoberDay(25)),
        )
        for (case in cases) {
            val event = event("Hackathon", case.starts, case.ends, allDay = true)
            val draft = EventDraft.of(event, Zones.seoul, case.zone)
            assertTrue("$case", draft.isAllDay)
            assertEquals("$case", case.first, draft.firstDay)
            assertEquals("$case", case.last, draft.lastDay)
            val input = draft.input(case.zone)
            assertTrue("$case", input.isAllDay)
            assertEquals("$case", case.starts, input.startsAt)
            assertEquals("$case", case.ends, input.endsAt)
            // Should it become a timed event: 09:00 on the first day to 10:00 on the last, on this device.
            assertEquals("$case", TimeRules.instantAt(case.first, 540, Zones.seoul), draft.start)
            assertEquals("$case", TimeRules.instantAt(case.last, 600, Zones.seoul), draft.end)
        }
    }

    // All-day bounds

    @Test
    fun anAllDayEventIsSentAsTheMidnightsOfItsFirstDayAndTheDayAfterItsLastInTheServersZone() {
        data class Case(val zone: ZoneId, val first: LocalDate, val last: LocalDate, val starts: Instant, val ends: Instant)
        val cases = listOf(
            Case(Zones.seoul, octoberDay(7), octoberDay(7), october(7), october(8)),
            Case(Zones.paris, octoberDay(7), octoberDay(7), october(7, zone = Zones.paris), october(8, zone = Zones.paris)),
            Case(Zones.seoul, octoberDay(9), octoberDay(10), october(9), october(11)),
            Case(Zones.paris, octoberDay(25), octoberDay(25), october(25, zone = Zones.paris), october(26, zone = Zones.paris)),
            Case(Zones.paris, octoberDay(24), octoberDay(26), october(24, zone = Zones.paris), october(27, zone = Zones.paris)),
        )
        for (case in cases) {
            val draft = EventDraft.newFrom(october(7, 10), Zones.seoul).copy(title = "Hackathon", isAllDay = true, firstDay = case.first, lastDay = case.last)
            val input = draft.input(case.zone)
            assertTrue("$case", input.isAllDay)
            assertEquals("$case", case.starts, input.startsAt)
            assertEquals("$case", case.ends, input.endsAt)
            assertTrue("$case", isMidnight(input.startsAt, case.zone))
            assertTrue("$case", isMidnight(input.endsAt, case.zone))
        }
    }

    @Test
    fun theDevicesZoneHasNoSayInAnAllDayEventSeoulsMidnightIsNotPariss() {
        val draft = EventDraft.newFrom(october(7, 10), Zones.seoul).copy(isAllDay = true)
        val seoul = draft.input(Zones.seoul)
        val paris = draft.input(Zones.paris)
        assertEquals(october(7), seoul.startsAt)
        assertEquals(october(7, zone = Zones.paris), paris.startsAt)
        assertEquals(Duration.ofHours(7), Duration.between(seoul.startsAt, paris.startsAt))
        assertFalse(isMidnight(seoul.startsAt, Zones.paris))
    }

    @Test
    fun the25HourDayIsOneAllDayEventOf25Hours() {
        val draft = EventDraft.newFrom(october(25, 10, zone = Zones.paris), Zones.paris).settingAllDay(true, Zones.paris)
        val input = draft.input(Zones.paris)
        assertEquals(Duration.ofHours(25), Duration.between(input.startsAt, input.endsAt))
    }

    // The switch

    @Test
    fun turningAllDayOnAndOffKeepsTheDayAndTheTimes() {
        val original = EventDraft.newFrom(october(7, 10), Zones.seoul)
        var draft = original.settingAllDay(true, Zones.seoul)
        assertTrue(draft.isAllDay)
        assertEquals(octoberDay(7), draft.firstDay)
        assertEquals(octoberDay(7), draft.lastDay)
        assertTrue(draft.differs(original))
        draft = draft.settingAllDay(false, Zones.seoul)
        assertEquals(october(7, 10), draft.start)
        assertEquals(october(7, 11), draft.end)
        assertFalse(draft.differs(original))
        assertEquals("turning it off again changes nothing", original, draft.settingAllDay(false, Zones.seoul))
    }

    @Test
    fun theLastDayOfATimedEventIsTheDayOfItsLastMoment() {
        val cases = listOf(
            october(7, 11) to octoberDay(7),
            october(8) to octoberDay(7), // an end at midnight is still the day before
            october(8, 0, 0, 1) to octoberDay(8),
            october(8, 0, 30) to octoberDay(8),
            october(6, 9) to octoberDay(7), // before the first day: never earlier than it
        )
        for ((end, expected) in cases) {
            assertEquals("$end", expected, EventDraft.lastDay(end, octoberDay(7), Zones.seoul))
        }
    }

    @Test
    fun anEventAcrossMidnightIsTwoDaysAllDayAndComesBackAcrossMidnight() {
        var draft = EventDraft.newFrom(october(7, 23, 30), Zones.seoul)
        assertEquals(october(8, 0, 30), draft.end)
        assertEquals(octoberDay(8), draft.lastDay)
        draft = draft.settingAllDay(true, Zones.seoul)
        assertEquals(octoberDay(7), draft.firstDay)
        assertEquals(octoberDay(8), draft.lastDay)
        draft = draft.settingAllDay(false, Zones.seoul)
        assertEquals(october(7, 23, 30), draft.start)
        assertEquals(october(8, 0, 30), draft.end)
    }

    @Test
    fun anAllDayEventTurnedIntoATimedOneRuns0900OnItsFirstDayTo1000OnItsLast() {
        val event = event("Hackathon", october(9), october(11), allDay = true)
        val draft = EventDraft.of(event, Zones.seoul, Zones.seoul).settingAllDay(false, Zones.seoul)
        assertEquals(october(9, 9), draft.start)
        assertEquals(october(10, 10), draft.end)
        assertTrue(draft.differs(EventDraft.of(event, Zones.seoul, Zones.seoul)))
    }

    @Test
    fun daysBroughtTogetherWhileAllDayLeaveAnEndAnHourAfterTheStartWhenTheTimesComeBack() {
        var draft = EventDraft.newFrom(october(7, 10), Zones.seoul).copy(end = october(8, 9)).settingAllDay(true, Zones.seoul)
        assertEquals(octoberDay(8), draft.lastDay)
        draft = draft.copy(lastDay = octoberDay(7)).settingAllDay(false, Zones.seoul)
        assertEquals(october(7, 10), draft.start)
        assertEquals(october(7, 11), draft.end)
    }

    @Test
    fun theLastDayFollowsAFirstDayMovedPastItMovingTheStartKeepsTheLength() {
        var draft = EventDraft.newFrom(october(7, 10), Zones.seoul).copy(isAllDay = true).movingFirstDay(octoberDay(9))
        assertEquals(octoberDay(9), draft.firstDay)
        assertEquals(octoberDay(9), draft.lastDay)
        draft = draft.movingFirstDay(octoberDay(3))
        assertEquals("a first day moved back leaves the last day", octoberDay(9), draft.lastDay)

        draft = draft.copy(end = october(7, 12, 30)).movingStart(october(9, 8))
        assertEquals(october(9, 8), draft.start)
        assertEquals(october(9, 10, 30), draft.end)
    }

    @Test
    fun whatWasOpenedIsNotAChangeOnlyTheBoundsInUseCount() {
        val original = EventDraft.newFrom(october(7, 10), Zones.seoul)
        var draft = original.copy(firstDay = octoberDay(20))
        assertFalse("hidden while the event is timed", draft.differs(original))
        draft = draft.copy(end = october(7, 12))
        assertTrue(draft.differs(original))
        draft = original.copy(isAllDay = true, start = october(9, 10))
        val other = original.copy(isAllDay = true)
        assertFalse("hidden while the event is all-day", draft.differs(other))
        assertTrue(draft.copy(memo = "x").differs(other))
    }

    // Checked before sending

    @Test
    fun theTitleIsRequiredAndBoundedTheBoundCountedInUnicodeScalarsOfTheTrimmedText() {
        val latin200 = "a".repeat(200)
        val hangul200 = "한".repeat(200)
        val flags100 = "🇰🇷".repeat(100)
        val cases: List<Pair<String, FormIssue?>> = listOf(
            "" to FormIssue.TitleMissing, "   \n" to FormIssue.TitleMissing, latin200 to null, " $latin200 " to null,
            "${latin200}a" to FormIssue.TitleTooLong, hangul200 to null, "${hangul200}한" to FormIssue.TitleTooLong,
            flags100 to null, "${flags100}🇰🇷" to FormIssue.TitleTooLong,
        )
        for ((title, expected) in cases) {
            assertEquals("'${title.take(12)}…' (${title.length})", expected, EventDraft.newFrom(october(7, 10), Zones.seoul).copy(title = title).localErrors.title)
        }
    }

    @Test
    fun notesAndTheLocationAreBoundedTheSameWay() {
        var draft = EventDraft.newFrom(october(7, 10), Zones.seoul).copy(title = "x", memo = "메".repeat(2000), location = "장".repeat(200))
        assertTrue(draft.localErrors.isEmpty)
        draft = draft.copy(memo = draft.memo + "모", location = draft.location + "소")
        val errors = draft.localErrors
        assertEquals(FormIssue.MemoTooLong, errors.memo)
        assertEquals(FormIssue.LocationTooLong, errors.location)
    }

    @Test
    fun aTimedEventEndsAfterItStartsToTheMinute() {
        val cases = listOf(
            Triple(october(7, 10), october(7, 11), emptyList()),
            Triple(october(7, 10), october(8, 10), emptyList()),
            Triple(october(7, 10), october(7, 10), listOf(FormIssue.EndNotAfterStart)),
            Triple(october(7, 10), october(7, 9), listOf(FormIssue.EndNotAfterStart)),
            Triple(october(7, 10, 0, 30), october(7, 10, 0, 45), listOf(FormIssue.EndNotAfterStart)), // the same minute
            Triple(october(7, 10, 0, 30), october(7, 11), emptyList()),
        )
        for ((start, end, issues) in cases) {
            val draft = EventDraft.newFrom(start, Zones.seoul).copy(title = "x", end = end)
            assertEquals("$start – $end", issues, draft.localErrors.time)
        }
    }

    @Test
    fun anAllDayEventsLastDayIsNotBeforeItsFirst() {
        var draft = EventDraft.newFrom(october(7, 10), Zones.seoul).copy(title = "x", isAllDay = true, lastDay = octoberDay(7))
        assertTrue(draft.localErrors.isEmpty)
        draft = draft.copy(lastDay = octoberDay(6))
        assertEquals(listOf(FormIssue.PeriodReversed), draft.localErrors.time)
        assertEquals(EventFormErrors.Place.TIME, draft.localErrors.firstPlace)
    }

    @Test
    fun theInputIsTrimmedAsTheServerTrimsEmptyTextsAreLeftOutAndSecondsAreDropped() {
        val draft = EventDraft.newFrom(october(7, 10, 0, 20), Zones.seoul).copy(
            title = "　 Board games \n", location = " \t", memo = " Bring dice ", color = ColorChoice.PaletteEntry(7),
        )
        val input = draft.input(Zones.seoul)
        assertEquals("Board games", input.title)
        assertNull(input.location)
        assertEquals("Bring dice", input.memo)
        assertEquals("#F4D2EE", input.color)
        assertEquals(october(7, 10), input.startsAt)
        assertEquals(october(7, 11), input.endsAt)
        assertEquals(october(7, 10, 59), EventDraft.toTheMinute(october(7, 10, 59, 59)))
    }

    @Test
    fun aColourOutsideThePaletteIsKeptAndSentBackAsItCame() {
        val event = event(starts = october(7, 10), ends = october(7, 11), color = "#123456")
        val draft = EventDraft.of(event, Zones.seoul, Zones.seoul)
        assertEquals(ColorChoice.Other("#123456"), draft.color)
        assertEquals("#123456", draft.input(Zones.seoul).color)
    }
}
