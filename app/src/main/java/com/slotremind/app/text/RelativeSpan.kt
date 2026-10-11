package com.slotremind.app.text

import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

/**
 * How far an instant is from now, as the one whole unit a relative time is said in: "2 minutes ago", "in 3 hours",
 * "tomorrow", "next week". What iOS's `RelativeFormatStyle` decides before ICU writes the words — the largest unit
 * that is not zero, in whole numbers of it. Only the unit is chosen here; the words are the platform's
 * ([Formatters.relative]).
 *
 * @property count how many of [unit], never negative; zero only for seconds.
 * @property isPast the instant is at or before now.
 */
data class RelativeSpan(val count: Long, val unit: Unit, val isPast: Boolean) {
    enum class Unit { SECONDS, MINUTES, HOURS, DAYS, WEEKS, MONTHS, YEARS }

    companion object {
        private const val SECONDS_PER_MINUTE = 60L
        private const val SECONDS_PER_HOUR = 3_600L
        private const val SECONDS_PER_DAY = 86_400L
        private const val DAYS_PER_WEEK = 7L
        private const val MONTHS_PER_YEAR = 12L

        /**
         * Seconds under a minute, minutes under an hour, hours under a day, days under a week, weeks under a
         * calendar month, then months and years. Months are the calendar's, counted in UTC: a relative time has no
         * zone of its own, and a month away is said the same in all of them.
         */
        fun between(instant: Instant, now: Instant): RelativeSpan {
            val isPast = !instant.isAfter(now)
            val (earlier, later) = if (isPast) instant to now else now to instant
            val seconds = Duration.between(earlier, later).seconds
            val months = ChronoUnit.MONTHS.between(earlier.atOffset(ZoneOffset.UTC), later.atOffset(ZoneOffset.UTC))
            val (count, unit) = when {
                seconds < SECONDS_PER_MINUTE -> seconds to Unit.SECONDS
                seconds < SECONDS_PER_HOUR -> seconds / SECONDS_PER_MINUTE to Unit.MINUTES
                seconds < SECONDS_PER_DAY -> seconds / SECONDS_PER_HOUR to Unit.HOURS
                seconds < DAYS_PER_WEEK * SECONDS_PER_DAY -> seconds / SECONDS_PER_DAY to Unit.DAYS
                months < 1 -> seconds / (DAYS_PER_WEEK * SECONDS_PER_DAY) to Unit.WEEKS
                months < MONTHS_PER_YEAR -> months to Unit.MONTHS
                else -> months / MONTHS_PER_YEAR to Unit.YEARS
            }
            return RelativeSpan(count, unit, isPast)
        }
    }
}
