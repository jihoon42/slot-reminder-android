package com.slotremind.app.model

import com.slotremind.app.Fixtures
import com.slotremind.app.api.ApiJson
import com.slotremind.app.api.parseApiMonth
import com.slotremind.app.features.home.ExamSelection
import com.slotremind.app.support.Zones
import com.slotremind.app.support.instant
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.serialization.SerializationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * iOS `HomeModelTests`: the Home tab's model types (docs/app-ios.md §4 "Home", §6) from fixtures — a month of
 * logtime, the exams, what is optional and what is refused — and the selection of the exams to show. iOS converts
 * generated schemas and gets nil for a month that is not `YYYY-MM`; here the model is the serialization type, so
 * such a month does not decode (`FixtureContractTest` holds the fixture to that).
 */
class HomeModelTest {
    /** Wednesday 2026-10-07 12:00 KST. */
    private val now: Instant = Instant.ofEpochSecond(1_791_342_000)

    private fun logtime(fixture: String): LogtimeMonth = Fixtures.decode(fixture)

    private fun exams(fixture: String): ExamList = Fixtures.decode(fixture)

    @Test
    fun aMonthDecodesTheMonthTheZoneTheDaysAsLocalDatesTheMarksAndTheCap() {
        val month = logtime("logtime")
        assertEquals(YearMonth.of(2026, 10), month.month)
        assertEquals("Asia/Seoul", month.timeZoneId)
        assertEquals(Zones.seoul, month.zone)
        assertTrue(month.isEnabled)
        assertEquals(instant("2026-10-07T02:40:00Z"), month.asOf)
        assertEquals(listOf(1, 2, 3, 5, 6, 7), month.days.map { it.date.dayOfMonth })
        assertEquals(LogtimeDay(LocalDate.of(2026, 10, 5), 48_600, 43_200), month.days[3])
        assertEquals(140_400, month.totalSeconds)
        assertEquals(135_000, month.countedSeconds)
        assertEquals(listOf(40, 80), month.baselineHours)
        assertEquals(12, month.dailyCapHours)
    }

    @Test
    fun aCampusWithoutACapOrMarksAnAccountTheMirrorIsOffForAMonthNotReadYet() {
        val plain = logtime("logtime-no-cap")
        assertNull(plain.dailyCapHours)
        assertTrue(plain.baselineHours.isEmpty())
        assertEquals("fractional seconds too", instant("2026-10-07T02:40:00.5Z"), plain.asOf)
        assertEquals("Europe/Paris", plain.timeZoneId)
        val disabled = logtime("logtime-disabled")
        assertFalse(disabled.isEnabled)
        assertNull(disabled.asOf)
        assertTrue(disabled.days.isEmpty())
        val pending = logtime("logtime-pending")
        assertTrue(pending.isEnabled)
        assertNull(pending.asOf)
        assertEquals(listOf(40, 80), pending.baselineHours)
        assertThrows("a month that is not YYYY-MM cannot be shown", SerializationException::class.java) { logtime("logtime-bad-month") }
        assertEquals("a zone this device does not know: its own", java.time.ZoneId.systemDefault(), plain.copy(timeZoneId = "Mars/Olympus").zone)
    }

    @Test
    fun aMonthIsYyyyMmAndNothingElse() {
        val cases = listOf(
            "2026-10" to YearMonth.of(2026, 10), "2026-01" to YearMonth.of(2026, 1),
            "2026-1" to null, "2026-13" to null, "2026-00" to null, "2026-10-05" to null, "26-10" to null, "" to null, "2026/10" to null,
        )
        for ((text, expected) in cases) {
            assertEquals(text, expected, parseApiMonth(text))
        }
        assertEquals("written back the same way", "\"2026-10\"", ApiJson.encodeToString(com.slotremind.app.api.YearMonthSerializer, YearMonth.of(2026, 10)))
    }

    @Test
    fun theExamsDecodeTimesTheOptionalPlaceTheConflictsAsTheAgendasTheOpenWindows() {
        val list = exams("exams")
        assertTrue(list.isEnabled)
        assertEquals(instant("2026-10-07T01:00:00Z"), list.asOf)
        assertEquals(listOf(7301L, 7302L), list.items.map { it.id })
        val exam = list.items[0]
        assertEquals("Exam Rank 02", exam.name)
        assertEquals("Cluster 3", exam.location)
        assertEquals("Cluster 3", exam.place)
        assertEquals(78, exam.campusId)
        assertEquals(instant("2026-10-08T06:00:00Z"), exam.beginAt)
        assertEquals(instant("2026-10-08T09:00:00Z"), exam.endAt)
        assertEquals(listOf(ConflictRef.Kind.EVENT, ConflictRef.Kind.CLASS_OCCURRENCE), exam.conflicts.map { it.kind })
        assertEquals(listOf("Dentist", "Operating systems"), exam.conflicts.map { it.title })
        assertTrue(exam.hasConflict && exam.hasOpenSlots)
        assertEquals(listOf(ExamSlotWindow(instant("2026-10-08T07:00:00Z"), instant("2026-10-08T08:00:00Z"), 4)), exam.openSlotWindows)
        val plain = list.items[1]
        assertNull(plain.location)
        assertNull(plain.campusId)
        assertFalse(plain.hasConflict || plain.hasOpenSlots)
        assertNull("an empty place is none (app-android.md: the Upcoming rows do the same)", plain.copy(location = "").place)
        assertTrue(exams("exams-empty").items.isEmpty())
        val disabled = exams("exams-disabled")
        assertFalse(disabled.isEnabled)
        assertNull(disabled.asOf)
        assertTrue(disabled.items.isEmpty())
    }

    private fun exam(id: Long, from: Long, to: Long): Exam = Exam(
        id = id, name = "Exam", beginAt = now.plusSeconds(from), endAt = now.plusSeconds(to), location = null, campusId = null,
        conflicts = emptyList(), openSlotWindows = emptyList(),
    )

    @Test
    fun theExamsShownNotOverUnderWayIncludedByStartEachOnce() {
        val exams = listOf(
            exam(3, 7200, 10_800), exam(1, -3600, 0), exam(2, -3600, 1), exam(4, 3600, 7200), exam(4, 3600, 7200), exam(5, 3600, 9000),
        )
        assertEquals(listOf(2L, 4L, 5L, 3L), ExamSelection.upcoming(exams, now).map { it.id })
        assertTrue(ExamSelection.upcoming(emptyList(), now).isEmpty())
    }
}
