package com.slotremind.app.services

import com.slotremind.app.api.ApiResult
import com.slotremind.app.api.apiCall
import com.slotremind.app.api.getOrThrow
import com.slotremind.app.features.home.LogtimeSummary
import com.slotremind.app.model.ApiFailure
import com.slotremind.app.model.ConflictRef
import com.slotremind.app.model.TimeRules
import com.slotremind.app.support.Zones
import com.slotremind.app.support.fakeServerApi
import com.slotremind.app.support.october
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * iOS `SampleHomeTests`: the Home tab's part of the fake server (docs/app-ios.md §9): the month of logtime laid down
 * like the server's demo seed, the weekly exam with what it overlaps, and both through the client.
 */
class SampleHomeTest {
    /** Wednesday 2026-10-07 12:00 KST. */
    private val now: Instant = october(7, 12)

    /** Monday 2026-10-05 00:00 KST. */
    private val weekStart: Instant = october(5)

    @Test
    fun theMonthSoFarWeekdaysByTheirDaySaturdayThreeHoursNoSundayTodayShortOneDayOverTheCap() {
        val days = SampleLogtime.days(now, Zones.seoul)
        // October 2026 begins on a Thursday: 1 Thu, 2 Fri, 3 Sat, 4 Sun, 5 Mon, 6 Tue (the long day), 7 Wed (today).
        assertEquals(listOf(1, 2, 3, 5, 6, 7).map { LocalDate.of(2026, 10, it) }, days.map { it.date })
        assertEquals(listOf(6 * 3600, 7 * 3600, 3 * 3600, 6 * 3600, (13.5 * 3600).toInt(), (2.5 * 3600).toInt()), days.map { it.seconds })
        assertEquals(listOf(6 * 3600, 7 * 3600, 3 * 3600, 6 * 3600, 12 * 3600, (2.5 * 3600).toInt()), days.map { it.countedSeconds })
        // The 1st itself: one day, today's, and no long day before it.
        assertEquals(listOf((2.5 * 3600).toInt()), SampleLogtime.days(october(1, 10), Zones.seoul).map { it.seconds })
        // The 5th, a Monday after a Sunday: the long day skips the Sunday back to Saturday the 3rd.
        assertEquals(listOf(6 * 3600, 7 * 3600, (13.5 * 3600).toInt(), (2.5 * 3600).toInt()), SampleLogtime.days(october(5, 10), Zones.seoul).map { it.seconds })
    }

    @Test
    fun theMonthAsTheServerAnswersItEnabledTheMarksAndTheCapTheSumsAnotherMonthIsEmpty() {
        val month = SampleLogtime.month(null, now, now, Zones.seoul)
        assertEquals(YearMonth.of(2026, 10), month.month)
        assertEquals("Asia/Seoul", month.timeZoneId)
        assertTrue(month.isEnabled)
        assertEquals(listOf(40, 80), month.baselineHours)
        assertEquals(12, month.dailyCapHours)
        assertEquals(now, month.asOf)
        assertEquals(38 * 3600, month.totalSeconds)
        assertEquals((36.5 * 3600).toInt(), month.countedSeconds)
        val summary = LogtimeSummary.make(month, now)
        assertEquals(month.totalSeconds, summary.totalSeconds)
        assertEquals(month.countedSeconds, summary.countedSeconds)
        assertEquals(1, summary.daysOverCap)
        assertEquals(25, summary.daysLeft)
        val september = SampleLogtime.month(YearMonth.of(2026, 9), now, now, Zones.seoul)
        assertEquals(YearMonth.of(2026, 9), september.month)
        assertTrue(september.days.isEmpty())
        assertEquals(0, september.totalSeconds)
    }

    @Test
    fun theWeeksExamFridayForThreeHoursFromTheOriginOverTheFridayClassAndTheFridaySlot() {
        val items = SampleAgenda.items(weekStart = weekStart, originHour = 9, zone = Zones.seoul)
        val exam = SampleExams.exam(weekStart, 9, Zones.seoul, items)
        assertEquals(SampleExams.examId(weekStart), exam.id)
        assertEquals("Exam Rank 02", exam.name)
        assertEquals("Cluster 3", exam.location)
        assertEquals(78, exam.campusId)
        assertEquals(october(9, 9), exam.beginAt)
        assertEquals(october(9, 12), exam.endAt)
        assertEquals("the Friday class, 11:00–12:30", listOf("Operating systems"), exam.conflicts.map { it.title })
        assertEquals(listOf(ConflictRef.Kind.CLASS_OCCURRENCE), exam.conflicts.map { it.kind })
        assertEquals(listOf(october(9, 10)), exam.openSlotWindows.map { it.beginAt })
        assertEquals(listOf(1), exam.openSlotWindows.map { it.chunkCount })
        val (slotBegin, slotEnd) = SampleAgenda.fridaySlot(weekStart, 9, Zones.seoul)
        assertEquals(october(9, 10), slotBegin)
        assertEquals(october(9, 10, 15), slotEnd)
        val bare = SampleExams.exam(weekStart, 9, Zones.seoul, emptyList())
        assertTrue(bare.conflicts.isEmpty() && bare.openSlotWindows.isEmpty())
    }

    @Test
    fun aRangeListsTheExamOfEveryWeekItTouchesByStartCutToTheRange() {
        val to = TimeRules.weekStart(weekStart, 4, Zones.seoul)
        val list = SampleExams.list(weekStart, to, asOf = now, originHour = 9, zone = Zones.seoul, items = emptyList())
        assertTrue(list.isEnabled)
        assertEquals(now, list.asOf)
        assertEquals(4, list.items.size)
        assertTrue(list.items.zipWithNext().all { (a, b) -> a.beginAt.isBefore(b.beginAt) })
        assertEquals(4, list.items.map { it.id }.toSet().size)
        // From Saturday on, this week's Friday exam is over and out of the range.
        val saturday = TimeRules.day(weekStart, 5, Zones.seoul)
        val later = SampleExams.list(saturday, to, asOf = null, originHour = 9, zone = Zones.seoul, items = emptyList())
        assertEquals(3, later.items.size)
        assertNull(later.asOf)
        assertEquals(SampleExams.examId(TimeRules.weekStart(weekStart, 1, Zones.seoul)), later.items.first().id)
    }

    @Test
    fun throughTheClientBothAccountsGetTheMonthAndTheExamsWithTheAccountsOwnConflicts() = runTest {
        val server = FakeServerInterceptor(now = now, zone = Zones.seoul, clock = { now })
        val student = fakeServerApi(server, FakeServerInterceptor.SESSION_TOKEN)
        val demo = fakeServerApi(server, FakeServerInterceptor.DEMO_SESSION_TOKEN)
        val month = apiCall { student.getLogtime() }.getOrThrow()
        assertTrue(month.isEnabled)
        assertEquals(YearMonth.of(2026, 10), month.month)
        assertEquals(server.startedAt, month.asOf)
        assertEquals(12, month.dailyCapHours)
        val other = apiCall { demo.getLogtime("2020-01") }.getOrThrow()
        assertTrue(other.isEnabled)
        assertTrue(other.days.isEmpty())
        assertEquals(ApiResult.Failure(ApiFailure.Validation(mapOf("month" to "YYYY-MM"))), apiCall { demo.getLogtime("2020-1") })
        val (from, to) = HomeStore.examRange(now, Zones.seoul)
        val exams = apiCall { demo.listExams(from, to) }.getOrThrow()
        assertTrue(exams.isEnabled)
        assertEquals(server.startedAt, exams.asOf)
        assertTrue(exams.items.isNotEmpty())
        assertTrue(exams.items.all { it.endAt.isAfter(from) && it.beginAt.isBefore(to) })
        assertTrue("the Friday class and slot are in every week", exams.items.all { it.hasConflict && it.hasOpenSlots })
        // The exam the fake server's notifications point at is next week's: ahead of now, in the Home tab's range.
        val next = checkNotNull(exams.items.firstOrNull { it.id == server.notificationExam })
        assertTrue(next.beginAt.isAfter(now))
        assertEquals(ApiResult.Failure(ApiFailure.Validation(emptyMap())), apiCall { student.listExams(to, from) })
    }
}
