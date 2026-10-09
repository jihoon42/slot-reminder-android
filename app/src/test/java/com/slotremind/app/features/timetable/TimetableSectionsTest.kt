package com.slotremind.app.features.timetable

import com.slotremind.app.model.CellTime
import com.slotremind.app.model.Timetable
import com.slotremind.app.model.TimetableCell
import com.slotremind.app.model.TimetableItem
import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** iOS `TimetableSectionsTests`: the Timetable tab's sections (docs/app-ios.md §4) and the order of a set's classes. */
class TimetableSectionsTest {
    private fun set(id: Long, name: String, from: LocalDate, to: LocalDate) = Timetable(id, name, from, to, emptyList(), Instant.EPOCH, Instant.EPOCH)

    private fun day(month: Int, day: Int, year: Int = 2026): LocalDate = LocalDate.of(year, month, day)

    private val fall = set(1, "Fall", day(9, 1), day(12, 31))

    @Test
    fun aSetIsInUseOnBothEndsOfItsPeriodToComeBeforeItOverAfterIt() {
        val cases = listOf(
            day(8, 31) to TimetablePeriod.UPCOMING, day(9, 1) to TimetablePeriod.CURRENT, day(10, 7) to TimetablePeriod.CURRENT,
            day(12, 31) to TimetablePeriod.CURRENT, day(1, 1, year = 2027) to TimetablePeriod.PAST,
        )
        for ((today, expected) in cases) {
            assertEquals("$today", expected, TimetableSections.period(fall, today))
        }
    }

    @Test
    fun aSetThatStartsAndEndsOnOneDayIsInUseThatDayOnly() {
        val oneDay = set(2, "Exam day", day(10, 7), day(10, 7))
        assertEquals(TimetablePeriod.UPCOMING, TimetableSections.period(oneDay, day(10, 6)))
        assertEquals(TimetablePeriod.CURRENT, TimetableSections.period(oneDay, day(10, 7)))
        assertEquals(TimetablePeriod.PAST, TimetableSections.period(oneDay, day(10, 8)))
    }

    @Test
    fun sectionsComeInUseComingUpPastEmptyOnesAreLeftOutSetsAreOrderedInside() {
        val sets = listOf(
            set(3, "Spring", day(3, 1), day(6, 30)),
            fall,
            set(4, "Last year", day(9, 1, year = 2025), day(12, 31, year = 2025)),
            set(5, "Gym", day(10, 1), day(10, 31)),
            set(2, "Winter", day(1, 1, year = 2027), day(2, 28, year = 2027)),
            set(6, "Summer job", day(1, 1, year = 2027), day(1, 31, year = 2027)),
        )
        val sections = TimetableSections.make(sets, day(10, 7))
        assertEquals(listOf(TimetablePeriod.CURRENT, TimetablePeriod.UPCOMING, TimetablePeriod.PAST), sections.map { it.period })
        assertEquals("in use: by first day", listOf("Fall", "Gym"), sections[0].sets.map { it.name })
        assertEquals("coming up: by first day, then id", listOf("Winter", "Summer job"), sections[1].sets.map { it.name })
        assertEquals("past: the one that ended last first", listOf("Spring", "Last year"), sections[2].sets.map { it.name })

        assertEquals(listOf(TimetablePeriod.PAST), TimetableSections.make(listOf(sets[2]), day(10, 7)).map { it.period })
        assertTrue(TimetableSections.make(emptyList(), day(10, 7)).isEmpty())
    }

    @Test
    fun classesAreListedByTheirFirstCellOfTheWeekThenByIdOneWithoutCellsComesLast() {
        fun item(id: Long, cells: List<Pair<Int, Int>>) = TimetableItem(
            id = id, timetableId = 1, title = "$id", color = null, location = null, memo = null,
            cells = cells.map { (weekday, start) -> TimetableCell(0, weekday, start, start + 60, null) },
        )
        val items = listOf(
            item(1, listOf(3 to 600)), // Wednesday 10:00
            item(2, listOf(1 to 540)), // Monday 09:00
            item(3, emptyList()),
            item(4, listOf(5 to 900, 1 to 480)), // Monday 08:00 (its cells not in order)
            item(5, listOf(1 to 540)), // Monday 09:00, a higher id
        )
        assertEquals(listOf(4L, 2L, 5L, 1L, 3L), TimetableSections.sortedItems(items).map { it.id })
        assertEquals(CellTime(1, 480, 540), items[3].cells[1].time)
    }
}
