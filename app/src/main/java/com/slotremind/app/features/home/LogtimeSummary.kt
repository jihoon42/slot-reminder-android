package com.slotremind.app.features.home

import com.slotremind.app.model.LogtimeMonth
import java.time.Instant
import java.time.YearMonth
import kotlin.math.ceil

/**
 * What the Home tab says about the month's logtime (docs/app-ios.md §4 "Home"), computed from the days the server
 * lists: the month's total, what counts once each day is cut at the campus's cap, how far each baseline is, and what
 * a day has to count from here on to reach the next one. Pure, so the tables in `LogtimeSummaryTest` cover it; by
 * the spec's definitions the sums equal the server's `total_seconds` and `counted_seconds`.
 */
data class LogtimeSummary(
    /** The intra's total: every day as logged. */
    val totalSeconds: Int,
    /** Every day cut at the cap, summed: what the campus counts. */
    val countedSeconds: Int,
    /** Days whose logged time went over the cap. */
    val daysOverCap: Int,
    /** The marks, ascending. */
    val baselines: List<Baseline>,
    /**
     * Days from today through the month's last day, today included, in the month's zone; 0 when the month is not
     * the current one there.
     */
    val daysLeft: Int,
) {
    /** One of the campus's monthly marks and where the month stands to it. */
    data class Baseline(
        val hours: Int,
        /** Counted time over the mark, at most 1. */
        val fraction: Float,
        /** What is left to the mark; 0 once it is reached. */
        val remainingSeconds: Int,
    ) {
        val isReached: Boolean
            get() = remainingSeconds == 0
    }

    /** What went over the cap and does not count. */
    val uncountedSeconds: Int
        get() = totalSeconds - countedSeconds

    /** The first mark not reached yet. */
    val nextBaseline: Baseline?
        get() = baselines.firstOrNull { !it.isReached }

    /** There are marks and every one is reached: nothing is left to pace towards. */
    val isEveryBaselineReached: Boolean
        get() = baselines.isNotEmpty() && nextBaseline == null

    /**
     * What each of the days left has to count for the next mark to be reached by the end of the month, rounded up;
     * null without a mark to reach or a day left.
     */
    val secondsPerDayNeeded: Int?
        get() {
            val next = nextBaseline ?: return null
            if (daysLeft <= 0) return null
            return ceil(next.remainingSeconds.toDouble() / daysLeft).toInt()
        }

    companion object {
        fun make(month: LogtimeMonth, now: Instant): LogtimeSummary {
            val total = month.days.sumOf { it.seconds }
            val counted = month.days.sumOf { counted(it.seconds, month.dailyCapHours) }
            val capSeconds = month.dailyCapHours?.let { it * SECONDS_PER_HOUR }
            val over = if (capSeconds == null) 0 else month.days.count { it.seconds > capSeconds }
            return LogtimeSummary(
                totalSeconds = total,
                countedSeconds = counted,
                daysOverCap = over,
                baselines = month.baselineHours.sorted().map { baseline(it, counted) },
                daysLeft = daysLeft(month, now),
            )
        }

        /** A day's time as the campus counts it: cut at the cap, as it is without one. */
        fun counted(seconds: Int, capHours: Int?): Int = if (capHours == null) seconds else minOf(seconds, capHours * SECONDS_PER_HOUR)

        fun baseline(hours: Int, countedSeconds: Int): Baseline {
            val mark = hours * SECONDS_PER_HOUR
            if (mark <= 0) return Baseline(hours, 1f, 0)
            return Baseline(
                hours = hours,
                fraction = minOf(countedSeconds.toDouble() / mark, 1.0).toFloat(),
                remainingSeconds = maxOf(mark - countedSeconds, 0),
            )
        }

        /** Today through the month's last day in the month's zone, when `now` falls in that month there. */
        fun daysLeft(month: LogtimeMonth, now: Instant): Int {
            val today = now.atZone(month.zone).toLocalDate()
            if (YearMonth.from(today) != month.month) return 0
            return maxOf(month.month.lengthOfMonth() - today.dayOfMonth + 1, 0)
        }

        private const val SECONDS_PER_HOUR = 3600
    }
}
