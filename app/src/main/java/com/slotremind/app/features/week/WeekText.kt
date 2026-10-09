package com.slotremind.app.features.week

import com.slotremind.app.R
import com.slotremind.app.model.AgendaItem
import com.slotremind.app.model.ClassOccurrence
import com.slotremind.app.model.Evaluation
import com.slotremind.app.model.PersonalEvent
import com.slotremind.app.model.SlotWindow
import com.slotremind.app.model.TimeRules
import com.slotremind.app.model.abbreviation
import com.slotremind.app.model.displayTitle
import com.slotremind.app.model.localizedName
import com.slotremind.app.text.Formatters
import com.slotremind.app.text.Skeletons
import com.slotremind.app.text.Strings
import java.time.Instant
import java.time.ZoneId
import java.time.chrono.IsoChronology
import java.time.format.DateTimeFormatterBuilder
import java.time.format.FormatStyle
import java.util.Locale

/**
 * How a locale counts the hours of the day, for the time axis: the letter of its time pattern (`h`, `K`, `H`, `k`),
 * the `hc` extension of its tag when it has one, and on the device the 24-hour switch over both.
 */
enum class HourCycle {
    /** 1–12, as en-US and ko-KR count. */
    TWELVE_ONE_BASED,

    /** 0–11. */
    TWELVE_ZERO_BASED,

    /** 00–23, as fr-FR and en-GB count. */
    TWENTY_FOUR_ZERO_BASED,

    /** 01–24. */
    TWENTY_FOUR_ONE_BASED,
    ;

    companion object {
        /**
         * The cycle of `locale`, or the 24-hour one when the device's 24-hour switch is on (`DateFormat.is24HourFormat`,
         * passed in by the screen).
         */
        fun of(locale: Locale, is24HourFormat: Boolean = false): HourCycle {
            if (is24HourFormat) return TWENTY_FOUR_ZERO_BASED
            when (locale.getUnicodeLocaleType("hc")) {
                "h12" -> return TWELVE_ONE_BASED
                "h11" -> return TWELVE_ZERO_BASED
                "h23" -> return TWENTY_FOUR_ZERO_BASED
                "h24" -> return TWENTY_FOUR_ONE_BASED
            }
            val pattern = DateTimeFormatterBuilder.getLocalizedDateTimePattern(
                null, FormatStyle.SHORT, IsoChronology.INSTANCE, locale,
            )
            return when {
                'h' in pattern -> TWELVE_ONE_BASED
                'K' in pattern -> TWELVE_ZERO_BASED
                'k' in pattern -> TWENTY_FOUR_ONE_BASED
                else -> TWENTY_FOUR_ZERO_BASED
            }
        }
    }
}

/**
 * The weekly grid's words (docs/app-ios.md §4, design.md §5): the title, the labels of the axis and the header, what
 * a block says and how TalkBack reads it. Dates and times go through [Formatters] in the display zone and sentences
 * through [Strings]; nothing is put together by hand (app-ios.md §5.4, §8).
 */
object WeekText {
    // Title, axis, header

    /** "Oct 5 – 11": Monday to Sunday of the week, with the year when either end is not in this year. */
    fun title(weekStart: Instant, zone: ZoneId, now: Instant, formatters: Formatters): String {
        val sunday = TimeRules.day(weekStart, 6, zone)
        val thisYear = now.atZone(zone).year
        val needsYear = weekStart.atZone(zone).year != thisYear || sunday.atZone(zone).year != thisYear
        return formatters.interval(if (needsYear) Skeletons.YEAR_MONTH_DAY else Skeletons.MONTH_DAY, weekStart, sunday, zone)
    }

    /**
     * A full hour on the time axis, as the locale counts hours and without AM or PM: "9" and "2" where the clock has
     * 12 hours, "09" and "14" where it has 24. `hour` may be 24, the end of the day. Digits are Latin: en, ko and fr
     * write them so.
     */
    fun hourLabel(hour: Int, cycle: HourCycle): String {
        val ofDay = ((hour % 24) + 24) % 24
        return when (cycle) {
            HourCycle.TWELVE_ONE_BASED -> ((ofDay + 11) % 12 + 1).toString()
            HourCycle.TWELVE_ZERO_BASED -> (ofDay % 12).toString()
            HourCycle.TWENTY_FOUR_ZERO_BASED -> String.format(Locale.ROOT, "%02d", ofDay)
            HourCycle.TWENTY_FOUR_ONE_BASED -> String.format(Locale.ROOT, "%02d", (ofDay + 23) % 24 + 1)
        }
    }

    /** "Mon": the weekday over a column. */
    fun weekdayLabel(day: Instant, zone: ZoneId, formatters: Formatters): String =
        formatters.date(Skeletons.WEEKDAY_SHORT, day, zone)

    /** The day of the month over a column, as a number: it has to fit the 18 dp circle that marks today. */
    fun dayNumber(day: Instant, zone: ZoneId): Int = day.atZone(zone).dayOfMonth

    /** "Monday, October 5": how TalkBack reads a column's header. */
    fun dayDescription(day: Instant, zone: ZoneId, formatters: Formatters): String =
        formatters.date(Skeletons.WEEKDAY_MONTH_DAY_WIDE, day, zone)

    /** "Sunday, Oct 11, 4:00 PM": the spot a long press is on, as the menu's title and TalkBack's name for it. */
    fun slotDescription(start: Instant, zone: ZoneId, formatters: Formatters): String =
        formatters.date(Skeletons.WEEKDAY_MONTH_DAY_TIME, start, zone)

    // Blocks

    /** The two lines of a block (design.md §4.2): what it is, and the role or the place. */
    data class BlockLabel(
        val title: String,
        /** null when there is nothing to add; the title may then use the second line. */
        val subtitle: String?,
    )

    fun blockLabel(item: AgendaItem, strings: Strings): BlockLabel = when (item) {
        is ClassOccurrence -> BlockLabel(item.displayTitle(strings), item.location?.ifEmpty { null })
        is PersonalEvent -> BlockLabel(item.displayTitle(strings), item.location?.ifEmpty { null })
        is Evaluation -> BlockLabel(item.displayTitle(strings), item.role.abbreviation(strings))
        is SlotWindow -> BlockLabel(item.displayTitle(strings), null)
    }

    // Accessibility

    /**
     * What TalkBack says for a block or an all-day chip: the kind, the title (with the role for an evaluation), when
     * it is, and whether the server found it overlapping a class or event.
     */
    fun accessibilityLabel(item: AgendaItem, zone: ZoneId, strings: Strings, formatters: Formatters): String {
        val what = when (item) {
            is ClassOccurrence -> strings.get(R.string.weekly_event, item.title)
            is PersonalEvent -> strings.get(R.string.event, item.title)
            is Evaluation -> {
                val role = item.role.localizedName(strings)
                val project = item.project
                if (project != null) {
                    strings.get(R.string.evaluation_7908, project.name, role)
                } else {
                    strings.get(R.string.evaluation_7a46, role)
                }
            }
            is SlotWindow -> item.displayTitle(strings)
        }
        val `when` = timeRange(item, zone, formatters)
        return if (item.hasConflict) {
            strings.get(R.string.what_when_conflict, what, `when`)
        } else {
            strings.get(R.string.what_when, what, `when`)
        }
    }

    /** "Monday, 9:30 – 10:00 AM" in the display zone; for an all-day event its days, without times. */
    fun timeRange(item: AgendaItem, zone: ZoneId, formatters: Formatters): String {
        if (item.isAllDay) {
            // An all-day event ends at the midnight after its last day.
            val lastDay = maxOf(TimeRules.day(item.endsAt, -1, zone), item.startsAt)
            return formatters.interval(Skeletons.WEEKDAY_MONTH_DAY_WIDE, item.startsAt, lastDay, zone)
        }
        return formatters.interval(Skeletons.WEEKDAY_WIDE_TIME, item.startsAt, item.endsAt, zone)
    }
}
