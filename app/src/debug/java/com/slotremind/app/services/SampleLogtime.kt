package com.slotremind.app.services

import com.slotremind.app.model.LogtimeDay
import com.slotremind.app.model.LogtimeMonth
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/**
 * The month of logtime behind the fake server, the previews and the tests (docs/app-ios.md §9): the pattern the
 * server's demo seed lays down (`internal/demo/seed.go`), hung on the day the app is started — weekdays five, six or
 * seven hours by the day of the week, Saturdays three, Sundays nothing, today a morning's worth, and the nearest day
 * before today that is not a Sunday a long one over the daily cap. The campus is Gyeongsan-like: marks at 40 and 80
 * hours, a day counted up to 12.
 */
object SampleLogtime {
    val BASELINE_HOURS = listOf(40, 80)
    const val DAILY_CAP_HOURS = 12

    /** The one day over the cap: a crunch before a deadline, so the cap shows at work. */
    const val LONG_DAY_HOURS = 13.5
    const val TODAY_HOURS = 2.5

    /**
     * `getLogtime` for `requested` (null for the current month): the pattern for the current month in `zone`, an
     * empty month for any other — the fake server keeps no history.
     */
    fun month(requested: YearMonth?, now: Instant, asOf: Instant?, zone: ZoneId): LogtimeMonth {
        val current = YearMonth.from(now.atZone(zone))
        val month = requested ?: current
        val listed = if (month == current) days(now, zone) else emptyList()
        return LogtimeMonth(
            month = month, timeZoneId = zone.id, isEnabled = true, asOf = asOf, days = listed,
            totalSeconds = listed.sumOf { it.seconds }, countedSeconds = listed.sumOf { it.countedSeconds },
            baselineHours = BASELINE_HOURS, dailyCapHours = DAILY_CAP_HOURS,
        )
    }

    /**
     * The days of the current month up to today, as the seed lays them; each day's `counted_seconds` is its
     * `seconds` cut at the cap, as the server reads it back.
     */
    fun days(now: Instant, zone: ZoneId): List<LogtimeDay> {
        val today = now.atZone(zone).toLocalDate()

        /** Sunday = 0 … Saturday = 6, as the seed counts them. */
        fun weekday(day: Int): Int = LocalDate.of(today.year, today.month, day).dayOfWeek.value % 7
        val longDay = (today.dayOfMonth - 1 downTo 1).firstOrNull { weekday(it) != 0 }
        return (1..today.dayOfMonth).mapNotNull { day ->
            val weekday = weekday(day)
            if (weekday == 0) return@mapNotNull null
            val hours = if (weekday == 6) 3.0 else 5.0 + weekday % 3
            val worked = when (day) {
                today.dayOfMonth -> TODAY_HOURS
                longDay -> LONG_DAY_HOURS
                else -> hours
            }
            val seconds = (worked * 3600).toInt()
            LogtimeDay(LocalDate.of(today.year, today.month, day), seconds, minOf(seconds, DAILY_CAP_HOURS * 3600))
        }
    }
}
