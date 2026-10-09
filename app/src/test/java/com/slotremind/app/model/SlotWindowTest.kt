package com.slotremind.app.model

import com.slotremind.app.support.Zones
import com.slotremind.app.support.october
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * iOS `SlotWindowTests`: what is left of an open slot window at a moment (docs/app-ios.md §4): the cut is the quarter
 * hour at or after now on the wall clock, the window keeps what follows it, and the quarter-hour grid holds in the
 * zones that matter — Asia/Seoul, Europe/Paris on the day its clocks go back, Asia/Kathmandu at +05:45.
 */
class SlotWindowTest {
    private fun conflict(title: String, from: Instant, to: Instant) =
        ConflictRef(kind = ConflictRef.Kind.EVENT, id = null, title = title, startsAt = from, endsAt = to)

    /** Wednesday 10:00–11:00 KST, four chunks, an event over each half. */
    private val window = SlotWindow(
        beginAt = october(7, 10, 0), endAt = october(7, 11, 0), chunkCount = 4,
        conflicts = listOf(
            conflict("first half", october(7, 9, 30), october(7, 10, 30)),
            conflict("second half", october(7, 10, 30), october(7, 11, 30)),
        ),
    )

    @Test
    fun theCutIsTheQuarterHourAtOrAfterNow() {
        data class Case(val hour: Int, val minute: Int, val second: Int, val cutHour: Int, val cutMinute: Int)
        val cases = listOf(
            Case(10, 0, 0, 10, 0), // on the quarter hour: itself
            Case(10, 0, 1, 10, 15), // a second past it: the next one
            Case(10, 7, 0, 10, 15),
            Case(10, 14, 59, 10, 15),
            Case(10, 15, 0, 10, 15),
            Case(10, 59, 30, 11, 0),
            Case(23, 50, 0, 24, 0), // into the next day
        )
        for (case in cases) {
            val now = october(7, case.hour, case.minute, case.second)
            assertEquals("$case", october(7, 0).plusSeconds(case.cutHour * 3600L + case.cutMinute * 60L), TimeRules.quarterHourCeiling(now, Zones.seoul))
        }
    }

    @Test
    fun aFractionOfASecondPastTheQuarterHourIsTheNextOneToo() {
        val now = october(7, 10, 0).plusMillis(250)
        assertEquals(october(7, 10, 15), TimeRules.quarterHourCeiling(now, Zones.seoul))
    }

    @Test
    fun aWindowKeepsTheChunksFromTheCutOnAndTheConflictsThatEndAfterIt() {
        data class Case(val hour: Int, val minute: Int, val second: Int, val startMinute: Int?, val chunks: Int, val conflicts: List<String>)
        val cases = listOf(
            Case(9, 0, 0, 0, 4, listOf("first half", "second half")), // in the future: as it is
            Case(9, 50, 0, 0, 4, listOf("first half", "second half")), // the cut is 10:00, the window's own start
            Case(10, 0, 0, 0, 4, listOf("first half", "second half")), // exactly on the start
            Case(10, 0, 1, 15, 3, listOf("first half", "second half")), // a second in: the first chunk has begun
            Case(10, 7, 0, 15, 3, listOf("first half", "second half")),
            Case(10, 15, 0, 15, 3, listOf("first half", "second half")),
            Case(10, 31, 0, 45, 1, listOf("second half")), // the first half's event ended by the cut
            Case(10, 45, 0, 45, 1, listOf("second half")),
            Case(10, 45, 1, null, 0, emptyList()), // the cut is 11:00: nothing left
            Case(10, 59, 0, null, 0, emptyList()),
            Case(11, 0, 0, null, 0, emptyList()), // exactly on the end
            Case(12, 0, 0, null, 0, emptyList()), // long over
        )
        for (case in cases) {
            val remaining = window.remaining(october(7, case.hour, case.minute, case.second), Zones.seoul)
            if (case.startMinute == null) {
                assertNull("$case", remaining)
                continue
            }
            assertNotNull("$case", remaining)
            assertEquals("$case", october(7, 10, case.startMinute), remaining!!.beginAt)
            assertEquals("$case", window.endAt, remaining.endAt)
            assertEquals("$case", case.chunks, remaining.chunkCount)
            assertEquals("$case", case.conflicts, remaining.conflicts.map { it.title })
        }
    }

    @Test
    fun aWindowInTheFutureIsTheSameWindow() {
        assertEquals(window, window.remaining(october(6, 10, 7), Zones.seoul))
        assertEquals(window, window.remaining(october(7, 9, 59, 59), Zones.seoul))
    }

    @Test
    fun amongAgendaItemsOnlySlotWindowsAreCut() {
        val now = october(7, 10, 7)
        val pastWindow = SlotWindow(october(5, 10, 0), october(5, 11, 0), chunkCount = 4, conflicts = emptyList())
        val underWay = window
        val future = SlotWindow(october(9, 10, 0), october(9, 11, 0), chunkCount = 4, conflicts = emptyList())
        val pastEvaluation = Evaluation(
            id = 1, role = Evaluation.Role.CORRECTOR, status = Evaluation.Status.COMPLETED, beginAt = october(5, 9, 0),
            endAt = october(5, 9, 30), durationSeconds = 1800, project = null, team = Evaluation.Team(1, null),
            correctorLogin = null, correctedLogins = emptyList(), finalMark = 100, flagName = null, filledAt = null,
            cancelledAt = null, conflicts = emptyList(),
        )
        val pastClass = ClassOccurrence(itemId = 2, timetableId = 1, title = "OS", color = null, location = null, startsAt = october(6, 9, 0), endsAt = october(6, 10, 0))
        val pastEvent = PersonalEvent(id = 3, title = "Dentist", startsAt = october(6, 9, 0), endsAt = october(6, 10, 0), isAllDay = false, location = null, memo = null, color = null)
        val remaining = AgendaItem.remaining(listOf(pastWindow, pastEvaluation, underWay, pastClass, future, pastEvent), now, Zones.seoul)
        assertEquals(
            "the order is kept, the past window is gone, the one under way starts at the cut",
            listOf(pastEvaluation.key, "slot_window:${october(7, 10, 15).epochSecond}", pastClass.key, future.key, pastEvent.key),
            remaining.map { it.key },
        )
        assertEquals(october(7, 10, 15), remaining[1].startsAt)
        assertEquals(window.endAt, remaining[1].endsAt)
    }

    /**
     * A window of four chunks from 10:00 on the wall clock of each zone, cut at 10:07: the cut is 10:15 there, a whole
     * chunk after the start. Kathmandu is 5 h 45 min ahead of UTC, so its quarter hours are not UTC's.
     */
    @Test
    fun theCutLandsOnTheWindowsChunkGridInEveryZone() {
        for (zone: ZoneId in listOf(Zones.seoul, Zones.kathmandu, Zones.paris)) {
            val window = SlotWindow(october(7, 10, 0, zone = zone), october(7, 11, 0, zone = zone), chunkCount = 4, conflicts = emptyList())
            val remaining = window.remaining(october(7, 10, 7, zone = zone), zone)
            assertNotNull("$zone", remaining)
            assertEquals("$zone", october(7, 10, 15, zone = zone), remaining!!.beginAt)
            assertEquals("$zone", 900L, remaining.beginAt.epochSecond - window.beginAt.epochSecond)
            assertEquals("$zone", 3, remaining.chunkCount)
            assertEquals("$zone", 615, TimeRules.wallClockMinutes(remaining.beginAt, zone))
        }
    }

    /**
     * Paris, Sunday 2026-10-25: at 03:00 CEST the clocks go back to 02:00 CET, so 02:xx passes twice. A window from
     * 01:30 CEST through the repeated hour to 02:30 CET (three real hours, twelve chunks) is cut on the quarter hour
     * either time 02:07 comes round.
     */
    @Test
    fun acrossTheAutumnClockChangeTheCutStaysOnTheChunkGrid() {
        // 2026-10-24T23:30:00Z is 01:30 CEST; 2026-10-25T02:30:00Z is 03:30 CET.
        val begin = Instant.ofEpochSecond(1_792_884_600)
        val window = SlotWindow(begin, begin.plusSeconds(3 * 3600), chunkCount = 12, conflicts = emptyList())
        // 02:07 CEST, the first pass: 00:07Z.
        val first = window.remaining(begin.plusSeconds(37 * 60), Zones.paris)!!
        assertEquals(begin.plusSeconds(45 * 60), first.beginAt)
        assertEquals(9, first.chunkCount)
        assertEquals("02:15, the first time", 135, TimeRules.wallClockMinutes(first.beginAt, Zones.paris))
        // 02:07 CET, the second pass: 01:07Z, an hour later.
        val second = window.remaining(begin.plusSeconds(97 * 60), Zones.paris)!!
        assertEquals(begin.plusSeconds(105 * 60), second.beginAt)
        assertEquals(5, second.chunkCount)
        assertEquals("02:15, the second time", 135, TimeRules.wallClockMinutes(second.beginAt, Zones.paris))
        assertEquals(3600L, second.beginAt.epochSecond - first.beginAt.epochSecond)
    }
}
