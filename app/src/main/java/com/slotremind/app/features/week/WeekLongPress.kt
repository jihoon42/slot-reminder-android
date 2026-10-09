package com.slotremind.app.features.week

import com.slotremind.app.features.timetable.TimetablePeriod
import com.slotremind.app.features.timetable.TimetableSections
import com.slotremind.app.model.CellTime
import com.slotremind.app.model.TimeRules
import com.slotremind.app.model.Timetable
import java.time.Instant
import java.time.LocalDate

/**
 * A quarter hour of the grid under a finger (docs/app-ios.md §4): where a long press on an empty spot landed, and
 * what can be added there — an event for an hour, a class for an hour and a half.
 */
data class GridSlot(
    /** 0 = Monday … 6 = Sunday. */
    val dayIndex: Int,
    /** Wall-clock minutes after local midnight, on the quarter hour. */
    val minute: Int,
) {
    /** The instant the slot begins, in the layout's zone; what follows it where a clock change skips the time. */
    fun start(layout: WeekLayout): Instant {
        val midnight = layout.days[dayIndex.coerceIn(0, 6)].start
        return TimeRules.instantAt(midnight.atZone(layout.zone).toLocalDate(), minute, layout.zone)
    }

    /** The slot as the first cell of a new class: its day of the week, for an hour and a half, cut at midnight. */
    val classCell: CellTime
        get() = CellTime(
            weekday = dayIndex + 1,
            startMinute = minute,
            endMinute = minOf(minute + CLASS_MINUTES, TimeRules.MINUTES_PER_DAY),
        )

    companion object {
        /** How long the placeholder and a new event are, in minutes. */
        const val EVENT_MINUTES = 60

        /** How long a new class is, in minutes. */
        const val CLASS_MINUTES = 90
    }
}

/**
 * What the menu on a pressed spot offers (docs/app-ios.md §4, app-android.md §3.2): an event, and a class in a
 * timetable that applies on that day — one row per such timetable, or "Create timetable" when there is none.
 */
data class LongPressMenu(
    val slot: GridSlot,
    /** The instant the slot begins. */
    val start: Instant,
    /** The sets whose period includes the slot's day, in the list's order. Empty: the menu offers to create one. */
    val timetables: List<Timetable>,
) {
    companion object {
        /** The sets whose period includes `day` — the pressed day, not today — in the order they were listed. */
        fun timetables(applyingOn: LocalDate, sets: List<Timetable>): List<Timetable> =
            sets.filter { TimetableSections.period(it, applyingOn) == TimetablePeriod.CURRENT }
    }
}

/** What the user picked in the menu, or that they closed it. */
sealed interface LongPressChoice {
    data object AddEvent : LongPressChoice

    data class AddClass(val timetable: Timetable) : LongPressChoice

    data object CreateTimetable : LongPressChoice

    data object Dismissed : LongPressChoice
}
