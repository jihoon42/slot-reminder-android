package com.slotremind.app.features.week

import com.slotremind.app.model.AgendaItem
import com.slotremind.app.model.PersonalEvent
import com.slotremind.app.support.Zones
import com.slotremind.app.support.october
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * iOS `WeekGridMetricsTests`: the drawing rules of docs/design.md §4.2, §4.3 and §5 as tables: where a block goes,
 * how many lines it holds, how tall it is to the finger, what the all-day strip shows and where the grid first scrolls
 * to. The iOS tables are at 375 pt; the arithmetic is the same at 360 dp, the Android base width.
 */
class WeekGridMetricsTest {
    /** The iOS base width: the whole day, as the grid draws it. */
    private val narrow = WeekGridMetrics(width = 375f)

    /** `(375 − 34) / 7`. */
    private val narrowColumn = 341f / 7

    /** An event on a day of October 2026: 10:00–11:00, or the whole day. */
    private fun event(id: Long, allDay: Boolean = false, day: Int = 9): AgendaItem {
        val start = if (allDay) october(day) else october(day, 10)
        val end = if (allDay) october(day + 1) else october(day, 11)
        return PersonalEvent(id = id, title = "Event $id", startsAt = start, endsAt = end, isAllDay = allDay, location = null, memo = null, color = null)
    }

    private fun block(lane: Int = 0, laneCount: Int = 1, overlay: Boolean = false, day: Int = 0, start: Int = 540, end: Int = 600) =
        WeekLayout.Block(
            id = "test#$day", item = event(1), dayIndex = day, yStart = start, yEnd = end, lane = lane, laneCount = laneCount,
            isOverlay = overlay, hasConflict = overlay, continues = false, isContinuation = false,
        )

    private fun assertClose(message: String, expected: Float, actual: Float) {
        assertTrue("$message: expected $expected, was $actual", abs(expected - actual) < 0.001f)
    }

    // Columns and the axis

    @Test
    fun sevenColumnsShareTheWidthLeftOfThe34DpTimeAxis() {
        assertClose("column", narrowColumn, narrow.columnWidth)
        assertClose("columns", 341f, narrow.columnsWidth)
        assertEquals(0f, narrow.columnX(0))
        assertClose("Sunday", 6 * narrowColumn, narrow.columnX(6))
        assertEquals("never negative", 0f, WeekGridMetrics(width = 20f, axisStart = 480, axisEnd = 1320).columnWidth)
    }

    @Test
    fun oneMinuteIsOneDpDownTheAxisAfterTheTopMargin() {
        val cases = listOf(
            Triple(480, 480, 8f), Triple(480, 540, 68f), Triple(480, 1320, 848f), Triple(360, 480, 128f), Triple(0, 0, 8f), Triple(0, 1440, 1448f),
        )
        for ((axisStart, minute, expected) in cases) {
            assertEquals("axis from $axisStart, minute $minute", expected, WeekGridMetrics(375f, axisStart, 1440).y(minute))
        }
    }

    @Test
    fun theContentIsAsTallAsTheAxisPlusAMarginAtEachEnd() {
        assertEquals((1440 + 2 * 8).toFloat(), narrow.contentHeight)
        assertEquals((1080 + 2 * 8).toFloat(), WeekGridMetrics(375f, 360, 1440).contentHeight)
    }

    // Text

    @Test
    fun aBlockShowsNoTextUnder15DpOneLineUnder30DpTwoFrom30Dp() {
        val cases = listOf(1f to 0, 14f to 0, 15f to 1, 29f to 1, 30f to 2, 45f to 2, 120f to 2)
        for ((height, lines) in cases) {
            assertEquals("$height dp", lines, WeekGridMetrics.textLineCount(height))
        }
    }

    @Test
    fun textSits3DpFromTheTopOrAsFarAsTheLinesLeaveRoom() {
        val cases = listOf(
            Triple(15f, 1, 1f), Triple(16f, 1, 1.5f), Triple(19f, 1, 3f), Triple(29f, 1, 3f), Triple(30f, 2, 2f), Triple(32f, 2, 3f),
            Triple(60f, 2, 3f), Triple(12f, 1, 0f),
        )
        for ((height, lines, expected) in cases) {
            assertEquals("$height dp, $lines lines", expected, WeekGridMetrics.textTopPadding(height, lines))
        }
    }

    @Test
    fun textIsCutWithAnEllipsisUnlessTheBlockIsTooNarrowForALetterAndAnEllipsis() {
        assertFalse("a whole column", WeekGridMetrics.clipsText(narrowColumn - 1))
        assertTrue("one of two lanes at 375", WeekGridMetrics.clipsText((narrowColumn - 1) / 2 - 1))
        assertFalse(WeekGridMetrics.clipsText(34f))
        assertTrue(WeekGridMetrics.clipsText(33.9f))
    }

    // Blocks

    @Test
    fun aBlockThatOverlapsNothingFillsItsColumnUpToThe1DpGapAtTheHeightOfItsMinutes() {
        val frame = narrow.frame(block(day = 2, start = 570, end = 615))
        assertClose("x", 2 * narrowColumn, frame.x)
        assertClose("width", narrowColumn - 1, frame.width)
        assertEquals(578f, frame.y)
        assertEquals(45f, frame.height)
    }

    @Test
    fun a42ItemSits2DpInsideItsColumnOnBothSidesAndOnlyThere() {
        val frame = narrow.frame(block(overlay = true, day = 1, start = 540, end = 570))
        assertClose("x", narrowColumn + 2, frame.x)
        assertClose("width", narrowColumn - 1 - 4, frame.width)
        assertEquals("the top is the start time, not inset", 548f, frame.y)
        assertEquals("the height is the length, not inset", 30f, frame.height)
    }

    @Test
    fun twoLanesShareA375DpScreensColumn24DpEachIsStillMoreThan20() {
        assertTrue(narrow.splitsLanes(2))
        val laneWidth = (narrowColumn - 1) / 2
        val first = narrow.frame(block(lane = 0, laneCount = 2))
        val second = narrow.frame(block(lane = 1, laneCount = 2))
        assertEquals(0f, first.x)
        assertClose("a 1 dp gap before the next lane", laneWidth - 1, first.width)
        assertClose("second x", laneWidth, second.x)
        assertClose("the last lane ends where a lone block would", laneWidth, second.width)
        assertClose("second maxX", narrowColumn - 1, second.maxX)
    }

    @Test
    fun threeLanesWouldBe16DpEachTheLanesAreIgnoredAndTheBlocksCascade2DpFurtherInPerLane() {
        assertFalse(narrow.splitsLanes(3))
        val usable = narrowColumn - 1
        for (lane in 0 until 3) {
            val frame = narrow.frame(block(lane = lane, laneCount = 3))
            assertClose("lane $lane x", lane * 2f, frame.x)
            assertClose("lane $lane width", usable - lane * 4f, frame.width)
        }
        val deep = narrow.frame(block(lane = 30, laneCount = 31))
        assertClose("a cascade never narrows a block below the minimum lane width", 20f, deep.width)
        assertClose("centred", usable / 2, deep.midX)
    }

    @Test
    fun lanesSplitExactlyWhileEachKeeps20Dp() {
        val cases = listOf(
            Triple(321f, 2, true), Triple(320f, 2, false), Triple(375f, 2, true), Triple(375f, 3, false), Triple(440f, 3, false), Triple(462f, 3, true),
        )
        for ((width, laneCount, splits) in cases) {
            assertEquals("$width dp, $laneCount lanes", splits, WeekGridMetrics(width, 480, 1320).splitsLanes(laneCount))
        }
    }

    @Test
    fun oneLaneIsNeverASplit() {
        assertFalse(narrow.splitsLanes(1))
        assertFalse(narrow.splitsLanes(0))
    }

    @Test
    fun laterLanesAreDrawnOverEarlierOnesAnd42ItemsOverAllOfThem() {
        val low = WeekGridMetrics.zIndex(block(lane = 0, laneCount = 3))
        val high = WeekGridMetrics.zIndex(block(lane = 2, laneCount = 3))
        val overlay = WeekGridMetrics.zIndex(block(overlay = true))
        assertTrue(low < high)
        assertTrue(high < overlay)
        assertTrue(WeekGridMetrics.zIndex(block(lane = 99, laneCount = 100)) < overlay)
    }

    @Test
    fun aBlockIsAtLeast48DpTallToTheFingerCentredOnWhatIsDrawn() {
        val cases = listOf(15f to 48f, 30f to 48f, 48f to 48f, 60f to 60f, 1f to 48f)
        for ((height, expected) in cases) {
            val frame = Frame(x = 10f, y = 100f, width = 40f, height = height)
            val target = WeekGridMetrics.tapFrame(frame)
            assertEquals("$height dp", expected, target.height)
            assertEquals("$height dp", frame.midY, target.midY)
            assertEquals("$height dp", frame.x, target.x)
            assertEquals("$height dp", frame.width, target.width)
        }
    }

    @Test
    fun theConflictBadgeSticksOut4DpLessInSundaysColumnSoThatItStaysOnTheScreen() {
        val monday = narrow.frame(block(overlay = true, day = 0))
        val sunday = narrow.frame(block(overlay = true, day = 6))
        assertEquals(4f, narrow.conflictBadgeOverhang(monday))
        assertClose("the gap and the inset are all there is", 3f, narrow.conflictBadgeOverhang(sunday))
        assertTrue(sunday.maxX + narrow.conflictBadgeOverhang(sunday) <= narrow.columnsWidth + 0.001f)
    }

    // The all-day strip

    @Test
    fun aDayShowsUpToTwoAllDayEventsFromTheThirdTheFirstAndPlusN() {
        for (count in listOf(0, 1, 2, 3, 5)) {
            val items = (0 until count).map { event(it.toLong(), allDay = true) }
            val cells = WeekGridMetrics.allDayCells(items)
            if (count <= 2) {
                assertEquals("$count", items.map { AllDayCell.Item(it) }, cells)
            } else {
                assertEquals("$count", listOf(AllDayCell.Item(items[0]), AllDayCell.More(count - 1)), cells)
            }
            assertTrue("$count", cells.size <= WeekGridMetrics.MAXIMUM_ALL_DAY_ROWS)
            assertEquals("cells are identifiable", cells.size, cells.map { it.id }.toSet().size)
        }
    }

    @Test
    fun theStripIsAsTallAsItsBusiestDayNeedsTwoRowsAtMostAndAbsentWithoutAllDayEvents() {
        val week = october(5)
        fun rows(items: List<AgendaItem>) = WeekGridMetrics.allDayRowCount(WeekLayout(items, week, Zones.seoul))
        assertEquals(0, rows(emptyList()))
        assertEquals("a timed event is not in the strip", 0, rows(listOf(event(1))))
        assertEquals(1, rows(listOf(event(1, allDay = true))))
        assertEquals("on different days", 1, rows(listOf(event(1, allDay = true), event(2, allDay = true, day = 10))))
        assertEquals(2, rows(listOf(event(1, allDay = true), event(2, allDay = true))))
        assertEquals(2, rows((1..4).map { event(it.toLong(), allDay = true) }))
    }

    // Now and the first scroll position

    @Test
    fun todayIsTheColumnNowFallsInAndNowIsItsWallClockMinuteAnotherWeekHasNeither() {
        val layout = WeekLayout(emptyList(), october(5), Zones.seoul)
        assertEquals(2, WeekGridMetrics.todayIndex(layout, october(7, 10, 30)))
        assertEquals(630, WeekGridMetrics.nowMinute(layout, october(7, 10, 30)))
        assertEquals("Monday 00:00 is this week", 0, WeekGridMetrics.todayIndex(layout, october(5)))
        assertEquals(6, WeekGridMetrics.todayIndex(layout, october(11, 23, 59)))
        assertNull("the next Monday is not", WeekGridMetrics.todayIndex(layout, october(12)))
        assertNull(WeekGridMetrics.nowMinute(layout, october(12)))
        assertNull(WeekGridMetrics.todayIndex(layout, october(4, 23, 59)))
    }

    @Test
    fun theCurrentTimeLineIsDrawnOnlyWhileNowIsOnTheAxis() {
        val cases = listOf(-1 to false, 0 to true, 900 to true, 1440 to true, 1441 to false)
        for ((minute, shown) in cases) {
            assertEquals("$minute", shown, narrow.showsNowLine(minute))
        }
    }

    @Test
    fun theGridFirstShowsAnHourBeforeNowOnThisWeekMidnightAtTheEarliestAnd0800OnAnotherWeek() {
        val cases: List<Pair<Int?, Int>> = listOf(
            null to 480, // another week
            630 to 570, // 10:30 → 09:30
            500 to 440, // 08:20 → 07:20: nothing holds it at 08:00 any more
            61 to 1, // 01:01 → 00:01
            60 to 0, // 01:00 → midnight
            30 to 0, // 00:30 → not above the day
            0 to 0,
            1400 to 1340, // 23:20 → 22:20
            1439 to 1379,
        )
        for ((nowMinute, expected) in cases) {
            assertEquals("$nowMinute", expected, narrow.firstScrollMinute(nowMinute))
        }
        assertEquals(8 * 60, WeekGridMetrics.OTHER_WEEK_FIRST_MINUTE)
    }

    @Test
    fun scrollingToAMinuteLeavesTheMarginAboveItInView() {
        assertEquals(0f, narrow.scrollOffset(0))
        assertEquals(570f, narrow.scrollOffset(570))
        assertEquals("never above the content", 0f, narrow.scrollOffset(-30))
        assertEquals(WeekGridMetrics.VERTICAL_MARGIN, narrow.y(570) - narrow.scrollOffset(570))
    }

    // A pressed spot

    @Test
    fun aPointOfTheColumnsIsAColumnAndTheQuarterHourBeforeItsMinute() {
        data class Case(val x: Float, val y: Float, val day: Int?, val minute: Int?)
        // Points of the columns area at 375 dp: x from Monday's leading edge (a column is 48.71 dp), y from the top of
        // the content (the axis begins 8 dp down, at midnight).
        val cases = listOf(
            Case(0f, 8f, 0, 0), // the top-left corner: Monday 00:00
            Case(0f, 7.9f, null, null), // the margin above the axis
            Case(293.3f, 98.5f, 6, 90), // Sunday 01:30, the half minute dropped
            Case(293.3f, 108f, 6, 90), // 01:40 is the quarter hour before
            Case(-5f, 22.9f, 0, 0), // left of Monday is Monday; 00:14 is 00:00
            Case(1000f, 1447f, 6, 1425), // right of Sunday is Sunday; the last minute of the axis is 23:45
            Case(100f, 1448f, null, null), // the end of the axis is no longer on it
            Case(100f, 2000f, null, null),
        )
        for (case in cases) {
            val slot = narrow.slot(GridPoint(case.x, case.y))
            assertEquals("$case", case.day, slot?.dayIndex)
            assertEquals("$case", case.minute, slot?.minute)
            assertNull("$case", WeekGridMetrics(width = 20f).slot(GridPoint(case.x, case.y)))
        }
    }

    @Test
    fun thePlaceholderFillsItsColumnForAnHourFromTheSlotAndStopsWhereTheDayEnds() {
        val sunday = narrow.placeholderFrame(GridSlot(dayIndex = 6, minute = 570))
        assertClose("x", 6 * narrowColumn, sunday.x)
        assertEquals("8 dp of margin and 570 minutes", 578f, sunday.y)
        assertClose("width", narrowColumn - 1, sunday.width)
        assertEquals(60f, sunday.height)
        val late = narrow.placeholderFrame(GridSlot(dayIndex = 0, minute = 1410))
        assertEquals("23:30 to the end of the axis at midnight", 30f, late.height)
        assertEquals(0f, narrow.placeholderFrame(GridSlot(dayIndex = 0, minute = 1440)).height)
    }
}
