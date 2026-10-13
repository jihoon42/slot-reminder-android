package com.slotremind.app.features.timetable

import com.slotremind.app.model.CellTime
import com.slotremind.app.model.Timetable
import com.slotremind.app.model.TimetableCell
import com.slotremind.app.model.TimetableInput
import com.slotremind.app.model.TimetableItem
import com.slotremind.app.ui.theme.Palette
import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * iOS `TimetableItemDraftTests`: the class editor's form logic (docs/app-ios.md §4) as tables: minutes and the picker,
 * what is checked before a save, how locations move between the class and its cells, which colour a new class gets,
 * what "Add time" adds. The draft is a value here: an edit gives a new one.
 */
class TimetableItemDraftTest {
    companion object {
        fun item(id: Long, title: String, color: String?, location: String?, memo: String? = null, cells: List<CellSpec>): TimetableItem =
            TimetableItem(
                id = id, timetableId = 12, title = title, color = color, location = location, memo = memo,
                cells = cells.mapIndexed { index, cell -> TimetableCell(index.toLong(), cell.weekday, cell.start, cell.end, cell.location) },
            )

        data class CellSpec(val weekday: Int, val start: Int, val end: Int, val location: String? = null)

        val set = Timetable(
            id = 12, name = "Fall semester", validFrom = LocalDate.of(2026, 9, 1), validTo = LocalDate.of(2026, 12, 20),
            items = listOf(
                item(31, "Operating systems", "#C9E6F8", "B101", cells = listOf(CellSpec(1, 540, 630))),
                item(32, "Algorithms", null, "A204", cells = listOf(CellSpec(3, 600, 690))),
            ),
            createdAt = Instant.EPOCH, updatedAt = Instant.EPOCH,
        )
    }

    // The timetable's days (Android: the two date pickers set them one at a time)

    @Test
    fun aFirstDayMovedPastTheLastTakesItAlong() {
        val draft = TimetableSetDraft(name = "Fall", validFrom = LocalDate.of(2026, 9, 1), validTo = LocalDate.of(2026, 12, 20))
        assertEquals(LocalDate.of(2026, 12, 20), draft.movingFirstDay(LocalDate.of(2026, 10, 1)).validTo)
        val moved = draft.movingFirstDay(LocalDate.of(2027, 1, 5))
        assertEquals(LocalDate.of(2027, 1, 5), moved.validFrom)
        assertEquals(LocalDate.of(2027, 1, 5), moved.validTo)
        assertTrue(moved.localErrors.period == null)
    }

    // Minutes and the picker

    @Test
    fun minutesAfterMidnightBecomeThePickersTimeAndComeBackOnTheQuarterHour() {
        val cases = listOf(
            Triple(0, false, 0), Triple(540, false, 540), Triple(1425, false, 1425), Triple(0, true, 1440), Triple(1440, true, 1440), Triple(630, true, 630),
        )
        for ((minute, isEnd, expected) in cases) {
            val (hour, minuteOfHour) = QuarterHour.shown(minute)
            assertEquals("$minute, end $isEnd", expected, QuarterHour.snap(hour * 60 + minuteOfHour, isEnd))
        }
    }

    @Test
    fun thePickersTimeIsTheMinutesOfTheDayWith2400ShownAs0000() {
        assertEquals(9 to 0, QuarterHour.shown(540))
        assertEquals(0 to 0, QuarterHour.shown(1440))
        assertEquals(10 to 30, QuarterHour.shown(630))
    }

    @Test
    fun aTimeOffTheQuarterHourSnapsDownSecondsAndDaysAreDropped() {
        // The iOS table is in fractional minutes; the picker gives whole ones, so 559.9 is 559.
        val cases = listOf(
            Triple(550, false, 540), Triple(559, false, 555), Triple(560, false, 555), Triple(1439, false, 1425),
            Triple(10, true, 1440), Triple(-15, false, 1425), Triple(1515, false, 75),
        )
        for ((minutes, isEnd, expected) in cases) {
            assertEquals("$minutes, end $isEnd", expected, QuarterHour.snap(minutes, isEnd))
        }
    }

    // New and existing classes

    @Test
    fun aNewClassHasOneMondayMorningCellAndTheFirstColourTheSetDoesNotUse() {
        val draft = TimetableItemDraft.newIn(set)
        assertTrue(draft.title.isEmpty() && draft.memo.isEmpty())
        assertEquals(listOf(TimetableItemDraft.FIRST_CELL), draft.cells.map { it.time })
        assertTrue(draft.cells[0].location.isEmpty())
        assertEquals("rose: the set uses sky and no colour", ColorChoice.PaletteEntry(0), draft.color)
        assertEquals(Palette[0].hex, draft.input.color)
    }

    @Test
    fun theNextDefaultColourIsTheFirstUnusedOneWhateverTheCaseOfTheUsedHexesOrTheFirst() {
        val wholePalette: List<String?> = Palette.map { it.hex }
        val cases: List<Pair<List<String?>, Int>> = listOf(
            emptyList<String?>() to 0,
            listOf<String?>("#FBD5DC") to 1,
            listOf("#fbd5dc", "#FFDCC2", null, "#123456") to 2,
            wholePalette to 0,
            wholePalette.dropLast(1) to 7,
        )
        for ((used, expected) in cases) {
            assertEquals("$used", expected, TimetableItemDraft.nextPaletteIndex(used))
        }
    }

    @Test
    fun anExistingClassFillsTheFormEachCellShowingTheClasssLocationWhenItHasNoneOfItsOwn() {
        val item = item(31, "Operating systems", "#c9e6f8", "B101", memo = "Lab sheet", cells = listOf(CellSpec(1, 540, 630), CellSpec(3, 540, 630, "B102")))
        val draft = TimetableItemDraft.of(item)
        assertEquals("Operating systems", draft.title)
        assertEquals("Lab sheet", draft.memo)
        assertEquals("the stored hex in lower case is still the sky palette entry", ColorChoice.PaletteEntry(6), draft.color)
        assertEquals(listOf("B101", "B102"), draft.cells.map { it.location })
        assertEquals(listOf(0, 1), draft.cells.map { it.id })
        assertFalse(draft.differs(TimetableItemDraft.of(item)))
    }

    @Test
    fun aColourOutsideThePaletteIsKeptAndSentBackAsItCameUnlessTheUserPicksAnother() {
        val item = item(1, "x", "#123456", null, cells = listOf(CellSpec(1, 540, 630)))
        var draft = TimetableItemDraft.of(item)
        assertEquals(ColorChoice.Other("#123456"), draft.color)
        assertEquals("#123456", draft.input.color)
        draft = draft.copy(color = ColorChoice.PaletteEntry(3))
        assertEquals("#E1EFB5", draft.input.color)
        draft = draft.copy(color = ColorChoice.Standard)
        assertNull(draft.input.color)
        assertNull("an index the palette does not have", ColorChoice.PaletteEntry(99).hex)
    }

    // Cells

    @Test
    fun theNextCellIsTheLastOneADayLaterSundayWrappingToMondayTheFirstCellWhenThereIsNone() {
        val cases: List<Pair<CellTime?, CellTime>> = listOf(
            null to CellTime(1, 540, 630),
            CellTime(3, 600, 690) to CellTime(4, 600, 690),
            CellTime(7, 0, 1440) to CellTime(1, 0, 1440),
        )
        for ((last, expected) in cases) {
            assertEquals("$last", expected, TimetableItemDraft.cellAfter(last))
        }
    }

    @Test
    fun cellsAreAddedUpToFourteenWithTheLastOnesLocationAndRemovedDownToOne() {
        var draft = TimetableItemDraft.newIn(set).updateCell(0) { it.copy(location = "B101") }
        assertFalse(draft.canRemoveCell)
        draft = draft.removeCell(0)
        assertEquals("the only cell stays", 1, draft.cells.size)

        repeat(20) { draft = draft.addCell() }
        assertEquals(TimetableItemDraft.MAX_CELLS, draft.cells.size)
        assertFalse(draft.canAddCell)
        assertEquals("ids stay unique", draft.cells.size, draft.cells.map { it.id }.toSet().size)
        assertEquals(2, draft.cells[1].time.weekday)
        assertEquals("B101", draft.cells[1].location)
        assertEquals("a week later it is Monday again", 1, draft.cells[7].time.weekday)

        val removed = draft.cells[3].id
        draft = draft.removeCell(removed)
        assertEquals(13, draft.cells.size)
        assertFalse(draft.cells.any { it.id == removed })
        assertTrue(draft.canAddCell)
        draft = draft.addCell()
        assertEquals("a new id, not a reused one", 14, draft.cells.last().id)
    }

    // What is sent

    @Test
    fun aLocationEveryCellSharesIsTheClasssDifferentOnesStayOnTheCellsBlanksAreNull() {
        var draft = TimetableItemDraft.newIn(set).copy(title = "Networks").addCell()
        draft = draft.updateCell(0) { it.copy(location = " B102 ") }.updateCell(1) { it.copy(location = "B102") }
        var input = draft.input
        assertEquals("B102", input.location)
        assertEquals(listOf(null, null), input.cells.map { it.location })

        draft = draft.updateCell(1) { it.copy(location = "Lab 2") }
        input = draft.input
        assertNull(input.location)
        assertEquals(listOf("B102", "Lab 2"), input.cells.map { it.location })

        draft = draft.updateCell(1) { it.copy(location = "  ") }
        input = draft.input
        assertNull("one has a room and one has none: they differ", input.location)
        assertEquals(listOf("B102", null), input.cells.map { it.location })

        draft = draft.updateCell(0) { it.copy(location = "") }
        input = draft.input
        assertNull(input.location)
        assertEquals(listOf(null, null), input.cells.map { it.location })
    }

    @Test
    fun theInputIsTrimmedAsTheServerTrimsAndEmptyTextsAreLeftOut() {
        var draft = TimetableItemDraft.newIn(set).copy(title = "　 Networks \n", memo = " \t")
        val input = draft.input
        assertEquals("Networks", input.title)
        assertNull(input.memo)
        assertEquals(draft.cells.map { it.time }, input.cells.map { it.time })
        draft = draft.copy(memo = " Bring cables ")
        assertEquals("Bring cables", draft.input.memo)
    }

    @Test
    fun whatWasOpenedIsNotAChangeWhatDiffersFromItIs() {
        val original = TimetableItemDraft.of(set.items[0])
        assertFalse(original.differs(original))
        assertTrue(original.copy(title = original.title + " ").differs(original))
        assertTrue(original.updateCell(0) { it.copy(time = it.time.copy(endMinute = it.time.endMinute + 15)) }.differs(original))
        val added = original.addCell()
        assertFalse("a cell added and taken away again is no change", added.removeCell(added.cells[1].id).differs(original))
    }

    // Checked before sending

    @Test
    fun aCompleteClassPasses() {
        val draft = TimetableItemDraft.newIn(set).copy(title = "Networks")
        assertTrue(draft.localErrors.isEmpty)
        assertEquals(ItemFormErrors(), draft.localErrors)
    }

    @Test
    fun theTitleIsRequiredAndBoundedTheBoundCountedInUnicodeScalarsOfTheTrimmedText() {
        val latin200 = "a".repeat(200)
        val hangul200 = "한".repeat(200) // 600 bytes, 200 scalars
        val flags100 = "🇰🇷".repeat(100) // 100 characters, 200 scalars
        val cases: List<Pair<String, FormIssue?>> = listOf(
            "" to FormIssue.TitleMissing,
            "   \n" to FormIssue.TitleMissing,
            latin200 to null,
            " $latin200 " to null,
            "${latin200}a" to FormIssue.TitleTooLong,
            hangul200 to null,
            "${hangul200}한" to FormIssue.TitleTooLong,
            flags100 to null,
            "${flags100}🇰🇷" to FormIssue.TitleTooLong,
        )
        for ((title, expected) in cases) {
            assertEquals("'${title.take(12)}…' (${title.length})", expected, TimetableItemDraft.newIn(set).copy(title = title).localErrors.title)
        }
    }

    @Test
    fun notesAndLocationsAreBoundedTheSameWay() {
        var draft = TimetableItemDraft.newIn(set).copy(title = "x", memo = "메".repeat(2000)).updateCell(0) { it.copy(location = "장".repeat(200)) }
        assertTrue(draft.localErrors.isEmpty)
        draft = draft.copy(memo = draft.memo + "모").updateCell(0) { it.copy(location = it.location + "소") }
        val errors = draft.localErrors
        assertEquals(FormIssue.MemoTooLong, errors.memo)
        assertEquals(mapOf(0 to listOf(FormIssue.LocationTooLong)), errors.cells)
    }

    @Test
    fun aCellEndsAfterItStarts() {
        val cases = listOf(Triple(540, 630, false), Triple(0, 1440, false), Triple(1425, 1440, false), Triple(600, 600, true), Triple(630, 540, true))
        for ((start, end, isWrong) in cases) {
            val draft = TimetableItemDraft.newIn(set).copy(title = "x").updateCell(0) { it.copy(time = CellTime(1, start, end)) }
            assertEquals("$start–$end", if (isWrong) listOf(FormIssue.EndNotAfterStart) else null, draft.localErrors.cells[0])
        }
    }

    @Test
    fun severalThingsWrongAreAllSaidEachInItsPlace() {
        var draft = TimetableItemDraft.newIn(set).addCell()
        draft = draft.updateCell(1) { it.copy(time = it.time.copy(endMinute = it.time.startMinute), location = "x".repeat(201)) }
        val errors = draft.localErrors
        assertEquals(FormIssue.TitleMissing, errors.title)
        assertEquals(mapOf(1 to listOf(FormIssue.EndNotAfterStart, FormIssue.LocationTooLong)), errors.cells)
        assertNull(errors.times)
        assertTrue(errors.general.isEmpty())
        assertEquals(ItemFormErrors.Place.Title, errors.firstPlace(draft))
    }

    // The set's sheet

    @Test
    fun aNewSetRunsFromTodayForFourMonthsAndIsCheckedLikeAClass() {
        val today = LocalDate.of(2026, 10, 31)
        var draft = TimetableSetDraft.newFrom(today)
        assertEquals(today, draft.validFrom)
        assertEquals(LocalDate.of(2027, 2, 28), draft.validTo)
        assertEquals(FormIssue.NameMissing, draft.localErrors.name)
        draft = draft.copy(name = " Part-time job ")
        assertTrue(draft.localErrors.isEmpty)
        assertEquals(TimetableInput("Part-time job", today, draft.validTo), draft.input)
        draft = draft.copy(name = "한".repeat(101))
        assertEquals(FormIssue.NameTooLong, draft.localErrors.name)
        draft = draft.copy(name = "x", validTo = today)
        assertTrue("a set may end on the day it starts", draft.localErrors.isEmpty)
        draft = draft.copy(validTo = today.minusDays(1))
        assertEquals(FormIssue.PeriodReversed, draft.localErrors.period)
        assertEquals("Fall semester", TimetableSetDraft.of(set).name)
    }
}
