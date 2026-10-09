package com.slotremind.app.model

import com.slotremind.app.support.Zones
import com.slotremind.app.support.instant
import java.time.Duration
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * iOS `TimeRulesTests`: week boundaries (docs/app-ios.md §5.4): Monday 00:00 in the display zone, in a zone without
 * DST (Asia/Seoul) and in one with it (Europe/Paris, whose summer time ends on Sunday 2026-10-25).
 */
class TimeRulesTest {
    @Test
    fun theWeekStartsOnTheMonday0000OfTheDisplayZone() {
        val cases = listOf(
            // Wednesday noon in Seoul → Monday 2026-10-05 00:00 KST
            Triple("2026-10-07T03:00:00Z", "Asia/Seoul", "2026-10-04T15:00:00Z"),
            // Monday 00:00 KST exactly is its own week start
            Triple("2026-10-04T15:00:00Z", "Asia/Seoul", "2026-10-04T15:00:00Z"),
            // One second before Monday 00:00 KST still belongs to the previous week
            Triple("2026-10-04T14:59:59Z", "Asia/Seoul", "2026-09-27T15:00:00Z"),
            // Sunday 23:59 KST
            Triple("2026-10-11T14:59:00Z", "Asia/Seoul", "2026-10-04T15:00:00Z"),
            // Same instant, different zone: Wednesday 05:00 CEST → Monday 2026-10-05 00:00 CEST
            Triple("2026-10-07T03:00:00Z", "Europe/Paris", "2026-10-04T22:00:00Z"),
            // The DST week: Monday 2026-10-19 00:00 CEST = 22:00Z the day before
            Triple("2026-10-25T12:00:00Z", "Europe/Paris", "2026-10-18T22:00:00Z"),
            // After the transition, Monday 2026-10-26 00:00 CET = 23:00Z the day before
            Triple("2026-10-28T12:00:00Z", "Europe/Paris", "2026-10-25T23:00:00Z"),
        )
        for ((now, zone, expected) in cases) {
            assertEquals("$now in $zone", instant(expected), TimeRules.weekStart(instant(now), ZoneId.of(zone)))
        }
    }

    @Test
    fun aWeekIs168HoursExceptAcrossADstTransition() {
        val seoulWeek = TimeRules.weekRange(instant("2026-10-04T15:00:00Z"), Zones.seoul)
        assertEquals(Duration.ofHours(168), Duration.between(seoulWeek.start, seoulWeek.end))

        val parisDstWeek = TimeRules.weekRange(instant("2026-10-18T22:00:00Z"), Zones.paris)
        assertEquals(instant("2026-10-25T23:00:00Z"), parisDstWeek.end)
        assertEquals(Duration.ofHours(169), Duration.between(parisDstWeek.start, parisDstWeek.end))
    }

    @Test
    fun weekOffsetsLandOnMondays0000ThroughADstTransition() {
        val start = instant("2026-10-18T22:00:00Z")
        assertEquals(instant("2026-10-25T23:00:00Z"), TimeRules.weekStart(start, 1, Zones.paris))
        assertEquals(instant("2026-10-11T22:00:00Z"), TimeRules.weekStart(start, -1, Zones.paris))
        assertEquals(instant("2026-11-01T23:00:00Z"), TimeRules.weekStart(start, 2, Zones.paris))
    }

    @Test
    fun daysThroughTheTransitionKeepLocalMidnight() {
        val sunday = instant("2026-10-24T22:00:00Z") // 2026-10-25 00:00 CEST
        val monday = TimeRules.day(sunday, 1, Zones.paris)
        assertEquals(instant("2026-10-25T23:00:00Z"), monday) // 2026-10-26 00:00 CET: a 25-hour Sunday
        assertEquals(sunday, TimeRules.startOfDay(instant("2026-10-25T12:00:00Z"), Zones.paris))
    }

    @Test
    fun wallClockMinutes() {
        data class Case(val text: String, val zone: String, val floor: Int, val ceiling: Int)
        val cases = listOf(
            Case("2026-10-05T00:00:00Z", "Asia/Seoul", 540, 540), // 09:00 KST
            Case("2026-10-05T01:30:00Z", "Asia/Seoul", 630, 630),
            Case("2026-10-05T01:30:20Z", "Asia/Seoul", 630, 631), // seconds round the end up
            Case("2026-10-04T15:00:00Z", "Asia/Seoul", 0, 0), // midnight
            Case("2026-10-25T09:00:00Z", "Europe/Paris", 600, 600), // 10:00 CET after the transition
            Case("2026-10-24T23:30:00Z", "Europe/Paris", 90, 90), // 01:30 CEST before it
        )
        for (case in cases) {
            val zone = ZoneId.of(case.zone)
            assertEquals("$case", case.floor, TimeRules.wallClockMinutes(instant(case.text), zone))
            assertEquals("$case", case.ceiling, TimeRules.wallClockMinutesRoundedUp(instant(case.text), zone))
        }
    }

    @Test
    fun theLocalDateKeyNamesTheCacheFile() {
        assertEquals("2026-10-05", TimeRules.localDateKey(instant("2026-10-04T15:00:00Z"), Zones.seoul))
        assertEquals("2026-10-04", TimeRules.localDateKey(instant("2026-10-04T15:00:00Z"), Zones.paris))
    }

    @Test
    fun aMinuteOfADayIsAnInstantInTheZoneAlsoOnTheLongDay() {
        assertEquals(instant("2026-10-05T00:00:00Z"), TimeRules.instantAt(java.time.LocalDate.of(2026, 10, 5), 540, Zones.seoul))
        // Sunday 2026-10-25 in Paris has 25 hours: 10:00 is eleven hours after its midnight.
        val late = TimeRules.instantAt(java.time.LocalDate.of(2026, 10, 25), 600, Zones.paris)
        assertEquals(600, TimeRules.wallClockMinutes(late, Zones.paris))
        assertEquals(11 * 3600L, late.epochSecond - instant("2026-10-24T22:00:00Z").epochSecond)
    }
}
