package com.slotremind.app.model

import com.slotremind.app.Fixtures
import com.slotremind.app.api.ApiJson
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * iOS `AgendaModelTests` for `agenda.json` (docs/app-android.md §10): the synthetic fixture has every item kind,
 * an invisible corrector, an evaluation without a project and both ways the server can leave a nullable field
 * out (key absent, as Go's `omitempty` writes it, and an explicit `null`). `agenda-empty` and the sync status
 * cases arrive with `SyncStatus` in step 2.
 */
class AgendaModelTest {
    private fun decodeAgenda(fixture: String = "agenda"): Agenda =
        ApiJson.decodeFromString(Agenda.serializer(), Fixtures.text(fixture))

    private fun instant(text: String): Instant = Instant.parse(text)

    @Test
    fun decodesEveryItemKindInTheServersOrder() {
        val agenda = decodeAgenda()
        assertEquals(instant("2026-09-27T15:00:00Z"), agenda.from)
        assertEquals(instant("2026-10-25T15:00:00Z"), agenda.to)
        assertEquals(instant("2026-10-07T02:55:00Z"), agenda.lastSyncAt)
        assertEquals(
            listOf(
                AgendaItem.Kind.EVALUATION, AgendaItem.Kind.CLASS_OCCURRENCE, AgendaItem.Kind.EVALUATION,
                AgendaItem.Kind.EVENT, AgendaItem.Kind.SLOT_WINDOW, AgendaItem.Kind.SLOT_WINDOW,
                AgendaItem.Kind.CLASS_OCCURRENCE, AgendaItem.Kind.EVALUATION, AgendaItem.Kind.EVENT,
                AgendaItem.Kind.EVENT, AgendaItem.Kind.EVALUATION, AgendaItem.Kind.EVENT,
                AgendaItem.Kind.SLOT_WINDOW, AgendaItem.Kind.SLOT_WINDOW,
            ),
            agenda.items.map { it.kind },
        )
        assertEquals("keys must be unique within an agenda", agenda.items.size, agenda.items.map { it.key }.toSet().size)
    }

    @Test
    fun keepsTheClassFieldsWithAndWithoutColourAndLocation() {
        val classes = decodeAgenda().items.filterIsInstance<ClassOccurrence>()
        assertEquals(2, classes.size)
        assertEquals(11L, classes[0].itemId)
        assertEquals(1L, classes[0].timetableId)
        assertEquals("운영체제", classes[0].title)
        assertEquals("#C9E6F8", classes[0].color)
        assertEquals("B101", classes[0].location)
        assertNull(classes[1].color)
        assertNull(classes[1].location)
        assertEquals("class:11:1791158400", classes[0].key)
    }

    @Test
    fun keepsTheEvaluationFieldsTheServerMayHideOrLeaveUnknown() {
        val evaluations = decodeAgenda().items.filterIsInstance<Evaluation>()
        assertEquals(listOf(9004L, 9001L, 9002L, 9003L), evaluations.map { it.id })

        val completed = evaluations[0]
        assertEquals(Evaluation.Status.COMPLETED, completed.status)
        assertEquals(Evaluation.Role.CORRECTED, completed.role)
        assertEquals(100, completed.finalMark)
        assertEquals("Ok", completed.flagName)
        assertNotNull(completed.filledAt)
        assertEquals("libft", completed.project?.slug)

        val corrector = evaluations[1]
        assertEquals(Evaluation.Role.CORRECTOR, corrector.role)
        assertEquals(Evaluation.Status.SCHEDULED, corrector.status)
        assertEquals(1800, corrector.durationSeconds)
        assertEquals(Evaluation.Project(id = 1327, name = "Philosophers", slug = "philosophers"), corrector.project)
        assertEquals(Evaluation.Team(id = 8001, name = "user03's group"), corrector.team)
        assertEquals("user01", corrector.correctorLogin)
        assertEquals(listOf("user03"), corrector.correctedLogins)
        assertEquals(1, corrector.conflicts.size)
        assertEquals(ConflictRef.Kind.CLASS_OCCURRENCE, corrector.conflicts[0].kind)
        assertEquals(11L, corrector.conflicts[0].id)
        assertEquals("운영체제", corrector.conflicts[0].title)
        assertTrue(corrector.hasConflict)

        val invisible = evaluations[2]
        assertNull("key absent → null", invisible.correctorLogin)
        assertNull("key absent → null", invisible.project)
        assertEquals("explicit null → null", Evaluation.Team(id = 8002, name = null), invisible.team)
        assertTrue(invisible.conflicts.isEmpty())
        assertFalse(invisible.hasConflict)

        val cancelled = evaluations[3]
        assertEquals(Evaluation.Status.CANCELLED, cancelled.status)
        assertNull("explicit null → null", cancelled.correctorLogin)
        assertEquals(instant("2026-10-06T09:00:00Z"), cancelled.cancelledAt)
    }

    @Test
    fun keepsEventsAllDayFlagAndMemo() {
        val events = decodeAgenda().items.filterIsInstance<PersonalEvent>()
        assertEquals(listOf(201L, 203L, 202L, 204L), events.map { it.id })
        assertEquals("정기 검진", events[0].memo)
        assertEquals("#FBD5DC", events[0].color)
        assertFalse(events[0].isAllDay)
        assertTrue(events[2].isAllDay)
        assertTrue((events[2] as AgendaItem).isAllDay)
        assertNull(events[2].location)
        assertEquals("event:201", events[0].key)
    }

    @Test
    fun keepsSlotWindowsWithTheServersConflicts() {
        val windows = decodeAgenda().items.filterIsInstance<SlotWindow>()
        assertEquals(listOf(4, 4, 6, 4), windows.map { it.chunkCount })
        assertEquals(1, windows[0].conflicts.size)
        assertEquals(ConflictRef.Kind.EVENT, windows[0].conflicts[0].kind)
        assertEquals(201L, windows[0].conflicts[0].id)
        assertTrue(windows[0].hasConflict)
        assertTrue(windows[0].isIntraItem)
        assertEquals("slot_window:1791266400", windows[0].key)
        assertTrue(windows[1].conflicts.isEmpty())
    }

    @Test
    fun writesTheItemsBackAsTheServerSendsThem() {
        val agenda = decodeAgenda()
        val roundTrip = ApiJson.decodeFromString(Agenda.serializer(), ApiJson.encodeToString(Agenda.serializer(), agenda))
        assertEquals(agenda, roundTrip)
    }
}
