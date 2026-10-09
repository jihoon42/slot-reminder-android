package com.slotremind.app.features.notifications

import com.slotremind.app.model.NotificationItem
import com.slotremind.app.model.TimeRules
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
 * first, each day in the order the server gave (newest first).
 */
object NotificationSections {
    fun make(items: List<NotificationItem>, zone: ZoneId): List<NotificationSection> {
        val byDay = LinkedHashMap<Instant, MutableList<NotificationItem>>()
        for (item in items) {
            byDay.getOrPut(TimeRules.startOfDay(item.scheduledFor, zone)) { mutableListOf() } += item
        }
        return byDay.keys.sortedDescending().map { day -> NotificationSection(day, byDay.getValue(day)) }
    }
}
