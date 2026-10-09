package com.slotremind.app.features.week

import com.slotremind.app.R
import com.slotremind.app.model.ApiFailure
import com.slotremind.app.model.SyncState
import com.slotremind.app.model.TimeZoneMismatch
import com.slotremind.app.text.Formatters
import com.slotremind.app.text.Strings
import java.time.Duration
import java.time.Instant

/**
 * What the Week tab says between its toolbar and the grid (docs/app-ios.md §4): one status line that is always
 * there, and at most one banner — a paused sync comes before a time zone that differs, so the grid of a small phone
 * keeps its room. Pure: `WeekStatusBar` (step 4) draws it.
 */
data class WeekStatus(val line: Line, val banner: Banner?) {
    /** The line under the toolbar. It keeps its height whatever it says, so the grid below does not move. */
    sealed interface Line {
        /** Nothing to say: nothing is loaded yet, or the account has no sync to report (demo). */
        data object Blank : Line

        /** A refresh is under way. */
        data object Updating : Line

        /** The 42 data is as of this moment (the agenda's `last_sync_at`). */
        data class Updated(val lastSyncAt: Instant) : Line

        /** The last load failed and what is shown comes from the cache; null when no sync time is known. */
        data class Offline(val lastSyncAt: Instant?) : Line
    }

    sealed interface Banner {
        /** The server paused the 42 sync until the user signs in to 42 again. */
        data object Paused : Banner

        /** The device is in one zone and the server schedules in another. */
        data class TimeZone(val mismatch: TimeZoneMismatch) : Banner
    }

    companion object {
        /**
         * @param mismatch `AgendaStore.timeZoneMismatch`.
         * @param isDemo the demo account is shared and has no sync: it gets no banner.
         * @param isKept whether the user answered "Keep" to this pair of zones (`BannerDismissals`).
         */
        fun make(
            syncState: SyncState,
            isLoading: Boolean,
            mismatch: TimeZoneMismatch?,
            isDemo: Boolean,
            isKept: (TimeZoneMismatch) -> Boolean,
        ): WeekStatus = WeekStatus(
            line = line(syncState, isLoading),
            banner = banner(syncState, mismatch, isDemo, isKept),
        )

        fun line(syncState: SyncState, isLoading: Boolean): Line {
            if (isLoading) return Line.Updating
            return when (syncState) {
                SyncState.Unknown -> Line.Blank
                is SyncState.Synced -> syncState.lastSyncAt?.let(Line::Updated) ?: Line.Blank
                is SyncState.Paused -> syncState.lastSyncAt?.let(Line::Updated) ?: Line.Blank
                is SyncState.Offline -> Line.Offline(syncState.lastSyncAt)
            }
        }

        fun banner(
            syncState: SyncState,
            mismatch: TimeZoneMismatch?,
            isDemo: Boolean,
            isKept: (TimeZoneMismatch) -> Boolean,
        ): Banner? {
            if (isDemo) return null
            if (syncState is SyncState.Paused) return Banner.Paused
            if (mismatch != null && !isKept(mismatch)) return Banner.TimeZone(mismatch)
            return null
        }
    }
}

/** The status line's words, and what a failed time zone change says in its banner (docs/app-ios.md §5.4, §8). */
object WeekStatusText {
    /** A sync this recent is "just now": the line is redrawn once a minute, and seconds would stand still on it. */
    const val JUST_NOW_SECONDS = 60L

    /** null for a blank line. */
    fun text(line: WeekStatus.Line, now: Instant, strings: Strings, formatters: Formatters): String? = when (line) {
        WeekStatus.Line.Blank -> null
        WeekStatus.Line.Updating -> strings.get(R.string.updating)
        is WeekStatus.Line.Updated -> strings.get(R.string.updated, relative(line.lastSyncAt, now, strings, formatters))
        is WeekStatus.Line.Offline -> line.lastSyncAt?.let { lastSyncAt ->
            strings.get(R.string.offline_last_updated, relative(lastSyncAt, now, strings, formatters))
        } ?: strings.get(R.string.offline)
    }

    /** "2 minutes ago", "yesterday"; "just now" within the first minute, and for a time `now` has not reached yet. */
    fun relative(instant: Instant, now: Instant, strings: Strings, formatters: Formatters): String {
        if (Duration.between(instant, now).seconds < JUST_NOW_SECONDS) return strings.get(R.string.just_now)
        return formatters.relative(instant, now)
    }

    /**
     * One line for the time zone banner when `updateMe` failed. A 400 means the server does not know the zone;
     * anything else is said as it is everywhere.
     */
    fun timeZoneFailure(failure: ApiFailure, strings: Strings): String =
        if (failure is ApiFailure.Validation) {
            strings.get(R.string.the_server_did_not_accept_this_time_zone)
        } else {
            failure.message(strings)
        }
}
