package com.slotremind.app.features.notifications

import com.slotremind.app.model.AgendaItem
import com.slotremind.app.model.NotificationItem
import com.slotremind.app.model.TimeRules
import com.slotremind.app.services.Router
import java.time.Instant
import java.time.ZoneId

/** One day of the notification history. */
data class NotificationSection(
    /** Local midnight of the day in the header. */
    val day: Instant,
    val items: List<NotificationItem>,
)

/**
 * The history's content (docs/app-ios.md §4): the notifications grouped by the local day they were due on, newest day
 * first, each day in the order the server gave (newest first) — and which rows open something.
 */
object NotificationSections {
    fun make(items: List<NotificationItem>, zone: ZoneId): List<NotificationSection> {
        val byDay = LinkedHashMap<Instant, MutableList<NotificationItem>>()
        for (item in items) {
            byDay.getOrPut(TimeRules.startOfDay(item.scheduledFor, zone)) { mutableListOf() } += item
        }
        return byDay.keys.sortedDescending().map { day -> NotificationSection(day, byDay.getValue(day)) }
    }

    /**
     * The ids of the rows that are buttons (docs/app-ios.md §4): every row about an evaluation or an exam (the server
     * is asked when nothing on hand has it), and a slot reminder's while the agenda on hand still has its window with
     * something left to book (`Router.remainingSlotWindow`). The rest — the digest, an expired login, a kind this
     * app does not know — are plain rows.
     */
    fun openable(items: List<NotificationItem>, agendaItems: List<AgendaItem>, now: Instant, zone: ZoneId): Set<Long> =
        items.filter { item ->
            if (item.evaluationId != null || item.examId != null) return@filter true
            val begin = item.slotWindowBegin ?: return@filter false
            Router.remainingSlotWindow(begin, item.slotWindowEnd, agendaItems, now, zone) != null
        }.map { it.id }.toSet()
}
