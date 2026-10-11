package com.slotremind.app.features.upcoming

import com.slotremind.app.R
import com.slotremind.app.model.AgendaItem
import com.slotremind.app.model.ClassOccurrence
import com.slotremind.app.model.Evaluation
import com.slotremind.app.model.PersonalEvent
import com.slotremind.app.model.SlotWindow
import com.slotremind.app.model.TimeRules
import com.slotremind.app.model.localizedName
import com.slotremind.app.text.DurationUnit
import com.slotremind.app.text.DurationWidth
import com.slotremind.app.text.Formatters
import com.slotremind.app.text.Skeletons
import com.slotremind.app.text.Strings
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/**
 * The Upcoming list's words (docs/app-ios.md §4): what a day is headed with, and the line under a row's title —
 * when, what kind of thing, how far away. Each piece is a formatted value ([Formatters]); only the separators are
 * the app's ([Strings]). A row's title is `AgendaItem.displayTitle`, the same as on the grid and the sheet.
 */
object UpcomingText {
    /** "Today", "Tomorrow", else the weekday and date ("Wednesday, Oct 14"). `day` is a local midnight of `zone`. */
    fun dayHeader(day: Instant, now: Instant, zone: ZoneId, strings: Strings, formatters: Formatters): String {
        val today = TimeRules.startOfDay(now, zone)
        return when (day) {
            today -> strings.get(R.string.today)
            TimeRules.day(today, 1, zone) -> strings.get(R.string.tomorrow)
            else -> formatters.date(Skeletons.WEEKDAY_WIDE_MONTH_DAY, day, zone)
        }
    }

    /**
     * "4:00 – 4:30 PM · Evaluator · in 3 hours": the time range ("All day" for an all-day event), the detail of
     * the item's kind when it has one, and the time left — "Now" once it has started.
     */
    fun subtitle(item: AgendaItem, now: Instant, zone: ZoneId, strings: Strings, formatters: Formatters): String {
        val time = if (item.isAllDay) {
            strings.get(R.string.all_day)
        } else {
            formatters.interval(Skeletons.TIME, item.startsAt, item.endsAt, zone)
        }
        val remaining = if (item.startsAt.isAfter(now)) formatters.relative(item.startsAt, now) else strings.get(R.string.now)
        val detail = kindDetail(item, strings, formatters) ?: return strings.get(R.string.two_apart, time, remaining)
        return strings.get(R.string.three_apart, time, detail, remaining)
    }

    /**
     * What the middle of the line says: the user's role in an evaluation, how long a slot window is open, where a
     * class or an event takes place — nothing for one with no place.
     */
    fun kindDetail(item: AgendaItem, strings: Strings, formatters: Formatters): String? = when (item) {
        is Evaluation -> item.role.localizedName(strings)
        is SlotWindow -> formatters.duration(
            Duration.between(item.startsAt, item.endsAt).seconds,
            setOf(DurationUnit.HOURS, DurationUnit.MINUTES),
            DurationWidth.ABBREVIATED,
        )
        is PersonalEvent -> item.location?.ifEmpty { null }
        is ClassOccurrence -> item.location?.ifEmpty { null }
    }
}
