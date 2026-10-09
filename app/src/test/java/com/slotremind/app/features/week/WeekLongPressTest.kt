package com.slotremind.app.features.week

import com.slotremind.app.model.CellTime
import com.slotremind.app.model.TimeRules
import com.slotremind.app.model.Timetable
import com.slotremind.app.support.Zones
import com.slotremind.app.support.at
import com.slotremind.app.support.instant
import com.slotremind.app.support.october
import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * iOS `WeekLongPressTests`: a long press on the grid (docs/app-ios.md §4): the instant and the class cell a pressed
 * spot stands for, and which timetables the menu offers for that day.
 */
class WeekLongPressTest {
    /** Monday 2026-10-05 in Seoul. */
    private val layout = WeekLayout(emptyList(), october(5), Zones.seoul)

    @Test
    fun aSlotBeginsAtItsMinuteOfItsDayInTheLayoutsZone() {
        val cases = listOf(
            Triple(6, 795, october(11, 13, 15)),
            Triple(0, 0, october(5)),
            Triple(3, 1439, october(8, 23, 59)),
            Triple(9, 60, october(11, 1)), // a day past Sunday is Sunday
        )
        for ((day, minute, expected) in cases) {
            assertEquals("day $day, minute $minute", expected, GridSlot(day, minute).start(layout))
        }
    }

    @Test
    fun onThe25HourDayTheSlotKeepsItsWallClockTime() {
        val layout = WeekLayout(emptyList(), at(2026, 10, 19, zone = Zones.paris), Zones.paris)
        val late = GridSlot(dayIndex = 6, minute = 600).start(layout)
        assertEquals("10:00 on Sunday 25 October", 600, TimeRules.wallClockMinutes(late, Zones.paris))
        assertEquals("eleven hours after midnight", 11 * 3600L, late.epochSecond - layout.days[6].start.epochSecond)
        val repeated = GridSlot(dayIndex = 6, minute = 150).start(layout)
        assertEquals("02:30, one of the two", 150, TimeRules.wallClockMinutes(repeated, Zones.paris))
    }

    @Test
    fun aNewClassFromASlotTakesItsDayAndAnHourAndAHalfCutAtMidnight() {
        val cases = listOf(
            Triple(6, 795, CellTime(weekday = 7, startMinute = 795, endMinute = 885)),
            Triple(0, 1400, CellTime(weekday = 1, startMinute = 1400, endMinute = 1440)),
            Triple(2, 0, CellTime(weekday = 3, startMinute = 0, endMinute = 90)),
        )
        for ((day, minute, cell) in cases) {
            assertEquals("day $day, minute $minute", cell, GridSlot(day, minute).classCell)
        }
    }

    private fun set(id: Long, name: String, from: LocalDate, to: LocalDate) =
        Timetable(id, name, from, to, emptyList(), Instant.EPOCH, Instant.EPOCH)

    private val sets = listOf(
        set(1, "Fall", LocalDate.of(2026, 9, 1), LocalDate.of(2026, 12, 31)),
        set(2, "One day", LocalDate.of(2026, 10, 7), LocalDate.of(2026, 10, 7)),
        set(3, "Winter", LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30)),
    )

    @Test
    fun theMenuOffersTheTimetablesWhosePeriodIncludesThePressedDayBothEndsIncludedInListOrder() {
        val cases = listOf(
            LocalDate.of(2026, 10, 7) to listOf(1L, 2L),
            LocalDate.of(2026, 10, 8) to listOf(1L),
            LocalDate.of(2026, 11, 1) to listOf(1L, 3L),
            LocalDate.of(2026, 12, 31) to listOf(1L),
            LocalDate.of(2027, 1, 1) to emptyList(),
            LocalDate.of(2026, 8, 31) to emptyList(),
        )
        for ((day, ids) in cases) {
            assertEquals("$day", ids, LongPressMenu.timetables(day, sets).map { it.id })
            assertTrue("$day", LongPressMenu.timetables(day, emptyList()).isEmpty())
        }
        assertEquals(instant("2026-10-04T15:00:00Z"), layout.days[0].start)
    }
}
