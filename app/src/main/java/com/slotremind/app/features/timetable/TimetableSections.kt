package com.slotremind.app.features.timetable

import com.slotremind.app.model.Timetable
import com.slotremind.app.model.TimetableItem
import java.time.LocalDate

/** Where a timetable set stands against today. */
enum class TimetablePeriod {
    /** Today is one of its days. */
    CURRENT,

    /** It starts after today. */
    UPCOMING,

    /** It ended before today. */
    PAST,
}

/** One section of the Timetable tab's list. */
data class TimetableSection(val period: TimetablePeriod, val sets: List<Timetable>)

/**
 * The Timetable tab's list (docs/app-ios.md §4): the sets in use today, then the ones to come, then the ones that are
 * over, and the order of a set's classes.
 */
object TimetableSections {
    /** Both ends of a set's period are days it applies on. */
    fun period(set: Timetable, today: LocalDate): TimetablePeriod = when {
        today < set.validFrom -> TimetablePeriod.UPCOMING
        today > set.validTo -> TimetablePeriod.PAST
        else -> TimetablePeriod.CURRENT
    }

    /**
     * Sections without sets are left out. Sets in use and sets to come are in the order they start; sets that are
     * over have the one that ended last first.
     */
    fun make(sets: List<Timetable>, today: LocalDate): List<TimetableSection> {
        val byPeriod = sets.groupBy { period(it, today) }
        return TimetablePeriod.entries.mapNotNull { period ->
            val members = byPeriod[period]?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            TimetableSection(period, members.sortedWith(order(period)))
        }
    }

    private fun order(period: TimetablePeriod): Comparator<Timetable> = when (period) {
        TimetablePeriod.CURRENT, TimetablePeriod.UPCOMING -> compareBy<Timetable> { it.validFrom }.thenBy { it.id }
        TimetablePeriod.PAST -> compareByDescending<Timetable> { it.validTo }.thenByDescending { it.id }
    }

    /**
     * A set's classes as its screen lists them: by the first cell of the week — the day, then the start — and by id
     * where two start together. A class without cells, which the server does not allow, comes last.
     */
    fun sortedItems(items: List<TimetableItem>): List<TimetableItem> =
        items.sortedWith(compareBy<TimetableItem> { firstCellKey(it) }.thenBy { it.id })

    private fun firstCellKey(item: TimetableItem): Long =
        item.cells.minOfOrNull { it.weekday.toLong() * 10_000 + it.startMinute } ?: Long.MAX_VALUE
}
