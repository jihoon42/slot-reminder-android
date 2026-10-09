package com.slotremind.app.features.upcoming

import com.slotremind.app.model.AgendaItem
import com.slotremind.app.model.ClassOccurrence
import com.slotremind.app.model.Evaluation
import com.slotremind.app.model.TimeRules
import java.time.Instant
import java.time.ZoneId

/** One day of the Upcoming list. */
data class UpcomingSection(
    /** Local midnight of the day in the header. */
    val day: Instant,
    val items: List<AgendaItem>,
)

/**
 * The Upcoming tab's content (docs/app-ios.md §4): evaluations, slot windows and personal events from now through the
 * next 14 days, grouped by local day. Classes are routine and stay in the week view; cancelled evaluations and
 * anything already over are left out; something under way sits under today — a slot window as the part of it that
 * can still be booked (`AgendaItem.remaining`), and not at all once that is nothing.
 */
object UpcomingSections {
    const val HORIZON_DAYS = 14

    fun make(items: List<AgendaItem>, now: Instant, zone: ZoneId): List<UpcomingSection> {
        val today = TimeRules.startOfDay(now, zone)
        val horizon = TimeRules.day(today, HORIZON_DAYS, zone)

        val seen = mutableSetOf<String>()
        val byDay = mutableMapOf<Instant, MutableList<AgendaItem>>()
        for (item in AgendaItem.remaining(items, now, zone)) {
            if (!seen.add(item.key) || !includes(item, now, horizon)) continue
            val day = maxOf(TimeRules.startOfDay(item.startsAt, zone), today)
            byDay.getOrPut(day) { mutableListOf() } += item
        }
        return byDay.keys.sorted().map { day -> UpcomingSection(day, byDay.getValue(day).sortedWith(order)) }
    }

    /** Not a class, not cancelled, not over, and starting before the horizon. */
    fun includes(item: AgendaItem, now: Instant, horizon: Instant): Boolean = when {
        item is ClassOccurrence -> false
        item is Evaluation && item.status == Evaluation.Status.CANCELLED -> false
        else -> item.endsAt.isAfter(now) && item.startsAt.isBefore(horizon)
    }

    /** The server's order: start time, then kind (event, evaluation, slot window), then key. */
    private val order: Comparator<AgendaItem> =
        compareBy<AgendaItem> { it.startsAt }.thenBy { it.kind.ordinal }.thenBy { it.key }
}
