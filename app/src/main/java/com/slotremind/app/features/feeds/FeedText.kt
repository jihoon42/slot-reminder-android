package com.slotremind.app.features.feeds

import com.slotremind.app.R
import com.slotremind.app.features.week.WeekStatusText
import com.slotremind.app.model.ApiFailure
import com.slotremind.app.model.Feed
import com.slotremind.app.text.Formatters
import com.slotremind.app.text.Skeletons
import com.slotremind.app.text.Strings
import java.time.Instant
import java.time.ZoneId

/**
 * The feed screens' words (docs/app-ios.md §4): what a feed includes, when it was made and last read. Dates go
 * through [Formatters], sentences through [Strings].
 */
object FeedText {
    /** What a feed can carry, in the order the rows show them. */
    enum class Source {
        EVALUATIONS,
        SLOTS,
        TIMETABLE,
        PERSONAL,
        ;

        fun name(strings: Strings): String = when (this) {
            EVALUATIONS -> strings.get(R.string.evaluations)
            SLOTS -> strings.get(R.string.open_slots)
            TIMETABLE -> strings.get(R.string.weekly_events)
            PERSONAL -> strings.get(R.string.events)
        }

        fun isIncluded(feed: Feed): Boolean = when (this) {
            EVALUATIONS -> feed.includesEvaluations
            SLOTS -> feed.includesSlots
            TIMETABLE -> feed.includesTimetable
            PERSONAL -> feed.includesPersonal
        }
    }

    /** "Evaluations, Open slots": the sources a feed carries, as a row's title; "Nothing" for an empty feed. */
    fun includes(feed: Feed, strings: Strings, formatters: Formatters): String {
        val names = Source.entries.filter { it.isIncluded(feed) }.map { it.name(strings) }
        if (names.isEmpty()) return strings.get(R.string.nothing)
        return formatters.list(names)
    }

    /** "Created Oct 7, 2026". */
    fun created(instant: Instant, zone: ZoneId, strings: Strings, formatters: Formatters): String =
        strings.get(R.string.created_53ea, formatters.date(Skeletons.YEAR_MONTH_DAY, instant, zone))

    /** What the server's answers to `createFeed` mean: no public address for feeds (503), too many feeds (400 naming `feeds`), or the usual. */
    fun creationFailure(failure: ApiFailure, strings: Strings): String = when {
        failure is ApiFailure.ServiceUnavailable -> strings.get(R.string.this_server_does_not_provide_calendar_fe)
        failure is ApiFailure.Validation && "feeds" in failure.fields -> strings.get(R.string.you_already_have_20_feeds_revoke_one_fir)
        else -> failure.message(strings)
    }

    /** "Last read 5 minutes ago", or that no calendar app has read it yet. */
    fun lastFetched(instant: Instant?, now: Instant, strings: Strings, formatters: Formatters): String {
        if (instant == null) return strings.get(R.string.not_read_by_a_calendar_yet)
        return strings.get(R.string.last_read_faa2, WeekStatusText.relative(instant, now, strings, formatters))
    }
}
