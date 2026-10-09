package com.slotremind.app.features.week

import com.slotremind.app.model.AgendaItem
import com.slotremind.app.model.ClassOccurrence
import com.slotremind.app.model.ConflictRef
import com.slotremind.app.model.Evaluation
import com.slotremind.app.model.PersonalEvent
import com.slotremind.app.model.SlotWindow
import com.slotremind.app.model.TimeRules
import com.slotremind.app.support.Zones
import com.slotremind.app.support.at
import com.slotremind.app.support.instant
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * iOS `WeekLayoutTests`: the grid geometry of docs/app-ios.md §7 and design.md §5.3/§5.6 as tables: lanes, overlays,
 * midnight cuts, the time axis, and the two zones that matter (Asia/Seoul without DST, Europe/Paris with it).
 */
class WeekLayoutTest {
    /** Monday 2026-10-05 00:00 KST. */
    private val seoulWeek = at(2026, 10, 5)

    /** Monday 2026-10-19 00:00 CEST: the week whose Sunday ends summer time. */
    private val parisDstWeek = at(2026, 10, 19, zone = Zones.paris)

    private fun classItem(id: Long, start: Instant, end: Instant): AgendaItem =
        ClassOccurrence(itemId = id, timetableId = 1, title = "Class $id", color = null, location = null, startsAt = start, endsAt = end)

    private fun eventItem(id: Long, start: Instant, end: Instant, allDay: Boolean = false): AgendaItem =
        PersonalEvent(id = id, title = "Event $id", startsAt = start, endsAt = end, isAllDay = allDay, location = null, memo = null, color = null)

    private fun evaluationItem(id: Long, start: Instant, end: Instant, conflicts: List<ConflictRef> = emptyList()): AgendaItem =
        Evaluation(
            id = id, role = Evaluation.Role.CORRECTOR, status = Evaluation.Status.SCHEDULED, beginAt = start, endAt = end,
            durationSeconds = 1800, project = null, team = Evaluation.Team(1, null), correctorLogin = null,
            correctedLogins = emptyList(), finalMark = null, flagName = null, filledAt = null, cancelledAt = null,
            conflicts = conflicts,
        )

    private fun slotItem(start: Instant, end: Instant, conflicts: List<ConflictRef> = emptyList()): AgendaItem =
        SlotWindow(beginAt = start, endAt = end, chunkCount = 4, conflicts = conflicts)

    private fun conflict(item: AgendaItem) = ConflictRef(
        kind = if (item.kind == AgendaItem.Kind.CLASS_OCCURRENCE) ConflictRef.Kind.CLASS_OCCURRENCE else ConflictRef.Kind.EVENT,
        id = null, title = "x", startsAt = item.startsAt, endsAt = item.endsAt,
    )

    private fun layout(items: List<AgendaItem>, week: Instant = seoulWeek, zone: ZoneId = Zones.seoul) = WeekLayout(items, week, zone)

    // Shape

    @Test
    fun anEmptyWeekHasSevenDaysAndNoBlocksTheAxisIsTheWholeDay() {
        val layout = layout(emptyList())
        assertEquals(7, layout.days.size)
        assertEquals((0 until 7).toList(), layout.days.map { it.index })
        assertEquals(seoulWeek, layout.days[0].start)
        assertEquals(at(2026, 10, 12), layout.days[6].end)
        assertTrue(layout.days.all { it.blocks.isEmpty() && it.allDay.isEmpty() })
        assertEquals(0, WeekLayout.AXIS_START)
        assertEquals(24 * 60, WeekLayout.AXIS_END)
        assertEquals(24 * 60, WeekLayout.AXIS_HEIGHT)
        assertFalse(layout.hasAllDayItems)
    }

    @Test
    fun itemsOutsideTheWeekAreIgnored() {
        val before = eventItem(1, at(2026, 10, 4, 10), at(2026, 10, 4, 11))
        val after = eventItem(2, at(2026, 10, 12, 0), at(2026, 10, 12, 1))
        assertTrue(layout(listOf(before, after)).days.all { it.blocks.isEmpty() })
    }

    // Overlaps

    @Test
    fun aClassUnderAnEvaluationTheClassKeepsItsColumnTheEvaluationFloatsOverIt() {
        val lesson = classItem(11, at(2026, 10, 5, 9), at(2026, 10, 5, 10, 30))
        val evaluation = evaluationItem(9001, at(2026, 10, 5, 9, 30), at(2026, 10, 5, 10), listOf(conflict(lesson)))
        val monday = layout(listOf(evaluation, lesson)).days[0]
        assertEquals(2, monday.blocks.size)

        val classBlock = monday.blocks.first()
        assertEquals(AgendaItem.Kind.CLASS_OCCURRENCE, classBlock.kind)
        assertEquals(540, classBlock.yStart)
        assertEquals(630, classBlock.yEnd)
        assertEquals(0, classBlock.lane)
        assertEquals(1, classBlock.laneCount)
        assertFalse(classBlock.isOverlay)
        assertFalse(classBlock.hasConflict)

        val evaluationBlock = monday.blocks.last()
        assertEquals(AgendaItem.Kind.EVALUATION, evaluationBlock.kind)
        assertEquals(570, evaluationBlock.yStart)
        assertEquals(600, evaluationBlock.yEnd)
        assertTrue(evaluationBlock.isOverlay)
        assertEquals(0, evaluationBlock.lane)
        assertEquals(1, evaluationBlock.laneCount)
        assertTrue(evaluationBlock.hasConflict)
        assertEquals("evaluation:9001#0", evaluationBlock.id)
    }

    @Test
    fun aClassBesideAnEventTwoLanes() {
        val lesson = classItem(11, at(2026, 10, 6, 9), at(2026, 10, 6, 10, 30))
        val event = eventItem(201, at(2026, 10, 6, 10), at(2026, 10, 6, 11))
        val tuesday = layout(listOf(event, lesson)).days[1]
        assertEquals(listOf(0, 1), tuesday.blocks.map { it.lane })
        assertEquals(listOf(2, 2), tuesday.blocks.map { it.laneCount })
        assertEquals(listOf(AgendaItem.Kind.CLASS_OCCURRENCE, AgendaItem.Kind.EVENT), tuesday.blocks.map { it.kind })
        assertTrue(tuesday.blocks.all { !it.isOverlay && !it.hasConflict })
    }

    @Test
    fun classEventAndEvaluationTogetherLanesForTheFirstTwoAnOverlayForTheThird() {
        val lesson = classItem(11, at(2026, 10, 7, 13), at(2026, 10, 7, 14))
        val event = eventItem(201, at(2026, 10, 7, 13, 30), at(2026, 10, 7, 15))
        val evaluation = evaluationItem(9002, at(2026, 10, 7, 13, 45), at(2026, 10, 7, 14, 15), listOf(conflict(lesson), conflict(event)))
        val wednesday = layout(listOf(evaluation, event, lesson)).days[2]
        assertEquals(listOf(AgendaItem.Kind.CLASS_OCCURRENCE, AgendaItem.Kind.EVENT, AgendaItem.Kind.EVALUATION), wednesday.blocks.map { it.kind })
        assertEquals(listOf(0, 1, 0), wednesday.blocks.map { it.lane })
        assertEquals(listOf(2, 2, 1), wednesday.blocks.map { it.laneCount })
        assertEquals(listOf(false, false, true), wednesday.blocks.map { it.isOverlay })
        assertEquals(listOf(false, false, true), wednesday.blocks.map { it.hasConflict })
    }

    @Test
    fun lanesAreAssignedGreedilyAndCountedPerRunOfOverlappingBlocks() {
        val a = eventItem(1, at(2026, 10, 8, 9), at(2026, 10, 8, 11))
        val b = eventItem(2, at(2026, 10, 8, 10), at(2026, 10, 8, 12))
        val c = eventItem(3, at(2026, 10, 8, 11), at(2026, 10, 8, 13))
        val d = eventItem(4, at(2026, 10, 8, 15), at(2026, 10, 8, 16))
        val thursday = layout(listOf(d, c, b, a)).days[3]
        assertEquals(listOf("event:1", "event:2", "event:3", "event:4"), thursday.blocks.map { it.item.key })
        assertEquals("C reuses A's lane: 9–11 and 11–13 do not overlap", listOf(0, 1, 0, 0), thursday.blocks.map { it.lane })
        assertEquals("D overlaps nothing and keeps the full column", listOf(2, 2, 2, 1), thursday.blocks.map { it.laneCount })
    }

    @Test
    fun twoOverlaysOverlappingEachOtherStayFullWidth() {
        val window = slotItem(at(2026, 10, 9, 14), at(2026, 10, 9, 16))
        val evaluation = evaluationItem(1, at(2026, 10, 9, 14, 30), at(2026, 10, 9, 15))
        val friday = layout(listOf(window, evaluation)).days[4]
        assertEquals(listOf(AgendaItem.Kind.SLOT_WINDOW, AgendaItem.Kind.EVALUATION), friday.blocks.map { it.kind })
        assertTrue(friday.blocks.all { it.isOverlay && it.lane == 0 && it.laneCount == 1 })
    }

    @Test
    fun conflictsComeFromTheServerOnlyOverlappingInTimeDoesNotSetTheBadge() {
        val lesson = classItem(11, at(2026, 10, 5, 9), at(2026, 10, 5, 10))
        val evaluation = evaluationItem(9001, at(2026, 10, 5, 9), at(2026, 10, 5, 10))
        assertTrue(layout(listOf(lesson, evaluation)).days[0].blocks.all { !it.hasConflict })
    }

    // Midnight

    @Test
    fun anItemAcrossMidnightBecomesTwoBlocks() {
        val night = eventItem(203, at(2026, 10, 8, 23), at(2026, 10, 9, 1))
        val layout = layout(listOf(night))
        val thursday = layout.days[3].blocks.first()
        val friday = layout.days[4].blocks.first()
        assertEquals(1380, thursday.yStart)
        assertEquals(1440, thursday.yEnd)
        assertTrue(thursday.continues)
        assertFalse(thursday.isContinuation)
        assertEquals("event:203#3", thursday.id)
        assertEquals(0, friday.yStart)
        assertEquals(60, friday.yEnd)
        assertTrue(friday.isContinuation)
        assertFalse(friday.continues)
        assertEquals("event:203#4", friday.id)
    }

    @Test
    fun sundayIntoMondayThisWeekKeepsTheSundayPartNextWeekDrawsTheMondayPart() {
        val item = eventItem(204, at(2026, 10, 11, 23, 30), at(2026, 10, 12, 0, 30))
        val thisWeek = layout(listOf(item))
        val sunday = thisWeek.days[6].blocks.first()
        assertEquals(1410, sunday.yStart)
        assertEquals(1440, sunday.yEnd)
        assertTrue(sunday.continues)
        assertTrue(thisWeek.days.dropLast(1).all { it.blocks.isEmpty() })

        val nextWeek = layout(listOf(item), week = TimeRules.weekStart(seoulWeek, 1, Zones.seoul))
        val monday = nextWeek.days[0].blocks.first()
        assertEquals(0, monday.yStart)
        assertEquals(30, monday.yEnd)
        assertTrue(monday.isContinuation)
        assertFalse(monday.continues)
        assertTrue(nextWeek.days.drop(1).all { it.blocks.isEmpty() })
    }

    @Test
    fun aMultiDayItemFillsTheMiddleDay() {
        val item = eventItem(1, at(2026, 10, 6, 22), at(2026, 10, 8, 2))
        val layout = layout(listOf(item))
        fun shape(day: Int) = layout.days[day].blocks.first().let { listOf(it.yStart, it.yEnd, it.continues, it.isContinuation) }
        assertEquals(listOf(1320, 1440, true, false), shape(1))
        assertEquals(listOf(0, 1440, true, true), shape(2))
        assertEquals(listOf(0, 120, false, true), shape(3))
    }

    @Test
    fun allDayEventsGoToTheAllDayStripOfEveryDayTheyTouchNeverToTheGrid() {
        val oneDay = eventItem(202, at(2026, 10, 9), at(2026, 10, 10), allDay = true)
        val twoDays = eventItem(205, at(2026, 10, 10), at(2026, 10, 12), allDay = true)
        val layout = layout(listOf(oneDay, twoDays))
        assertTrue(layout.days.all { it.blocks.isEmpty() })
        assertEquals(
            listOf(emptyList(), emptyList(), emptyList(), emptyList(), listOf("event:202"), listOf("event:205"), listOf("event:205")),
            layout.days.map { day -> day.allDay.map { it.key } },
        )
        assertTrue(layout.hasAllDayItems)
    }

    // What can still be booked

    @Test
    fun givenNowASlotWindowIsDrawnFromTheNextQuarterHourAndAPastOneNotAtAllTheRestStays() {
        val pastWindow = slotItem(at(2026, 10, 5, 10), at(2026, 10, 5, 11))
        val underWay = slotItem(at(2026, 10, 7, 10), at(2026, 10, 7, 11))
        val pastEvaluation = evaluationItem(1, at(2026, 10, 5, 9), at(2026, 10, 5, 9, 30))
        val pastClass = classItem(2, at(2026, 10, 6, 9), at(2026, 10, 6, 10))
        val now = at(2026, 10, 7, 10, 7)
        val layout = WeekLayout(listOf(pastWindow, underWay, pastEvaluation, pastClass), seoulWeek, Zones.seoul, now)
        assertEquals("the past window is gone", listOf(pastEvaluation.key), layout.days[0].blocks.map { it.item.key })
        assertEquals(listOf(pastClass.key), layout.days[1].blocks.map { it.item.key })
        val wednesday = layout.days[2].blocks.first()
        assertEquals("from 10:15, the quarter hour after 10:07", 615 to 660, wednesday.yStart to wednesday.yEnd)
        assertEquals("slot_window:${at(2026, 10, 7, 10, 15).epochSecond}", wednesday.item.key)
        val whole = WeekLayout(listOf(pastWindow, underWay), seoulWeek, Zones.seoul)
        assertEquals("without now, whole", 1, whole.days[0].blocks.size)
        assertEquals(600, whole.days[2].blocks.first().yStart)
    }

    // Axis

    @Test
    fun theAxisIsTheWholeDayWhateverTheItems() {
        data class Case(val startHour: Int, val startMinute: Int, val endHour: Int, val endMinute: Int, val yStart: Int, val yEnd: Int)
        val cases = listOf(
            Case(6, 40, 7, 30, 400, 450), // 06:40, once below the 08:00 the axis began at
            Case(21, 0, 23, 30, 1260, 1410), // 23:30, once past the 22:00 it ended at
            Case(0, 0, 0, 15, 0, 15), // the first quarter of the day
            Case(23, 45, 24, 0, 1425, 1440), // the last: ends at midnight without going on
            Case(10, 0, 11, 0, 600, 660),
        )
        for (case in cases) {
            val item = eventItem(1, at(2026, 10, 7, case.startHour, case.startMinute), at(2026, 10, 7).plusSeconds(case.endHour * 3600L + case.endMinute * 60L))
            val layout = layout(listOf(item))
            val block = layout.days[2].blocks.first()
            assertEquals("$case", case.yStart, block.yStart)
            assertEquals("$case", case.yEnd, block.yEnd)
            assertFalse("$case", block.continues || block.isContinuation)
            assertTrue("$case", layout.days[3].blocks.isEmpty())
        }
    }

    @Test
    fun anEndWithSecondsRoundsUpToTheNextMinute() {
        val start = at(2026, 10, 7, 10)
        val item = eventItem(1, start.plusSeconds(20), start.plusSeconds(45 * 60 + 20))
        val block = layout(listOf(item)).days[2].blocks.first()
        assertEquals(600, block.yStart)
        assertEquals(646, block.yEnd)
    }

    // Zones

    @Test
    fun utcInstantsLandInTheSeoulColumns() {
        val mondayNine = instant("2026-10-05T00:00:00Z") // Mon 09:00 KST
        val sundayLate = instant("2026-10-11T14:00:00Z") // Sun 23:00 KST
        val layout = layout(listOf(classItem(1, mondayNine, mondayNine.plusSeconds(5400)), slotItem(sundayLate, sundayLate.plusSeconds(1800))))
        val monday = layout.days[0].blocks.first()
        val sunday = layout.days[6].blocks.first()
        assertEquals(540 to 630, monday.yStart to monday.yEnd)
        assertEquals(1380 to 1410, sunday.yStart to sunday.yEnd)
        assertTrue(layout.days.subList(1, 6).all { it.blocks.isEmpty() })
    }

    /**
     * Europe/Paris leaves summer time on Sunday 2026-10-25 at 03:00 CEST (→ 02:00 CET): that Sunday is 25 hours long.
     * Columns and wall-clock minutes stay right on both sides of the change; only an item inside the repeated
     * 02:00–03:00 hour would be drawn at the same minutes as one in the other pass of that hour (§7).
     */
    @Test
    fun theParisWeekThatEndsSummerTimeKeepsSevenCorrectColumns() {
        val week = parisDstWeek
        assertEquals(instant("2026-10-18T22:00:00Z"), week)

        val mondayNine = at(2026, 10, 19, 9, zone = Zones.paris) // 07:00Z, CEST
        val sundayTen = at(2026, 10, 25, 10, zone = Zones.paris) // 09:00Z, CET: after the change
        val sundayEarly = at(2026, 10, 25, 1, 30, zone = Zones.paris) // 23:30Z Saturday, CEST: before the change
        val saturdayNight = at(2026, 10, 24, 23, zone = Zones.paris) // runs into Sunday 00:30 CEST
        val nextMonday = at(2026, 10, 26, 9, zone = Zones.paris) // 08:00Z: next week, must be dropped
        assertEquals(instant("2026-10-25T09:00:00Z"), sundayTen)
        assertEquals(instant("2026-10-24T23:30:00Z"), sundayEarly)

        val layout = layout(
            listOf(
                classItem(1, mondayNine, mondayNine.plusSeconds(3600)),
                evaluationItem(2, sundayTen, sundayTen.plusSeconds(1800)),
                slotItem(sundayEarly, sundayEarly.plusSeconds(900)),
                eventItem(3, saturdayNight, saturdayNight.plusSeconds(5400)),
                eventItem(4, nextMonday, nextMonday.plusSeconds(3600)),
            ),
            week = week, zone = Zones.paris,
        )

        assertEquals(instant("2026-10-24T22:00:00Z"), layout.days[6].start)
        assertEquals("a 25-hour Sunday", instant("2026-10-25T23:00:00Z"), layout.days[6].end)
        assertEquals(listOf(listOf(540, 600)), layout.days[0].blocks.map { listOf(it.yStart, it.yEnd) })
        assertEquals(listOf(listOf(1380, 1440)), layout.days[5].blocks.map { listOf(it.yStart, it.yEnd) })
        assertEquals(listOf(true), layout.days[5].blocks.map { it.continues })
        val sunday = layout.days[6].blocks
        assertEquals(listOf("event:3", "slot_window:${sundayEarly.epochSecond}", "evaluation:2"), sunday.map { it.item.key })
        assertEquals(listOf(listOf(0, 30), listOf(90, 105), listOf(600, 630)), sunday.map { listOf(it.yStart, it.yEnd) })
        assertTrue(sunday[0].isContinuation)
        assertTrue(layout.days.flatMap { it.blocks }.none { it.item.key == "event:4" })
    }
}
