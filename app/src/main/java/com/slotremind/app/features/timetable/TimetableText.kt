package com.slotremind.app.features.timetable

import com.slotremind.app.R
import com.slotremind.app.model.CellTime
import com.slotremind.app.model.TimeRules
import com.slotremind.app.model.TimetableItem
import com.slotremind.app.text.Formatters
import com.slotremind.app.text.Skeletons
import com.slotremind.app.text.Strings
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.TextStyle
import java.util.Locale

/**
 * The Timetable tab's words (docs/app-ios.md §4): a set's period, a cell's day and times, a class's cells on one
 * line, the names of the days and of the colours. Dates and times go through [Formatters] and sentences through
 * [Strings]; nothing is put together by hand (app-ios.md §5.4, §8).
 *
 * A cell is a day of the week and minutes after midnight, not an instant, so it is formatted in UTC on a week that
 * starts on a Monday — the week of 2001-01-01. No zone of the device is involved.
 */
object TimetableText {
    private val utc = ZoneOffset.UTC

    /** 2001-01-01 was a Monday. */
    private val referenceMonday: Instant = LocalDate.of(2001, 1, 1).atStartOfDay(utc).toInstant()

    // Sets

    /** "Sep 1 – Dec 31, 2026": the first and the last day a set applies on. */
    fun period(from: LocalDate, to: LocalDate, formatters: Formatters): String {
        val start = from.atStartOfDay(utc).toInstant()
        val end = maxOf(start, to.atStartOfDay(utc).toInstant())
        return formatters.interval(Skeletons.YEAR_MONTH_DAY, start, end, utc)
    }

    fun periodName(period: TimetablePeriod, strings: Strings): String = when (period) {
        TimetablePeriod.CURRENT -> strings.get(R.string.in_use)
        TimetablePeriod.UPCOMING -> strings.get(R.string.coming_up)
        TimetablePeriod.PAST -> strings.get(R.string.past)
    }

    // Cells

    /** "Mon, 9:00 – 10:30 AM": a cell on a line of the class list. */
    fun cellSummary(time: CellTime, strings: Strings, formatters: Formatters): String =
        describe(time, Skeletons.WEEKDAY_SHORT_TIME, strings, formatters)

    /** "Monday, 9:00 – 10:30 AM": how TalkBack reads a cell of the editor. */
    fun cellDescription(time: CellTime, strings: Strings, formatters: Formatters): String =
        describe(time, Skeletons.WEEKDAY_WIDE_TIME, strings, formatters)

    private fun describe(time: CellTime, skeleton: String, strings: Strings, formatters: Formatters): String {
        val start = instant(time.weekday, time.startMinute)
        if (time.startMinute < time.endMinute && time.endMinute < TimeRules.MINUTES_PER_DAY) {
            return formatters.interval(skeleton, start, instant(time.weekday, time.endMinute), utc)
        }
        // An end at 24:00 is the next day to an interval format, which then writes both dates out; and a cell being
        // edited may end before it starts, which is no interval at all. The two times are said one by one.
        val from = formatters.date(skeleton, start, utc)
        val to = formatters.date(Skeletons.TIME, instant(time.weekday, time.endMinute % TimeRules.MINUTES_PER_DAY), utc)
        return strings.get(R.string.from_to, from, to)
    }

    /** "9:00 AM": a cell's start or end on the button of its picker. 24:00, the end of the day, reads as midnight. */
    fun time(minute: Int, formatters: Formatters): String =
        formatters.date(Skeletons.TIME, instant(1, minute % TimeRules.MINUTES_PER_DAY), utc)

    /** "9 AM", "13": an hour of the day in the picker's menu, the way the locale and the 24-hour switch count hours. */
    fun hourName(hour: Int, formatters: Formatters): String =
        formatters.date(Skeletons.HOUR, instant(1, hour % HOURS_PER_DAY * MINUTES_PER_HOUR), utc)

    private const val HOURS_PER_DAY = 24
    private const val MINUTES_PER_HOUR = 60

    /** A moment of the reference week at `minute` of the ISO `weekday`, in UTC. */
    private fun instant(weekday: Int, minute: Int): Instant =
        referenceMonday.plusSeconds(((weekday - 1) * TimeRules.MINUTES_PER_DAY + minute) * 60L)

    /** "Monday" … "Sunday" for the ISO weekdays 1…7, as the locale names them standing alone: the day menu of a cell. 0 is Sunday too. */
    fun weekdayName(weekday: Int, locale: Locale): String =
        dayOfWeek(weekday)?.getDisplayName(TextStyle.FULL_STANDALONE, locale) ?: ""

    /** "Mon" … "Sun": what the closed day menu shows. */
    fun shortWeekdayName(weekday: Int, locale: Locale): String =
        dayOfWeek(weekday)?.getDisplayName(TextStyle.SHORT_STANDALONE, locale) ?: ""

    private fun dayOfWeek(weekday: Int): DayOfWeek? = when (weekday) {
        0, 7 -> DayOfWeek.SUNDAY
        in 1..6 -> DayOfWeek.of(weekday)
        else -> null
    }

    // Classes

    /** "Mon, 9:00 – 10:30 AM · Wed, 1:00 – 2:30 PM": every cell of a class, in the server's order. */
    fun cellsSummary(item: TimetableItem, strings: Strings, formatters: Formatters): String {
        val cells = item.cells.map { cellSummary(it.time, strings, formatters) }
        var summary = cells.firstOrNull() ?: return ""
        for (cell in cells.drop(1)) {
            summary = strings.get(R.string.two_apart, summary, cell)
        }
        return summary
    }

    /** Where a class takes place: its location, or its cells' own in the order of the cells; null when it has none. */
    fun locationSummary(item: TimetableItem, formatters: Formatters): String? {
        val places = item.cells.mapNotNull { it.location ?: item.location }.filter { it.isNotEmpty() }.distinct()
        return if (places.isEmpty()) null else formatters.list(places)
    }

    // Colours

    /** What TalkBack calls a circle of the colour row: the default fill for null, otherwise the palette colour in the order of docs/design.md §4.1. */
    fun colorName(paletteIndex: Int?, strings: Strings): String = when (paletteIndex) {
        null -> strings.get(R.string.default_)
        0 -> strings.get(R.string.rose)
        1 -> strings.get(R.string.orange)
        2 -> strings.get(R.string.amber)
        3 -> strings.get(R.string.lime)
        4 -> strings.get(R.string.green)
        5 -> strings.get(R.string.teal)
        6 -> strings.get(R.string.sky)
        7 -> strings.get(R.string.pink)
        else -> ""
    }
}
