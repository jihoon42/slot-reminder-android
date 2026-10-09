package com.slotremind.app.features.timetable

import com.slotremind.app.model.ApiFailure
import com.slotremind.app.model.CellTime
import com.slotremind.app.support.XmlStrings
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * iOS `TimetableFormErrorsTests`: where a failed save is said in the class editor and the timetable sheet
 * (docs/app-ios.md §4, §5.5): the 409's cell, the 400's keys, everything else over the form; and what an edit takes away.
 */
class TimetableFormErrorsTest {
    private val strings = XmlStrings.en

    /** Two cells: Wednesday and Thursday 10:00–11:30, as the sample's Algorithms with a time added. */
    private val draft = TimetableItemDraft.of(TimetableItemDraftTest.set.items[1]).addCell()

    private val thursday = CellTime(weekday = 4, startMinute = 600, endMinute = 690)

    // 409

    @Test
    fun a409GoesUnderEveryCellWithTheDayAndTimesItNames() {
        val errors = ItemFormErrors.of(ApiFailure.Overlap(thursday), draft)
        assertEquals(mapOf(1 to listOf(FormIssue.Overlap)), errors.cells)
        assertTrue(errors.general.isEmpty())
        assertEquals(ItemFormErrors.Place.Cell(1), errors.firstPlace(draft))

        val twins = draft.updateCell(0) { it.copy(time = thursday) }
        assertEquals(mapOf(0 to listOf(FormIssue.Overlap), 1 to listOf(FormIssue.Overlap)), ItemFormErrors.of(ApiFailure.Overlap(thursday), twins).cells)
    }

    @Test
    fun a409ThatNamesNoCellOfTheFormOrNoCellAtAllIsALineOverTheForm() {
        val elsewhere = ItemFormErrors.of(ApiFailure.Overlap(CellTime(5, 600, 690)), draft)
        assertEquals(listOf(FormIssue.Overlap), elsewhere.general)
        assertTrue(elsewhere.cells.isEmpty())
        val nameless = ItemFormErrors.of(ApiFailure.Overlap(null), draft)
        assertEquals(listOf(FormIssue.Overlap), nameless.general)
        assertEquals(ItemFormErrors.Place.General, nameless.firstPlace(draft))
        assertEquals(ApiFailure.Overlap(null).message(strings), FormIssue.Overlap.message(strings))
    }

    // 400

    @Test
    fun theServersKeysGoToTheirFieldsAndCellsTheFormsOwnWordsNotTheServers() {
        val cases: List<Triple<Map<String, String>, ItemFormErrors.Place, FormIssue>> = listOf(
            Triple(mapOf("title" to "must be 1 to 200 characters"), ItemFormErrors.Place.Title, FormIssue.TitleTooLong),
            Triple(mapOf("memo" to "at most 2000 characters"), ItemFormErrors.Place.Memo, FormIssue.MemoTooLong),
            Triple(mapOf("color" to "must look like #RRGGBB"), ItemFormErrors.Place.Color, FormIssue.ColorRejected),
            Triple(mapOf("times" to "must have 1 to 14 cells"), ItemFormErrors.Place.Times, FormIssue.CellCount),
            Triple(mapOf("times[1]" to "end_minute must be greater than start_minute"), ItemFormErrors.Place.Cell(1), FormIssue.TimeRejected),
            Triple(mapOf("times[0].weekday" to "must be 1 (Monday) to 7 (Sunday)"), ItemFormErrors.Place.Cell(0), FormIssue.TimeRejected),
            Triple(mapOf("times[1].location" to "at most 200 characters"), ItemFormErrors.Place.Cell(1), FormIssue.LocationTooLong),
        )
        for ((details, place, issue) in cases) {
            val errors = ItemFormErrors.of(ApiFailure.Validation(details), draft)
            assertTrue("$details", errors.general.isEmpty())
            assertEquals("$details", place, errors.firstPlace(draft))
            when (place) {
                ItemFormErrors.Place.Title -> assertEquals(issue, errors.title)
                ItemFormErrors.Place.Memo -> assertEquals(issue, errors.memo)
                ItemFormErrors.Place.Color -> assertEquals(issue, errors.color)
                ItemFormErrors.Place.Times -> assertEquals(issue, errors.times)
                is ItemFormErrors.Place.Cell -> assertEquals(mapOf(place.id to listOf(issue)), errors.cells)
                ItemFormErrors.Place.General -> error("not a field")
            }
            assertFalse("the server's text is not shown", "must" in issue.message(strings))
        }
    }

    @Test
    fun theClasssLocationIsTheOneEveryCellSharesSoItsKeyGoesUnderEveryCell() {
        val errors = ItemFormErrors.of(ApiFailure.Validation(mapOf("location" to "at most 200 characters")), draft)
        assertEquals(mapOf(0 to listOf(FormIssue.LocationTooLong), 1 to listOf(FormIssue.LocationTooLong)), errors.cells)
    }

    @Test
    fun aKeyTheFormHasNoPlaceForOrNoKeysAtAllIsALineOverTheFormKnownKeysStillLand() {
        val unknownFailure = ApiFailure.Validation(mapOf("body" to "invalid JSON body"))
        val unknown = ItemFormErrors.of(unknownFailure, draft)
        assertEquals(listOf(FormIssue.Failure(unknownFailure)), unknown.general)
        assertNull(unknown.title)
        assertTrue(unknown.cells.isEmpty())

        val outOfRange = ItemFormErrors.of(ApiFailure.Validation(mapOf("times[7]" to "x")), draft)
        assertEquals(1, outOfRange.general.size)
        assertTrue(outOfRange.cells.isEmpty())

        val mixed = ItemFormErrors.of(ApiFailure.Validation(mapOf("title" to "x", "mystery" to "y")), draft)
        assertEquals(FormIssue.TitleTooLong, mixed.title)
        assertEquals(1, mixed.general.size)

        val emptyFailure = ApiFailure.Validation(emptyMap())
        assertEquals(listOf(FormIssue.Failure(emptyFailure)), ItemFormErrors.of(emptyFailure, draft).general)
    }

    @Test
    fun the400FixtureLandsOnItsTitleAndItsCells() {
        val details = mapOf("title" to "x", "times[1]" to "y", "times[0].location" to "z")
        val errors = ItemFormErrors.of(ApiFailure.Validation(details), draft)
        assertEquals(FormIssue.TitleTooLong, errors.title)
        assertEquals(mapOf(0 to listOf(FormIssue.LocationTooLong), 1 to listOf(FormIssue.TimeRejected)), errors.cells)
        assertEquals(ItemFormErrors.Place.Title, errors.firstPlace(draft))
    }

    @Test
    fun cellKeysAreReadExactly() {
        val cases: List<Pair<String, ItemFormErrors.CellKey?>> = listOf(
            "times[0]" to ItemFormErrors.CellKey(0, null), "times[13].location" to ItemFormErrors.CellKey(13, "location"),
            "times[2].weekday" to ItemFormErrors.CellKey(2, "weekday"),
            "times[]" to null, "times[x]" to null, "times[1" to null, "times[1]." to null, "times[-1]" to null,
            "times" to null, "time[1]" to null, "times[1]x" to null,
        )
        for ((key, expected) in cases) {
            assertEquals(key, expected, ItemFormErrors.cellKey(key))
        }
    }

    // Other failures

    @Test
    fun whatIsNotAboutAFieldIsALineOverTheFormInTheAppsWords() {
        val failures = listOf(ApiFailure.NotFound, ApiFailure.Network, ApiFailure.ServerError, ApiFailure.UnexpectedResponse(503), ApiFailure.RateLimited)
        for (failure in failures) {
            val errors = ItemFormErrors.of(failure, draft)
            assertEquals("$failure", listOf(FormIssue.Failure(failure)), errors.general)
            assertEquals("$failure", ItemFormErrors.Place.General, errors.firstPlace(draft))
            assertEquals("$failure", failure.message(strings), FormIssue.Failure(failure).message(strings))
        }
    }

    @Test
    fun a404SaysItWasAlreadyDeleted() {
        assertEquals("This was already deleted.", FormIssue.Failure(ApiFailure.NotFound).message(strings))
    }

    // After an edit

    @Test
    fun anEditTakesAwayWhatWasSaidAboutWhatItTouchedAndTheLinesOverTheForm() {
        val errors = ItemFormErrors.of(ApiFailure.Validation(mapOf("title" to "x", "memo" to "y", "times[1].location" to "z")), draft)
            .copy(general = listOf(FormIssue.Failure(ApiFailure.Network)))

        val edited = draft.copy(title = "Algorithms II")
        var left = errors.remaining(draft, edited)
        assertNull(left.title)
        assertEquals(FormIssue.MemoTooLong, left.memo)
        assertTrue(left.general.isEmpty())
        assertEquals(mapOf(1 to listOf(FormIssue.LocationTooLong)), left.cells)

        val relocated = edited.updateCell(1) { it.copy(location = "Lab") }
        left = left.remaining(edited, relocated)
        assertTrue(left.cells.isEmpty())
        assertEquals("untouched", FormIssue.MemoTooLong, left.memo)

        assertEquals("no change, nothing taken away", left, left.remaining(relocated, relocated))
    }

    @Test
    fun aCellsOverlapGoesWithAnyChangeOfAnyCellsTimeAndWithTheCellItself() {
        val errors = ItemFormErrors.of(ApiFailure.Overlap(thursday), draft)

        val otherMoved = draft.updateCell(0) { it.copy(time = it.time.copy(startMinute = 540)) }
        assertTrue(errors.remaining(draft, otherMoved).cells.isEmpty())

        val relocated = draft.updateCell(1) { it.copy(location = "Lab") }
        assertEquals("a room does not move a cell", mapOf(1 to listOf(FormIssue.Overlap)), errors.remaining(draft, relocated).cells)

        val removed = draft.removeCell(1)
        assertTrue(errors.remaining(draft, removed).cells.isEmpty())

        val added = draft.addCell()
        val left = errors.remaining(draft, added)
        assertEquals("a cell added leaves the others' times as they were", mapOf(1 to listOf(FormIssue.Overlap)), left.cells)
        assertNull(left.times)
    }

    @Test
    fun theCountOfCellsIsSaidAgainOnlyUntilACellIsAddedOrRemoved() {
        val errors = ItemFormErrors(times = FormIssue.CellCount)
        assertEquals(FormIssue.CellCount, errors.remaining(draft, draft.copy(title = "x")).times)
        assertNull(errors.remaining(draft, draft.addCell()).times)
    }

    // The timetable sheet

    @Test
    fun theSheetsKeysNameAndTheLastDayADateTheServerCouldNotReadIsNoFields() {
        assertEquals(FormIssue.NameTooLong, SetFormErrors.of(ApiFailure.Validation(mapOf("name" to "x"))).name)
        assertEquals(FormIssue.PeriodReversed, SetFormErrors.of(ApiFailure.Validation(mapOf("valid_to" to "x"))).period)
        val unreadable = SetFormErrors.of(ApiFailure.Validation(mapOf("valid_from" to "x")))
        assertEquals(1, unreadable.general.size)
        assertNull(unreadable.name)
        assertNull(unreadable.period)
        assertEquals(listOf(FormIssue.Failure(ApiFailure.Network)), SetFormErrors.of(ApiFailure.Network).general)
        assertEquals(listOf(FormIssue.Failure(ApiFailure.NotFound)), SetFormErrors.of(ApiFailure.NotFound).general)
        assertTrue(SetFormErrors().isEmpty)

        val draft = TimetableSetDraft.newFrom(LocalDate.of(2026, 10, 7))
        val errors = SetFormErrors.of(ApiFailure.Validation(mapOf("name" to "x", "valid_to" to "y"))).copy(general = listOf(FormIssue.Failure(ApiFailure.Network)))
        val renamed = draft.copy(name = "Fall")
        val left = errors.remaining(draft, renamed)
        assertNull(left.name)
        assertEquals(FormIssue.PeriodReversed, left.period)
        assertTrue(left.general.isEmpty())
        val moved = renamed.copy(validTo = renamed.validTo.plusDays(1))
        assertTrue(left.remaining(renamed, moved).isEmpty)
    }

    @Test
    fun everyIssueHasWordsOfItsOwn() {
        val issues = listOf(
            FormIssue.NameMissing, FormIssue.NameTooLong, FormIssue.PeriodReversed, FormIssue.TitleMissing, FormIssue.TitleTooLong,
            FormIssue.MemoTooLong, FormIssue.LocationTooLong, FormIssue.ColorRejected, FormIssue.CellCount, FormIssue.EndNotAfterStart,
            FormIssue.TimeRejected, FormIssue.Overlap,
        )
        val messages = issues.map { it.message(strings) }
        assertEquals(issues.size, messages.toSet().size)
        assertTrue(messages.all { it.isNotEmpty() })
        assertNotEquals(FormIssue.StartRejected.message(strings), FormIssue.AllDayRejected.message(strings))
    }
}
