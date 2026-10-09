package com.slotremind.app.features.detail

import com.slotremind.app.R
import com.slotremind.app.model.AgendaItem
import com.slotremind.app.model.Evaluation
import com.slotremind.app.model.SlotWindow
import com.slotremind.app.model.TimeRules
import com.slotremind.app.text.DurationUnit
import com.slotremind.app.text.DurationWidth
import com.slotremind.app.text.Formatters
import com.slotremind.app.text.Skeletons
import com.slotremind.app.text.Strings
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/**
 * The detail sheet's words (docs/app-ios.md §4): when an item is, how long it lasts, what a slot window is made of
 * and where an evaluation stands. Dates and durations go through [Formatters] in the display zone, sentences through
 * [Strings]; nothing is put together by hand (app-ios.md §5.4, §8).
 */
object DetailText {
    /** "Mon, Oct 5, 4:00 – 4:30 PM" in the display zone; for an all-day event its days, without times. */
    fun timeRange(item: AgendaItem, zone: ZoneId, formatters: Formatters): String {
        if (!item.isAllDay) return timeRange(item.startsAt, item.endsAt, zone, formatters)
        // An all-day event ends at the midnight after its last day.
        val lastDay = maxOf(TimeRules.day(item.endsAt, -1, zone), item.startsAt)
        return formatters.interval(Skeletons.WEEKDAY_SHORT_MONTH_DAY, item.startsAt, lastDay, zone)
    }

    /** "Mon, Oct 5, 3:30 – 5:00 PM": a class or event the item overlaps, with its day — it may not be the item's. */
    fun timeRange(from: Instant, to: Instant, zone: ZoneId, formatters: Formatters): String =
        formatters.interval(Skeletons.WEEKDAY_SHORT_MONTH_DAY_TIME, from, to, zone)

    /** "30 min", "1 hr, 30 min": how long an item lasts; whole days for an all-day event. */
    fun length(item: AgendaItem, formatters: Formatters): String {
        val units = if (item.isAllDay) setOf(DurationUnit.DAYS) else setOf(DurationUnit.HOURS, DurationUnit.MINUTES)
        return formatters.duration(Duration.between(item.startsAt, item.endsAt).seconds, units, DurationWidth.ABBREVIATED)
    }

    /** "4 × 15 min": a slot window as the 15-minute slots it is made of. */
    fun chunks(count: Int, strings: Strings, formatters: Formatters): String {
        val chunk = formatters.duration(SlotWindow.CHUNK_SECONDS.toLong(), setOf(DurationUnit.MINUTES), DurationWidth.ABBREVIATED)
        return strings.get(R.string.count_times_length, count, chunk)
    }

    /** Where an evaluation stands, as the server derives it from 42's `filled_at` and `cancelled_at`. */
    fun statusName(status: Evaluation.Status, strings: Strings): String = when (status) {
        Evaluation.Status.SCHEDULED -> strings.get(R.string.scheduled)
        Evaluation.Status.COMPLETED -> strings.get(R.string.completed)
        Evaluation.Status.CANCELLED -> strings.get(R.string.cancelled)
    }
}
