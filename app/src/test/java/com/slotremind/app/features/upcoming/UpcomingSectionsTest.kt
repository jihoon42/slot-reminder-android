package com.slotremind.app.features.upcoming

import com.slotremind.app.Fixtures
import com.slotremind.app.model.Agenda
import com.slotremind.app.model.AgendaItem
import com.slotremind.app.model.PersonalEvent
import com.slotremind.app.model.SlotWindow
import com.slotremind.app.model.TimeRules
import com.slotremind.app.support.Zones
import com.slotremind.app.support.at
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** iOS `UpcomingSectionsTests`: the Upcoming list's selection (docs/app-ios.md §4) over the synthetic agenda: Wednesday 2026-10-07 12:00 KST. */
class UpcomingSectionsTest {
    /** 2026-10-07T03:00:00Z. */
    private val now: Instant = Instant.ofEpochSecond(1_791_342_000)

    private fun day(month: Int, day: Int): Instant = at(2026, month, day)

    private fun agenda(): Agenda = Fixtures.decode("agenda")

    @Test
    fun keepsEvaluationsSlotWindowsAndEventsFromNowThrough14DaysGroupedByLocalDay() {
        val sections = UpcomingSections.make(agenda().items, now, Zones.seoul)
        assertEquals(listOf(day(10, 7), day(10, 8), day(10, 9), day(10, 11), day(10, 17)), sections.map { it.day })
        assertEquals(
            listOf(
                // Under way at noon, 11:30–12:30 KST: shown from 12:00, the part that is left to book.
                listOf("slot_window:1791342000"),
                listOf("evaluation:9002", "event:203"),
                listOf("event:202"), // the all-day event, on the day it starts
                listOf("event:204"),
                listOf("slot_window:1792213200"),
            ),
            sections.map { section -> section.items.map { it.key } },
        )
        val keys = sections.flatMap { it.items }.map { it.key }.toSet()
        assertFalse("classes stay in the week view", "class:11:1791158400" in keys)
        assertFalse("over", "evaluation:9004" in keys)
        assertFalse("over", "evaluation:9001" in keys)
        assertFalse("cancelled", "evaluation:9003" in keys)
        assertFalse("2026-10-22 is past the 14-day horizon", "slot_window:1792630800" in keys)
    }

    @Test
    fun theHorizonIs14LocalDaysFromTodayStartExclusive() {
        val horizon = TimeRules.day(TimeRules.startOfDay(now, Zones.seoul), 14, Zones.seoul)
        val justInside = SlotWindow(horizon.minusSeconds(60), horizon.plusSeconds(840), 1, emptyList())
        val onTheLine = SlotWindow(horizon, horizon.plusSeconds(900), 1, emptyList())
        val sections = UpcomingSections.make(listOf(onTheLine, justInside), now, Zones.seoul)
        assertEquals(listOf(justInside.key), sections.flatMap { it.items }.map { it.key })
    }

    @Test
    fun aSlotWindowKeepsTheChunksAfterTheCutAndHasNoRowOnceTheyAreGone() {
        val begin = now.minusSeconds(30 * 60)
        val underWay = SlotWindow(begin, now.plusSeconds(30 * 60), 4, emptyList())
        val over = SlotWindow(begin, now.plusSeconds(10 * 60), 3, emptyList())
        val evaluation = agenda().items.first { it.key == "evaluation:9002" }
        // 12:05: the cut is 12:15, so the window under way keeps one chunk and the one ending 12:10 is gone.
        val later = now.plusSeconds(5 * 60)
        val items = UpcomingSections.make(listOf(underWay, over, evaluation), later, Zones.seoul).flatMap { it.items }
        assertEquals(listOf("slot_window:1791342900", evaluation.key), items.map { it.key })
        val window = items.first() as SlotWindow
        assertEquals(now.plusSeconds(15 * 60), window.beginAt)
        assertEquals(1, window.chunkCount)
    }

    @Test
    fun anItemThatStartedYesterdayAndIsStillOnSitsUnderToday() {
        val start = day(10, 6).plusSeconds(22 * 3600)
        val item: AgendaItem = PersonalEvent(1, "Hackathon", start, now.plusSeconds(3600), false, null, null, null)
        assertEquals(listOf(day(10, 7)), UpcomingSections.make(listOf(item), now, Zones.seoul).map { it.day })
    }

    @Test
    fun anItemIsListedOnceEvenWhenTwoCachedWeeksHoldIt() {
        val items = agenda().items
        assertEquals(6, UpcomingSections.make(items + items, now, Zones.seoul).flatMap { it.items }.size)
    }

    @Test
    fun withinADayStartTimeThenEventBeforeEvaluationBeforeSlotWindow() {
        val start = now.plusSeconds(3600)
        val window = SlotWindow(start, start.plusSeconds(900), 1, emptyList())
        val event = PersonalEvent(5, "x", start, start.plusSeconds(900), false, null, null, null)
        val later = PersonalEvent(6, "y", start.plusSeconds(60), start.plusSeconds(900), false, null, null, null)
        val sections = UpcomingSections.make(listOf(later, window, event), now, Zones.seoul)
        assertEquals(listOf("event:5", window.key, "event:6"), sections.flatMap { it.items }.map { it.key })
    }
}
