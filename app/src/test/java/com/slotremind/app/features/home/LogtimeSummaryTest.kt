package com.slotremind.app.features.home

import com.slotremind.app.Fixtures
import com.slotremind.app.model.LogtimeDay
import com.slotremind.app.model.LogtimeMonth
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * iOS `LogtimeSummaryTests`: the Home tab's logtime arithmetic (docs/app-ios.md §4 "Home") as tables — a day cut at
 * the cap, the month's sums and what went over, each baseline's progress, the days left in the month and the pace to
 * the next mark — and that the sums are the server's.
 */
class LogtimeSummaryTest {
    /** Wednesday 2026-10-07 12:00 KST. */
    private val now: Instant = Instant.ofEpochSecond(1_791_342_000)

    private fun month(
        days: List<Pair<Int, Double>>,
        baselines: List<Int> = listOf(40, 80),
        cap: Int? = 12,
        zone: String = "Asia/Seoul",
        year: Int = 2026,
        monthNumber: Int = 10,
        asOf: Instant? = now,
    ): LogtimeMonth {
        val listed = days.map { (day, hours) ->
            val seconds = (hours * 3600).toInt()
            LogtimeDay(LocalDate.of(year, monthNumber, day), seconds, LogtimeSummary.counted(seconds, cap))
        }
        return LogtimeMonth(
            month = YearMonth.of(year, monthNumber), timeZoneId = zone, isEnabled = true, asOf = asOf, days = listed,
            totalSeconds = listed.sumOf { it.seconds }, countedSeconds = listed.sumOf { it.countedSeconds },
            baselineHours = baselines, dailyCapHours = cap,
        )
    }

    @Test
    fun aDayCountsUpToTheCapWholeWithoutOne() {
        val cases = listOf(
            Triple(3600, 12, 3600), Triple(43_200, 12, 43_200), Triple(48_600, 12, 43_200), Triple(0, 12, 0), Triple(48_600, null, 48_600),
            Triple(90_000, 24, 86_400), Triple(3600, 1, 3600), Triple(3601, 1, 3600),
        )
        for ((seconds, cap, expected) in cases) {
            assertEquals("$seconds s, cap $cap", expected, LogtimeSummary.counted(seconds, cap))
        }
    }

    @Test
    fun theMonthsSumsLoggedCountedWhatWentOverAndOnHowManyDays() {
        val summary = LogtimeSummary.make(month(listOf(1 to 6.0, 2 to 7.0, 3 to 3.0, 5 to 13.5, 6 to 12.5, 7 to 2.5)), now)
        assertEquals((44.5 * 3600).toInt(), summary.totalSeconds)
        assertEquals((42.5 * 3600).toInt(), summary.countedSeconds)
        assertEquals(2 * 3600, summary.uncountedSeconds)
        assertEquals(2, summary.daysOverCap)
        val plain = LogtimeSummary.make(month(listOf(5 to 13.5, 6 to 1.0), cap = null), now)
        assertEquals(plain.totalSeconds, plain.countedSeconds)
        assertEquals(0, plain.uncountedSeconds)
        assertEquals(0, plain.daysOverCap)
        val empty = LogtimeSummary.make(month(emptyList()), now)
        assertEquals(0, empty.totalSeconds)
        assertEquals(0, empty.countedSeconds)
        assertEquals(0, empty.daysOverCap)
    }

    @Test
    fun aBaselinesProgressFractionAtMostOneTheTimeLeftReachedAtTheMark() {
        data class Case(val hours: Int, val counted: Int, val fraction: Float, val remaining: Int, val reached: Boolean)
        val cases = listOf(
            Case(40, 0, 0f, 144_000, false), Case(40, 72_000, 0.5f, 72_000, false), Case(40, 144_000, 1f, 0, true),
            Case(40, 150_000, 1f, 0, true), Case(80, 144_000, 0.5f, 144_000, false), Case(0, 10, 1f, 0, true),
        )
        for (case in cases) {
            val baseline = LogtimeSummary.baseline(case.hours, case.counted)
            assertEquals("$case", case.fraction, baseline.fraction, 0.0001f)
            assertEquals("$case", case.remaining, baseline.remainingSeconds)
            assertEquals("$case", case.reached, baseline.isReached)
        }
    }

    @Test
    fun theBaselinesComeAscendingWhateverOrderTheServerUsedAndTheNextIsTheFirstNotReached() {
        val summary = LogtimeSummary.make(month(listOf(1 to 12.0, 2 to 12.0, 3 to 12.0, 5 to 12.0), baselines = listOf(80, 40)), now)
        assertEquals(listOf(40, 80), summary.baselines.map { it.hours })
        assertEquals(listOf(true, false), summary.baselines.map { it.isReached })
        assertEquals(80, summary.nextBaseline?.hours)
        assertEquals(32 * 3600, summary.nextBaseline?.remainingSeconds)
        assertFalse(summary.isEveryBaselineReached)
        val none = LogtimeSummary.make(month(listOf(1 to 12.0), baselines = emptyList()), now)
        assertTrue(none.baselines.isEmpty())
        assertNull(none.nextBaseline)
        assertNull(none.secondsPerDayNeeded)
        assertFalse("no marks: nothing is reached either", none.isEveryBaselineReached)
        val all = LogtimeSummary.make(month(listOf(1 to 12.0, 2 to 12.0, 3 to 12.0, 5 to 12.0, 6 to 12.0, 7 to 12.0, 8 to 12.0)), now)
        assertNull("84 hours: both marks reached", all.nextBaseline)
        assertTrue(all.isEveryBaselineReached)
        assertEquals(25, all.daysLeft)
    }

    @Test
    fun theFooterLineAPaceWhileAMarkIsAheadTheDaysLeftOnceEveryMarkIsReachedNothingWithoutMarksOrDays() {
        // What the logtime footer says after the cap sentence (docs/app-ios.md §4 "Home", polish-1.1): the pace while
        // a mark is ahead and days are left; the days left alone once every mark is reached and the month is not
        // over in its zone; nothing otherwise. Decided by the month's zone and the moment alone.
        data class Case(val name: String, val days: Int, val baselines: List<Int>, val now: Long, val pace: Int?, val daysLeftNote: Int?)
        val cases = listOf(
            // 24 h counted, 16 h to 40 over 25 days.
            Case("a mark ahead on the 7th", 2, listOf(40, 80), 1_791_342_000, 2304, null),
            Case("every mark reached on the 7th", 7, listOf(40, 80), 1_791_342_000, null, 25),
            Case("every mark reached on the last day", 7, listOf(40, 80), 1_793_457_000, null, 1),
            Case("every mark reached, the month over in Seoul", 7, listOf(40, 80), 1_793_460_600, null, null),
            Case("a mark ahead, the month over in Seoul", 1, listOf(40, 80), 1_793_460_600, null, null),
            Case("no marks", 7, emptyList(), 1_791_342_000, null, null),
        )
        for (case in cases) {
            val summary = LogtimeSummary.make(month((1..case.days).map { it to 12.0 }, baselines = case.baselines), Instant.ofEpochSecond(case.now))
            val pace = summary.nextBaseline?.let { summary.secondsPerDayNeeded }
            assertEquals(case.name, case.pace, pace)
            val note = if (summary.isEveryBaselineReached && summary.daysLeft > 0) summary.daysLeft else null
            assertEquals(case.name, case.daysLeftNote, note)
        }
    }

    @Test
    fun theDaysLeftRunFromTodayThroughTheMonthsLastDayInTheMonthsZone() {
        data class Case(val now: Long, val zone: String, val monthNumber: Int, val expected: Int)
        val cases = listOf(
            // 2026-10-07 12:00 KST: 25 days of October left, today included.
            Case(1_791_342_000, "Asia/Seoul", 10, 25),
            // The same instant is 05:00 in Paris on the 7th too.
            Case(1_791_342_000, "Europe/Paris", 10, 25),
            // 2026-10-31 23:30 KST: the last day.
            Case(1_793_457_000, "Asia/Seoul", 10, 1),
            // …which is still the 31st 15:30 in Paris.
            Case(1_793_457_000, "Europe/Paris", 10, 1),
            // 2026-11-01 00:30 KST: October is over there, but it is the 31st 16:30 in Paris.
            Case(1_793_460_600, "Asia/Seoul", 10, 0),
            Case(1_793_460_600, "Europe/Paris", 10, 1),
            // 2026-10-01 00:00 KST: the whole month ahead.
            Case(1_790_780_400, "Asia/Seoul", 10, 31),
            // Another month than now: nothing left to count on.
            Case(1_791_342_000, "Asia/Seoul", 9, 0),
        )
        for (case in cases) {
            val month = month(emptyList(), zone = case.zone, monthNumber = case.monthNumber)
            assertEquals("$case", case.expected, LogtimeSummary.daysLeft(month, Instant.ofEpochSecond(case.now)))
        }
    }

    @Test
    fun thePaceWhatEachDayLeftHasToCountForTheNextMarkRoundedUpNullWithNothingToReach() {
        // 42.5 h counted on the 7th: 37.5 h to 80 over 25 days = 1.5 h a day.
        val summary = LogtimeSummary.make(month(listOf(1 to 6.0, 2 to 7.0, 3 to 3.0, 5 to 13.5, 6 to 12.5, 7 to 2.5)), now)
        assertEquals(25, summary.daysLeft)
        assertEquals(5400, summary.secondsPerDayNeeded)
        // 1 h to 40 over 25 days: 144 s, rounded up.
        val close = LogtimeSummary.make(month(listOf(1 to 12.0, 2 to 12.0, 3 to 12.0, 5 to 3.0)), now)
        assertEquals(144, close.secondsPerDayNeeded)
        val lastDay = LogtimeSummary.make(month(listOf(1 to 12.0)), Instant.ofEpochSecond(1_793_457_000))
        assertEquals(1, lastDay.daysLeft)
        assertEquals(28 * 3600, lastDay.secondsPerDayNeeded)
        val over = LogtimeSummary.make(month(listOf(1 to 12.0)), Instant.ofEpochSecond(1_793_460_600))
        assertEquals(0, over.daysLeft)
        assertNull(over.secondsPerDayNeeded)
    }

    @Test
    fun theFixturesSumsAreTheServersTheArithmeticAndTheSpecAgree() {
        val month = Fixtures.decode<LogtimeMonth>("logtime")
        val summary = LogtimeSummary.make(month, now)
        assertEquals(month.totalSeconds, summary.totalSeconds)
        assertEquals(month.countedSeconds, summary.countedSeconds)
        assertTrue(month.days.all { LogtimeSummary.counted(it.seconds, month.dailyCapHours) == it.countedSeconds })
        assertEquals(1, summary.daysOverCap)
        assertEquals(5400, summary.uncountedSeconds)
        assertEquals(listOf(9000, 153_000), summary.baselines.map { it.remainingSeconds })
    }
}
