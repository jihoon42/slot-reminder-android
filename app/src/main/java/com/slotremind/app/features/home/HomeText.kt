package com.slotremind.app.features.home

import com.slotremind.app.R
import com.slotremind.app.features.detail.DetailText
import com.slotremind.app.features.week.WeekStatusText
import com.slotremind.app.model.Exam
import com.slotremind.app.text.DurationUnit
import com.slotremind.app.text.DurationWidth
import com.slotremind.app.text.Formatters
import com.slotremind.app.text.Skeletons
import com.slotremind.app.text.Strings
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/**
 * The Home tab's words (docs/app-ios.md §4 "Home"): hours and minutes through [Formatters], sentences through
 * [Strings]; nothing is put together by hand (app-ios.md §5.4, §8).
 */
object HomeText {
    private val HOURS_AND_MINUTES = setOf(DurationUnit.HOURS, DurationUnit.MINUTES)

    /** "47 hr, 30 min": an amount of logtime, in hours and minutes. */
    fun time(seconds: Int, formatters: Formatters): String =
        formatters.duration(maxOf(seconds, 0).toLong(), HOURS_AND_MINUTES, DurationWidth.ABBREVIATED)

    /** "40 hr": a baseline or a cap, in whole hours. */
    fun hours(hours: Int, formatters: Formatters): String =
        formatters.duration(hours * SECONDS_PER_HOUR, setOf(DurationUnit.HOURS), DurationWidth.ABBREVIATED)

    /** "October 2026": the month the logtime is of, in its own zone. */
    fun monthTitle(month: YearMonth, zone: ZoneId, formatters: Formatters): String =
        formatters.date(Skeletons.MONTH_YEAR, month.atDay(1).atStartOfDay(zone).toInstant(), zone)

    /** "Mon, Oct 5": a day of the month, in its own zone. */
    fun dayTitle(day: LocalDate, zone: ZoneId, formatters: Formatters): String =
        formatters.date(Skeletons.WEEKDAY_SHORT_MONTH_DAY, day.atStartOfDay(zone).toInstant(), zone)

    /** "48 hr, 55 min logged": the intra's total, said when the cap took something off it. */
    fun logged(totalSeconds: Int, strings: Strings, formatters: Formatters): String =
        strings.get(R.string.logged, time(totalSeconds, formatters))

    /** "Updated 25 minutes ago", or the line for a mirror that has not read the intra yet. */
    fun updated(asOf: Instant?, now: Instant, strings: Strings, formatters: Formatters): String {
        if (asOf == null) return notReadYet(strings)
        return strings.get(R.string.updated, WeekStatusText.relative(asOf, now, strings, formatters))
    }

    /** The worker has not read the intra for this account yet (`as_of` null). */
    fun notReadYet(strings: Strings): String = strings.get(R.string.not_read_from_the_intra_yet)

    /** "7 hr, 30 min to go": what is left to a baseline. */
    fun remaining(seconds: Int, strings: Strings, formatters: Formatters): String =
        strings.get(R.string.to_go, time(seconds, formatters))

    /** The baseline is reached. */
    fun reached(strings: Strings): String = strings.get(R.string.reached)

    /** "Days count up to 12 hr each.": the campus's cap, as a footer. */
    fun capNote(capHours: Int, strings: Strings, formatters: Formatters): String =
        strings.get(R.string.days_count_up_to_each, hours(capHours, formatters))

    /**
     * "On 1 day, 1 hr, 25 min went over the cap and did not count." The count comes first: the plural rule reads
     * the first number.
     */
    fun overCapNote(uncountedSeconds: Int, days: Int, strings: Strings, formatters: Formatters): String =
        strings.plural(R.plurals.on_days_went_over_the_cap_and_did_not_co, days, days, time(uncountedSeconds, formatters))

    /** "15 days left · 2 hr, 10 min a day reaches 80 hr." */
    fun paceNote(daysLeft: Int, secondsPerDay: Int, baselineHours: Int, strings: Strings, formatters: Formatters): String =
        strings.plural(R.plurals.days_left_a_day_reaches, daysLeft, daysLeft, time(secondsPerDay, formatters), hours(baselineHours, formatters))

    /** "15 days left this month.": with every mark reached, what the pace line said of the month. */
    fun daysLeftNote(daysLeft: Int, strings: Strings): String =
        strings.plural(R.plurals.days_left_this_month, daysLeft, daysLeft)

    /**
     * "Fri, Oct 17, 10:00 AM – 1:00 PM · Cluster 3 · in 2 days": an exam row's second line — the same shape as an
     * Upcoming row's; without a place when the intra gives none, "Now" once the exam has begun.
     */
    fun examSubtitle(exam: Exam, now: Instant, zone: ZoneId, strings: Strings, formatters: Formatters): String {
        val time = DetailText.timeRange(exam.beginAt, exam.endAt, zone, formatters)
        val remaining = if (exam.beginAt.isAfter(now)) formatters.relative(exam.beginAt, now) else strings.get(R.string.now)
        val place = exam.place ?: return strings.get(R.string.two_apart, time, remaining)
        return strings.get(R.string.three_apart, time, place, remaining)
    }

    /** "3 hr": how long an exam lasts. */
    fun length(exam: Exam, formatters: Formatters): String =
        formatters.duration(Duration.between(exam.beginAt, exam.endAt).seconds, HOURS_AND_MINUTES, DurationWidth.ABBREVIATED)

    private const val SECONDS_PER_HOUR = 3600L
}
