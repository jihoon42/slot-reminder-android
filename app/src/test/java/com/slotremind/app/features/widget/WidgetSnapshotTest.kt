package com.slotremind.app.features.widget

import com.slotremind.app.model.AgendaItem
import com.slotremind.app.model.ClassOccurrence
import com.slotremind.app.model.ConflictRef
import com.slotremind.app.model.Evaluation
import com.slotremind.app.model.PersonalEvent
import com.slotremind.app.model.SlotWindow
import com.slotremind.app.support.Users
import com.slotremind.app.support.Zones
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * iOS `WidgetSnapshotTests` (docs/app-ios.md §4.1) as tables: what of the agenda goes in, what remains of a window at
 * a moment — and, Android's own, that the file is the iOS shape and reads back exactly.
 */
class WidgetSnapshotTest {
    /** Wednesday 2026-10-07 12:00 KST. */
    private val now: Instant = Users.fixedNow

    /** `minutes` after [now]. */
    private fun at(minutes: Int): Instant = now.plusSeconds(minutes * 60L)

    private fun evaluation(
        id: Long,
        from: Int,
        to: Int,
        status: Evaluation.Status = Evaluation.Status.SCHEDULED,
        project: String? = "Philosophers",
        role: Evaluation.Role = Evaluation.Role.CORRECTOR,
        conflicts: List<ConflictRef> = emptyList(),
    ): AgendaItem = Evaluation(
        id = id, role = role, status = status, beginAt = at(from), endAt = at(to), durationSeconds = (to - from) * 60,
        project = project?.let { Evaluation.Project(1334, it, "42cursus-philosophers") }, team = Evaluation.Team(1, null),
        correctorLogin = null, correctedLogins = emptyList(), finalMark = null, flagName = null, filledAt = null,
        cancelledAt = null, conflicts = conflicts,
    )

    private fun window(from: Int, to: Int): AgendaItem =
        SlotWindow(beginAt = at(from), endAt = at(to), chunkCount = (to - from) / 15, conflicts = emptyList())

    private val dentist = ConflictRef(kind = ConflictRef.Kind.EVENT, id = 1, title = "Dentist", startsAt = at(-10), endsAt = at(20))

    @Test
    fun theScheduledEvaluationsThatHaveNotEndedGoInByStartTheRestOfTheAgendaDoesNot() {
        val items = listOf(
            evaluation(1, from = -60, to = -30),
            evaluation(2, from = 180, to = 210),
            evaluation(3, from = -10, to = 20, conflicts = listOf(dentist)),
            evaluation(4, from = 60, to = 90, status = Evaluation.Status.CANCELLED),
            evaluation(5, from = 120, to = 150, status = Evaluation.Status.COMPLETED),
            evaluation(6, from = 60, to = 90, project = null, role = Evaluation.Role.CORRECTED),
            ClassOccurrence(itemId = 7, timetableId = 1, title = "Class 7", color = null, location = null, startsAt = at(0), endsAt = at(60)),
            PersonalEvent(id = 8, title = "Event 8", startsAt = at(0), endsAt = at(60), isAllDay = false, location = null, memo = null, color = null),
        )
        val snapshot = WidgetSnapshot.of(items, now)
        assertEquals(now, snapshot.refreshedAt)
        assertEquals("under way first, then by start; over, cancelled and completed left out", listOf(3L, 6L, 2L), snapshot.evaluations.map { it.id })
        val underWay = WidgetSnapshot.Evaluation(
            id = 3, projectName = "Philosophers", role = WidgetSnapshot.Role.CORRECTOR, beginAt = at(-10), endAt = at(20), hasConflict = true,
        )
        assertEquals(underWay, snapshot.evaluations[0])
        assertNull(snapshot.evaluations[1].projectName)
        assertEquals(WidgetSnapshot.Role.CORRECTED, snapshot.evaluations[1].role)
        assertFalse(snapshot.evaluations[1].hasConflict)
        assertTrue(snapshot.slotWindows.isEmpty())
    }

    @Test
    fun theOpenWindowsThatHaveNotEndedAndBeginWithinTwoDaysGoInWholeByStart() {
        val twoDays = 48 * 60
        val items = listOf(
            window(from = -120, to = -60),
            window(from = twoDays + 15, to = twoDays + 60),
            window(from = twoDays - 60, to = twoDays + 60),
            window(from = -30, to = 30),
            window(from = 60, to = 120),
        )
        val snapshot = WidgetSnapshot.of(items, now)
        val expected = listOf(
            WidgetSnapshot.SlotWindow(at(-30), at(30)),
            WidgetSnapshot.SlotWindow(at(60), at(120)),
            WidgetSnapshot.SlotWindow(at(twoDays - 60), at(twoDays + 60)),
        )
        assertEquals(expected, snapshot.slotWindows)
        assertTrue(snapshot.evaluations.isEmpty())
    }

    @Test
    fun atMostTwentyEvaluationsTheNearestOnes() {
        // Twenty-five evaluations an hour apart, given in reverse so that the order is the snapshot's doing.
        val items = (24 downTo 0).map { ordinal -> evaluation(ordinal.toLong(), from = ordinal * 60, to = ordinal * 60 + 30) }
        val snapshot = WidgetSnapshot.of(items, now)
        assertEquals(WidgetSnapshot.EVALUATION_LIMIT, snapshot.evaluations.size)
        assertEquals((0L until 20L).toList(), snapshot.evaluations.map { it.id })
    }

    /** (window start, window end, the moment, what remains — null for nothing), minutes after noon. */
    private val remainingTable: List<Triple<Pair<Int, Int>, Int, Pair<Int, Int>?>> = listOf(
        Triple(60 to 120, 0, 60 to 120),
        Triple(-30 to 30, 0, 0 to 30),
        Triple(-30 to 30, 7, 15 to 30),
        Triple(-30 to 30, 15, 15 to 30),
        Triple(-30 to 30, 16, null),
        Triple(-30 to 30, 30, null),
        Triple(-30 to 10, 7, null),
        Triple(-60 to -30, 0, null),
    )

    @Test
    fun whatRemainsOfAWindowAtAMomentFromTheQuarterHourAtOrAfterItNothingOnceItEndsByThen() {
        for ((bounds, moment, expected) in remainingTable) {
            val window = WidgetSnapshot.SlotWindow(at(bounds.first), at(bounds.second))
            val cut = window.remaining(at(moment), Zones.seoul)
            assertEquals("$bounds at $moment", expected?.let { WidgetSnapshot.SlotWindow(at(it.first), at(it.second)) }, cut)
        }
    }

    // The file

    private val sample = WidgetSnapshot(
        refreshedAt = now,
        evaluations = listOf(
            WidgetSnapshot.Evaluation(
                id = 1, projectName = "Project 1", role = WidgetSnapshot.Role.CORRECTED,
                beginAt = now.plusSeconds(3600).plusMillis(500), endAt = now.plusSeconds(7200), hasConflict = false,
            ),
            WidgetSnapshot.Evaluation(
                id = 2, projectName = null, role = WidgetSnapshot.Role.CORRECTOR,
                beginAt = now.plusSeconds(86_400), endAt = now.plusSeconds(88_200), hasConflict = true,
            ),
        ),
        slotWindows = listOf(WidgetSnapshot.SlotWindow(now, now.plusSeconds(900).plusMillis(250))),
    )

    /** What the iOS app writes for [sample] (`JSONEncoder`, `secondsSince1970`): the Swift names, plain seconds, no key for a nil project. */
    private val sampleJson = "{\"refreshedAt\":1791342000," +
        "\"evaluations\":[" +
        "{\"id\":1,\"projectName\":\"Project 1\",\"role\":\"corrected\",\"beginAt\":1791345600.5,\"endAt\":1791349200,\"hasConflict\":false}," +
        "{\"id\":2,\"role\":\"corrector\",\"beginAt\":1791428400,\"endAt\":1791430200,\"hasConflict\":true}]," +
        "\"slotWindows\":[{\"beginAt\":1791342000,\"endAt\":1791342900.25}]}"

    @Test
    fun theFileIsTheIosShapeAndReadsBackExactly() {
        assertEquals(sampleJson, WidgetSnapshot.toJson(sample))
        assertEquals(sample, WidgetSnapshot.fromJson(sampleJson))
    }

    @Test
    fun secondsAreReadWhateverWayTheyAreSpelledAndKeptToTheNanosecond() {
        val spelled = "{\"refreshedAt\":1.791342E9,\"evaluations\":[],\"slotWindows\":[{\"beginAt\":1791342000.0,\"endAt\":1791342900.123456789}]}"
        val read = WidgetSnapshot.fromJson(spelled)!!
        assertEquals(now, read.refreshedAt)
        assertEquals(Instant.ofEpochSecond(1_791_342_900, 123_456_789), read.slotWindows.single().endAt)
        val precise = WidgetSnapshot(Instant.ofEpochSecond(1_791_342_000, 1), emptyList(), emptyList())
        assertEquals(precise, WidgetSnapshot.fromJson(WidgetSnapshot.toJson(precise)))
    }

    @Test
    fun textThatIsNotASnapshotIsNone() {
        assertNull(WidgetSnapshot.fromJson("not json"))
        assertNull(WidgetSnapshot.fromJson("{}"))
        assertNull(WidgetSnapshot.fromJson("{\"refreshedAt\":\"yesterday\",\"evaluations\":[],\"slotWindows\":[]}"))
        // A key a newer app writes is passed over.
        val newer = WidgetSnapshot.fromJson("{\"refreshedAt\":1791342000,\"evaluations\":[],\"slotWindows\":[],\"exams\":[]}")
        assertEquals(WidgetSnapshot(now, emptyList(), emptyList()), newer)
    }
}
