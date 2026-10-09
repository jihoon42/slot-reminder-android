package com.slotremind.app.model

import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters

/** `[start, end)`: a half-open span of instants. */
data class InstantRange(val start: Instant, val end: Instant) {
    operator fun contains(instant: Instant): Boolean = !instant.isBefore(start) && instant.isBefore(end)
}

/**
 * The time rules of docs/app-ios.md §5.4 (app-android.md §5.4): server instants are UTC, everything the user sees
 * is in one zone (`ZoneId.systemDefault()` in the app, a parameter here so tests can pin it), and weeks always
 * start on Monday. Every date computation in the app goes through `java.time` with the zone given.
 */
object TimeRules {
    const val MINUTES_PER_DAY = 24 * 60

    /** Monday 00:00 of the week that contains `instant`, as an instant. */
    fun weekStart(containing: Instant, zone: ZoneId): Instant {
        val monday = containing.atZone(zone).toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        return monday.atStartOfDay(zone).toInstant()
    }

    /** `[Monday 00:00, next Monday 00:00)`. 168 hours except in a week with a DST transition. */
    fun weekRange(start: Instant, zone: ZoneId): InstantRange = InstantRange(start, weekStart(start, 1, zone))

    /** The Monday `weeks` weeks after (or, negative, before) `start`, which must itself be a Monday 00:00. */
    fun weekStart(start: Instant, offsetBy: Int, zone: ZoneId): Instant =
        start.atZone(zone).plusWeeks(offsetBy.toLong()).toInstant()

    fun startOfDay(instant: Instant, zone: ZoneId): Instant =
        instant.atZone(zone).toLocalDate().atStartOfDay(zone).toInstant()

    /** The local midnight `days` days after `day` (itself a local midnight). Crosses DST transitions correctly. */
    fun day(day: Instant, offsetBy: Int, zone: ZoneId): Instant = day.atZone(zone).plusDays(offsetBy.toLong()).toInstant()

    /**
     * Wall-clock minutes after local midnight (`10:30` → 630), seconds dropped. On the 25-hour day a DST transition
     * makes, the repeated hour maps onto the same minutes twice; the grid accepts that (app-ios.md §7).
     */
    fun wallClockMinutes(instant: Instant, zone: ZoneId): Int {
        val time = instant.atZone(zone)
        return time.hour * 60 + time.minute
    }

    /**
     * The quarter hour at or after `instant`, on the wall clock of `zone`: 10:07 → 10:15, 10:15:00 → 10:15,
     * 10:15:01 → 10:30. 42 opens slots in quarter hours, and every zone's offset is a multiple of fifteen minutes
     * (Kathmandu's +05:45 included), so this is also the next slot boundary. Across a DST transition the wall clock
     * may repeat or skip an hour; the result is still the instant a few minutes ahead.
     */
    fun quarterHourCeiling(instant: Instant, zone: ZoneId): Instant {
        val time = instant.atZone(zone)
        val past = time.minute % 15
        if (past == 0 && time.second == 0 && time.nano == 0) return instant
        val aheadSeconds = (15 - past) * 60L - time.second
        return instant.plusSeconds(aheadSeconds).minusNanos(time.nano.toLong())
    }

    /** [wallClockMinutes] rounded up when `instant` has seconds, so an end time never lands before it should. */
    fun wallClockMinutesRoundedUp(instant: Instant, zone: ZoneId): Int {
        val time = instant.atZone(zone)
        val minutes = time.hour * 60 + time.minute
        return if (time.second > 0) minutes + 1 else minutes
    }

    /** `yyyy-MM-dd` of `instant` in `zone`; the agenda cache's file name for a week start. */
    fun localDateKey(instant: Instant, zone: ZoneId): String =
        instant.atZone(zone).toLocalDate().format(DateTimeFormatter.ISO_LOCAL_DATE)

    /**
     * `minute` after midnight on `day` in `zone`: the instant a picked time stands for; what follows it where a clock
     * change skips the time, the first pass where one repeats it.
     */
    fun instantAt(day: java.time.LocalDate, minute: Int, zone: ZoneId): Instant =
        day.atTime(minute / 60, minute % 60).atZone(zone).toInstant()
}
