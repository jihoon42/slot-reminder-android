package com.slotremind.app.support

import com.slotremind.app.text.DurationUnit
import com.slotremind.app.text.DurationWidth
import com.slotremind.app.text.Formatters
import com.slotremind.app.text.RelativeSpan
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.TextStyle
import java.util.Locale

/**
 * The `Formatters` of a JVM test: what ICU writes for en-US, done with `java.time` for the skeletons the screens use
 * (docs/app-android.md §10). The pure functions are what is under test; this stands in for the Android formatters
 * (step 3, `services/`) so their output can be compared as whole sentences. A locale with the `hc-h23` extension
 * (`en-US-u-hc-h23`) writes 24-hour times, as the 24-hour switch does on the device.
 */
class JvmFormatters(override val locale: Locale = Locale.US) : Formatters {
    private val is24Hour: Boolean = (locale.getUnicodeLocaleType("hc") ?: "") in setOf("h23", "h24")

    override fun date(skeleton: String, instant: Instant, zone: ZoneId): String {
        val time = instant.atZone(zone)
        val fields = Fields(skeleton)
        return listOfNotNull(
            fields.dayPart(time),
            fields.timePart(time),
        ).joinToString(if (fields.day) ", " else " ")
    }

    override fun interval(skeleton: String, from: Instant, to: Instant, zone: ZoneId): String {
        val start = from.atZone(zone)
        val end = to.atZone(zone)
        val fields = Fields(skeleton)
        if (!end.isAfter(start)) return date(skeleton, from, zone)
        val sameDay = start.toLocalDate() == end.toLocalDate()
        if (fields.time) {
            if (!sameDay) return date(skeleton, from, zone) + " – " + date(skeleton, to, zone)
            val startTime = fields.timePart(start)!!
            val endTime = fields.timePart(end)!!
            val times = if (!is24Hour && start.sameDayPeriod(end)) {
                "${startTime.substringBefore(' ')} – $endTime"
            } else {
                "$startTime – $endTime"
            }
            val day = fields.dayPart(start)
            return if (day != null) "$day, $times" else times
        }
        if (sameDay) return fields.dayPart(start)!!
        if (fields.weekday) return fields.dayPart(start) + " – " + fields.dayPart(end)
        // A plain date range shares what both ends have: the month, the year.
        val sameYear = start.year == end.year
        val sameMonth = sameYear && start.month == end.month
        val year = if (fields.year) ", ${end.year}" else ""
        return when {
            sameMonth -> "${start.monthShort()} ${start.dayOfMonth} – ${end.dayOfMonth}$year"
            sameYear -> "${start.monthShort()} ${start.dayOfMonth} – ${end.monthShort()} ${end.dayOfMonth}$year"
            else -> "${start.monthShort()} ${start.dayOfMonth}, ${start.year} – ${end.monthShort()} ${end.dayOfMonth}, ${end.year}"
        }
    }

    override fun relative(instant: Instant, now: Instant): String {
        val span = RelativeSpan.between(instant, now)
        val unit = span.unit.name.lowercase().removeSuffix("s")
        val named = when (span.unit) {
            RelativeSpan.Unit.DAYS -> if (span.isPast) "yesterday" else "tomorrow"
            RelativeSpan.Unit.WEEKS, RelativeSpan.Unit.MONTHS, RelativeSpan.Unit.YEARS -> if (span.isPast) "last $unit" else "next $unit"
            RelativeSpan.Unit.SECONDS, RelativeSpan.Unit.MINUTES, RelativeSpan.Unit.HOURS -> null
        }
        if (span.count == 1L && named != null) return named
        val words = "${span.count} $unit" + if (span.count == 1L) "" else "s"
        return if (span.isPast) "$words ago" else "in $words"
    }

    override fun duration(seconds: Long, units: Set<DurationUnit>, width: DurationWidth): String {
        var left = seconds
        val parts = mutableListOf<String>()
        for (unit in DurationUnit.entries) {
            if (unit !in units) continue
            val size = when (unit) {
                DurationUnit.DAYS -> 86_400L
                DurationUnit.HOURS -> 3600L
                DurationUnit.MINUTES -> 60L
            }
            val count = left / size
            left %= size
            if (count > 0) parts += name(count, unit, width)
        }
        if (parts.isEmpty()) {
            val smallest = DurationUnit.entries.last { it in units }
            parts += name(0, smallest, width)
        }
        return parts.joinToString(", ")
    }

    override fun list(items: List<String>): String = items.joinToString(", ")

    private fun name(count: Long, unit: DurationUnit, width: DurationWidth): String {
        val word = when (width) {
            DurationWidth.WIDE -> when (unit) {
                DurationUnit.DAYS -> if (count == 1L) "day" else "days"
                DurationUnit.HOURS -> if (count == 1L) "hour" else "hours"
                DurationUnit.MINUTES -> if (count == 1L) "minute" else "minutes"
            }
            DurationWidth.ABBREVIATED -> when (unit) {
                DurationUnit.DAYS -> if (count == 1L) "day" else "days"
                DurationUnit.HOURS -> "hr"
                DurationUnit.MINUTES -> "min"
            }
        }
        return "$count $word"
    }

    /** What an ICU skeleton asks for, read letter by letter. */
    private inner class Fields(skeleton: String) {
        val year = 'y' in skeleton
        val monthWide = skeleton.contains("MMMM")
        val month = 'M' in skeleton
        val weekdayWide = skeleton.contains("EEEE")
        val weekday = 'E' in skeleton
        val day = 'd' in skeleton
        val time = 'j' in skeleton || 'h' in skeleton || 'H' in skeleton
        val minutes = 'm' in skeleton

        /** "Mon, Oct 5", "Monday, October 5", "Sep 20, 2026", "October 2026", "Mon"; null when the skeleton has no date part. */
        fun dayPart(time: ZonedDateTime): String? {
            val parts = mutableListOf<String>()
            if (weekday) {
                parts += time.dayOfWeek.getDisplayName(if (weekdayWide) TextStyle.FULL else TextStyle.SHORT, locale)
            }
            val monthName = if (monthWide) time.month.getDisplayName(TextStyle.FULL, locale) else time.monthShort()
            if (month && day) {
                parts += "$monthName ${time.dayOfMonth}" + if (year) ", ${time.year}" else ""
            } else if (month) {
                // A month on its own: no comma before the year ("October 2026").
                parts += monthName + if (year) " ${time.year}" else ""
            }
            return parts.takeIf { it.isNotEmpty() }?.joinToString(", ")
        }

        /** "4:30 PM" or "16:30"; null when the skeleton has no time. */
        fun timePart(time: ZonedDateTime): String? {
            if (!this.time) return null
            val period = if (time.hour < 12) "AM" else "PM"
            val hour = (time.hour + 11) % 12 + 1
            if (!minutes) return if (is24Hour) String.format(locale, "%02d", time.hour) else "$hour $period"
            if (is24Hour) return String.format(locale, "%02d:%02d", time.hour, time.minute)
            return String.format(locale, "%d:%02d %s", hour, time.minute, period)
        }
    }

    private fun ZonedDateTime.monthShort(): String = month.getDisplayName(TextStyle.SHORT, locale)

    private fun ZonedDateTime.sameDayPeriod(other: ZonedDateTime): Boolean = (hour < 12) == (other.hour < 12)

    companion object {
        val en = JvmFormatters()

        /** The 24-hour switch, as a locale carries it. */
        val en24 = JvmFormatters(Locale.forLanguageTag("en-US-u-hc-h23"))
    }
}
