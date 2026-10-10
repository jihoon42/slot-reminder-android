package com.slotremind.app.services

import com.slotremind.app.api.ApiResult
import com.slotremind.app.api.apiCall
import com.slotremind.app.api.apiCallNoBody
import com.slotremind.app.api.getOrThrow
import com.slotremind.app.features.timetable.TimetablePeriod
import com.slotremind.app.features.timetable.TimetableSections
import com.slotremind.app.model.AgendaItem
import com.slotremind.app.model.ApiFailure
import com.slotremind.app.model.CellTime
import com.slotremind.app.model.ClassOccurrence
import com.slotremind.app.model.Evaluation
import com.slotremind.app.model.TimeRules
import com.slotremind.app.model.Timetable
import com.slotremind.app.model.TimetableCell
import com.slotremind.app.model.TimetableCellInput
import com.slotremind.app.model.TimetableInput
import com.slotremind.app.model.TimetableItem
import com.slotremind.app.model.TimetableItemInput
import com.slotremind.app.support.Zones
import com.slotremind.app.support.fakeServerApi
import com.slotremind.app.support.october
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * iOS `SampleTimetablesTests`: the sample sets behind the fake server (docs/app-ios.md §9), the server's rules it
 * keeps in memory, and the way its agenda follows what the Timetable tab writes.
 */
class SampleTimetablesTest {
    /** Wednesday 2026-10-07 12:00 KST. */
    private val now: Instant = october(7, 12)
    private val weekStart: Instant = october(5)

    private fun sets(originHour: Int = 9): List<Timetable> = SampleTimetables.sets(now, originHour, Zones.seoul)

    private fun cell(weekday: Int, start: Int, end: Int, room: String? = null) = TimetableCellInput(weekday, start, end, room)

    private fun item(title: String, cells: List<TimetableCellInput>, color: String? = null) = TimetableItemInput(title = title, color = color, cells = cells)

    // ---------------------------------------------------------------- The sets

    @Test
    fun threeSetsAroundTheMonthOfNowOverInUseToComeInTheOrderOfTheirFirstDay() {
        val sets = sets()
        assertEquals(listOf(3L, SampleTimetables.CURRENT_SET_ID, 2L), sets.map { it.id })
        assertEquals(listOf("2026-03-01", "2026-09-01", "2027-01-01"), sets.map { it.validFrom.toString() })
        assertEquals(listOf("2026-06-30", "2026-12-31", "2027-02-28"), sets.map { it.validTo.toString() })
        val today = now.atZone(Zones.seoul).toLocalDate()
        assertEquals(listOf(TimetablePeriod.PAST, TimetablePeriod.CURRENT, TimetablePeriod.UPCOMING), sets.map { TimetableSections.period(it, today) })
        assertTrue(sets.all { it.items.isNotEmpty() })
        val ids = sets.flatMap { it.items }.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        val cellIds = sets.flatMap { it.items }.flatMap { it.cells }.map { it.id }
        assertEquals(cellIds.size, cellIds.toSet().size)
    }

    @Test
    fun theSetInUseHoldsTheSampleWeeksClassesOnHalfHoursAfterTheOriginAndOneClassTwice() {
        val current = sets(originHour = 9).first { it.id == SampleTimetables.CURRENT_SET_ID }
        assertEquals(listOf("Operating systems", "Algorithms", "Networks"), current.items.map { it.title })
        val os = current.items[0]
        assertEquals(listOf(1, 5), os.cells.map { it.weekday })
        assertEquals("09:30 and 11:00 for an origin of 09:00", listOf(570, 660), os.cells.map { it.startMinute })
        assertEquals("B101", os.location)
        assertTrue(os.cells.all { it.location == null })
        assertNull("the class without a colour", current.items[1].color)
        for (cell in current.items.flatMap { it.cells }) {
            assertTrue(cell.startMinute % 30 == 0 && cell.endMinute % 30 == 0)
        }
        val later = sets(originHour = 15).first { it.id == SampleTimetables.CURRENT_SET_ID }
        assertEquals("the origin moves the cells", 930, later.items[0].cells[0].startMinute)
    }

    @Test
    fun thePastSetHasAClassWhoseCellsAreInDifferentRooms() {
        val physics = sets().first { it.id == 3L }.items.first { it.title == "Physics" }
        assertNull(physics.location)
        assertEquals(listOf("Lab 2", "C105"), physics.cells.map { it.location })
    }

    // ---------------------------------------------------------------- Expanding cells

    @Test
    fun cellsBecomeOccurrencesOnTheirDaysOfTheSetsPeriodAtTheirWallClockMinutes() {
        val weekEnd = TimeRules.weekStart(weekStart, 1, Zones.seoul)
        val classes = SampleTimetables.occurrences(sets(), weekStart, weekEnd, Zones.seoul)
        assertEquals(listOf("Operating systems", "Algorithms", "Networks", "Operating systems"), classes.map { it.title })
        assertEquals(october(5, 9, 30), classes[0].startsAt)
        assertEquals(october(5, 11), classes[0].endsAt)
        assertEquals("Friday", october(9, 11), classes[3].startsAt)
        assertEquals("B101", classes[0].location)
        assertEquals(1L, classes[0].itemId)
        assertEquals(SampleTimetables.CURRENT_SET_ID, classes[0].timetableId)
        assertNull(classes[1].color)

        // A range inside one day: only what touches it.
        val afternoon = SampleTimetables.occurrences(sets(), october(7, 12), october(7, 18), Zones.seoul)
        assertEquals("11:00–12:30 touches noon", listOf("Algorithms"), afternoon.map { it.title })
        val morning = SampleTimetables.occurrences(sets(), october(7, 6), october(7, 11), Zones.seoul)
        assertTrue("11:00 is when the class starts: a half-open range", morning.isEmpty())
    }

    @Test
    fun aWeekOutsideEverySetsPeriodHasNoClassesAPastSetsWeekHasThePastSets() {
        val august = weekStart.minusSeconds(7 * 86_400L * 9) // 2026-08-03
        val augustEnd = TimeRules.weekStart(august, 1, Zones.seoul)
        assertTrue(SampleTimetables.occurrences(sets(), august, augustEnd, Zones.seoul).isEmpty())

        val may = weekStart.minusSeconds(7 * 86_400L * 22) // 2026-05-04
        val mayEnd = TimeRules.weekStart(may, 1, Zones.seoul)
        val classes = SampleTimetables.occurrences(sets(), may, mayEnd, Zones.seoul)
        assertEquals(listOf("Calculus", "Physics", "Calculus", "Physics"), classes.map { it.title })
        assertEquals("each cell's own room", "Lab 2", classes[1].location)
        assertEquals("C105", classes[3].location)
    }

    @Test
    fun aCellThatEndsAt2400EndsAtTheNextMidnight() {
        val set = sets()[1].copy(items = listOf(TimetableItem(id = 9, timetableId = 1, title = "Night", cells = listOf(TimetableCell(90, 5, 1380, 1440)))))
        val weekEnd = TimeRules.weekStart(weekStart, 1, Zones.seoul)
        val classes = SampleTimetables.occurrences(listOf(set), weekStart, weekEnd, Zones.seoul)
        assertEquals(listOf(october(9, 23)), classes.map { it.startsAt })
        assertEquals(listOf(october(10)), classes.map { it.endsAt })
    }

    // ---------------------------------------------------------------- The server's rules

    @Test
    fun aSetIsCreatedChangedAndDeletedWhatIsNotThereIsA404() {
        val server = FakeTimetableServer(sets())
        val created = server.create(TimetableInput(" Part-time job ", LocalDate.of(2026, 10, 7), LocalDate.of(2027, 2, 7)), now)
        assertTrue(created.id >= 1_000)
        assertEquals("Part-time job", created.name)
        assertTrue(created.items.isEmpty())
        assertEquals("by first day", listOf(3L, 1L, created.id, 2L), server.sets.map { it.id })

        val renamed = server.update(created.id, TimetableInput("Job", LocalDate.of(2026, 1, 1), LocalDate.of(2026, 2, 1)), now)
        assertEquals("Job", renamed.name)
        assertEquals("moved to the front by its new first day", listOf(created.id, 3L, 1L, 2L), server.sets.map { it.id })

        server.delete(created.id)
        assertEquals(3, server.sets.size)
        assertThrows(FakeTimetableServer.Rejection.NotFound::class.java) { server.delete(created.id) }
        assertThrows(FakeTimetableServer.Rejection.NotFound::class.java) {
            server.update(99, TimetableInput("x", LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 2)), now)
        }
    }

    @Test
    fun aSetInputIsCheckedAsTheServerChecksIt() {
        // iOS also refuses "not a day": on Android a date that is not one never decodes, so the body is the 400.
        val cases = listOf(
            Triple("", "2026-09-01" to "2026-12-31", listOf("name")),
            Triple("x".repeat(101), "2026-09-01" to "2026-12-31", listOf("name")),
            Triple("Fall", "2026-12-31" to "2026-09-01", listOf("valid_to")),
            Triple("Fall", "2026-09-01" to "2026-09-01", emptyList()),
            Triple("", "2026-12-31" to "2026-09-01", listOf("name", "valid_to")),
        )
        for ((name, days, keys) in cases) {
            val server = FakeTimetableServer(emptyList())
            try {
                server.create(TimetableInput(name, LocalDate.parse(days.first), LocalDate.parse(days.second)), now)
                assertTrue("$name $days accepted", keys.isEmpty())
            } catch (rejection: FakeTimetableServer.Rejection.Validation) {
                assertEquals("$name $days", keys.toSet(), rejection.details.keys)
            }
        }
    }

    @Test
    fun aClassIsPlacedWithItsCellsInOrderAndNewIdsAChangedOneKeepsItsId() {
        val server = FakeTimetableServer(sets())
        val saturday = item("Rust workshop", listOf(cell(6, 540, 630), cell(2, 600, 690, "Lab")))
        val created = server.createItem(SampleTimetables.CURRENT_SET_ID, saturday)
        assertTrue(created.id >= 1_000)
        assertEquals("by day, then by start", listOf(2, 6), created.cells.map { it.weekday })
        assertEquals(listOf("Lab", null), created.cells.map { it.location })
        assertEquals(2, created.cells.map { it.id }.toSet().size)
        assertTrue(server.sets[1].items.map { it.id }.contains(created.id))

        val replaced = server.replaceItem(created.id, SampleTimetables.CURRENT_SET_ID, item("Rust", listOf(cell(7, 600, 660))))
        assertEquals(created.id, replaced.id)
        assertEquals("Rust", replaced.title)
        assertEquals(1, replaced.cells.size)
        assertTrue(replaced.cells[0].id != created.cells[0].id)

        server.deleteItem(created.id, SampleTimetables.CURRENT_SET_ID)
        assertFalse(server.sets[1].items.map { it.id }.contains(created.id))
        assertThrows(FakeTimetableServer.Rejection.NotFound::class.java) { server.deleteItem(created.id, SampleTimetables.CURRENT_SET_ID) }
        assertThrows(FakeTimetableServer.Rejection.NotFound::class.java) { server.createItem(99, saturday) }
        assertThrows(FakeTimetableServer.Rejection.NotFound::class.java) { server.replaceItem(1, 2, saturday) }
    }

    @Test
    fun cellsOfOneSetNeverOverlapOnADayHalfOpenAndThe409NamesTheCellThatCouldNotGoIn() {
        val server = FakeTimetableServer(sets(originHour = 9))
        val set = SampleTimetables.CURRENT_SET_ID
        // Operating systems is Monday 09:30–11:00.
        assertEquals(FakeTimetableServer.Rejection.Overlap(1, 600, 660), assertThrows(FakeTimetableServer.Rejection.Overlap::class.java) { server.createItem(set, item("x", listOf(cell(1, 600, 660)))) })
        assertEquals(FakeTimetableServer.Rejection.Overlap(1, 540, 571), assertThrows(FakeTimetableServer.Rejection.Overlap::class.java) { server.createItem(set, item("x", listOf(cell(1, 540, 571)))) })
        server.createItem(set, item("before", listOf(cell(1, 480, 570))))
        server.createItem(set, item("after", listOf(cell(1, 660, 720))))
        server.createItem(set, item("another day", listOf(cell(2, 570, 660))))
        server.createItem(2, item("another set", listOf(cell(1, 570, 660))))

        // Two cells of one class that overlap each other: the later one, in the server's order, is the 409.
        assertEquals(
            FakeTimetableServer.Rejection.Overlap(3, 800, 900),
            assertThrows(FakeTimetableServer.Rejection.Overlap::class.java) { server.createItem(set, item("x", listOf(cell(3, 800, 900), cell(3, 780, 810)))) },
        )
        assertFalse("nothing of a refused class is kept", server.sets[1].items.map { it.title }.contains("x"))

        // A moved cell never collides with where it was.
        val moved = server.replaceItem(1, set, item("Operating systems", listOf(cell(1, 600, 660))))
        assertEquals(600, moved.cells[0].startMinute)
        assertEquals(
            FakeTimetableServer.Rejection.Overlap(1, 570, 630),
            assertThrows(FakeTimetableServer.Rejection.Overlap::class.java) { server.replaceItem(2, set, item("Algorithms", listOf(cell(1, 570, 630)))) },
        )
    }

    @Test
    fun aClassInputIsCheckedAsTheServerChecksItWithTheServersKeys() {
        val monday = cell(1, 540, 630)
        val cases: List<Triple<String, Pair<List<TimetableCellInput>, String?>, List<String>>> = listOf(
            Triple("", listOf(monday) to null, listOf("title")),
            Triple("한".repeat(201), listOf(monday) to null, listOf("title")),
            Triple("x", emptyList<TimetableCellInput>() to null, listOf("times")),
            Triple("x", List(15) { monday } to null, listOf("times")),
            Triple("x", listOf(cell(0, 540, 630)) to null, listOf("times[0].weekday")),
            Triple("x", listOf(monday, cell(2, 600, 600)) to null, listOf("times[1]")),
            Triple("x", listOf(cell(1, -1, 630)) to null, listOf("times[0]")),
            Triple("x", listOf(cell(1, 540, 1_441)) to null, listOf("times[0]")),
            Triple("x", listOf(cell(1, 540, 630, "x".repeat(201))) to null, listOf("times[0].location")),
            Triple("x", listOf(monday) to "red", listOf("color")),
            Triple("x", listOf(monday) to "#C9E6F8", emptyList()),
        )
        for ((title, cellsAndColor, keys) in cases) {
            val server = FakeTimetableServer(sets())
            try {
                server.createItem(2, item(title, cellsAndColor.first, cellsAndColor.second))
                assertTrue("$title accepted", keys.isEmpty())
            } catch (rejection: FakeTimetableServer.Rejection.Validation) {
                assertEquals("$title $cellsAndColor", keys.toSet(), rejection.details.keys)
            }
        }
    }

    @Test
    fun textsAreTrimmedAndBlanksBecomeNullAsOnTheServer() {
        val server = FakeTimetableServer(sets())
        val item = server.createItem(2, TimetableItemInput(title = " Rust ", color = " ", location = "  ", memo = " notes ", cells = listOf(cell(1, 540, 630, " "))))
        assertEquals("Rust", item.title)
        assertNull(item.color)
        assertNull(item.location)
        assertEquals("notes", item.memo)
        assertNull(item.cells[0].location)
    }

    // ---------------------------------------------------------------- Through the fake server

    @Test
    fun theTimetableOperationsAnswerOverHttpAndTheAgendasClassesFollowAWrite() = runTest {
        val server = FakeServerInterceptor(now = now, zone = Zones.seoul)
        val api = fakeServerApi(server, FakeServerInterceptor.SESSION_TOKEN)
        assertEquals(listOf(3L, 1L, 2L), apiCall { api.listTimetables() }.getOrThrow().map { it.id })

        val weekEnd = TimeRules.weekStart(weekStart, 1, Zones.seoul)
        suspend fun classTitles(): List<String> =
            apiCall { api.getAgenda(weekStart, weekEnd) }.getOrThrow().items.filterIsInstance<ClassOccurrence>().map { it.title }
        assertEquals(listOf("Operating systems", "Algorithms", "Networks", "Operating systems"), classTitles())

        val created = apiCall { api.createTimetableItem(1, item("Rust workshop", listOf(cell(6, 540, 630)))) }.getOrThrow()
        assertEquals("Rust workshop", created.title)
        assertTrue(classTitles().contains("Rust workshop"))

        // The same cell again: a 409 whose details are the cell, as the app reads them.
        assertEquals(
            ApiResult.Failure(ApiFailure.Overlap(CellTime(6, 540, 630))),
            apiCall { api.createTimetableItem(1, item("Twice", listOf(cell(6, 540, 630)))) },
        )

        assertEquals(ApiResult.Success(Unit, 204), apiCallNoBody { api.deleteTimetableItem(1, created.id) })
        assertFalse(classTitles().contains("Rust workshop"))

        // A 400 as the app reads it.
        assertEquals(
            ApiResult.Failure(ApiFailure.Validation(mapOf("name" to "must be 1 to 100 characters"))),
            apiCall { api.createTimetable(TimetableInput("", LocalDate.of(2026, 1, 1), LocalDate.of(2026, 2, 1))) },
        )
        assertEquals(ApiResult.Failure(ApiFailure.NotFound), apiCallNoBody { api.deleteTimetable(99) })
    }

    @Test
    fun eachAccountHasItsOwnSets() = runTest {
        val server = FakeServerInterceptor(now = now, zone = Zones.seoul)
        val student = fakeServerApi(server, FakeServerInterceptor.SESSION_TOKEN)
        val demo = fakeServerApi(server, FakeServerInterceptor.DEMO_SESSION_TOKEN)
        apiCall { student.createTimetable(TimetableInput("Student's", LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 31))) }.getOrThrow()
        assertEquals(4, apiCall { student.listTimetables() }.getOrThrow().size)
        assertEquals(3, apiCall { demo.listTimetables() }.getOrThrow().size)
    }

    @Test
    fun theSampleWeeksConflictsComeFromTheClassesWithoutTheClassThereIsNone() {
        val full = SampleAgenda.items(weekStart = weekStart, zone = Zones.seoul)
        val evaluation = full.first { it.kind == AgendaItem.Kind.EVALUATION && it.hasConflict }
        assertEquals(listOf("Operating systems"), evaluation.conflicts.map { it.title })
        assertEquals(com.slotremind.app.model.ConflictRef.Kind.CLASS_OCCURRENCE, evaluation.conflicts[0].kind)
        assertEquals(1L, evaluation.conflicts[0].id)

        val sets = sets().map { set -> if (set.id == SampleTimetables.CURRENT_SET_ID) set.copy(items = set.items.filter { it.title != "Operating systems" }) else set }
        val without = SampleAgenda.week(weekStart, 9, Zones.seoul, SampleAgenda.Variant.FULL, timetables = sets)
        assertEquals(2, without.count { it.kind == AgendaItem.Kind.CLASS_OCCURRENCE })
        assertTrue(without.filterIsInstance<Evaluation>().all { !it.hasConflict })
        assertTrue("the event's conflict stays", without.any { it.kind == AgendaItem.Kind.SLOT_WINDOW && it.hasConflict })
    }
}
