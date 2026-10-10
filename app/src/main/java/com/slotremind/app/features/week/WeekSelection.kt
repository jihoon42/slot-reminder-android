package com.slotremind.app.features.week

import com.slotremind.app.model.TimeRules
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs

/**
 * Which week the grid shows (docs/app-ios.md §4): the one with today in it until the user moves, then the Monday
 * they moved to. Following today rather than remembering its Monday means the grid turns over by itself when a new
 * week begins. A value: every move gives a new one, for a `MutableState`.
 */
data class WeekSelection(
    /** null follows today; otherwise a Monday 00:00 in the display zone. */
    val pinned: Instant? = null,
) {
    /** What the "Today" button does (docs/app-ios.md §4). */
    enum class TodayAction {
        /** Another week is showing: go back to this one. */
        SHOW_CURRENT_WEEK,

        /** This week is showing: scroll to an hour before now. */
        SCROLL_TO_NOW,
    }

    /** The Monday 00:00 to show, given the Monday of the week with today in it. */
    fun weekStart(current: Instant): Instant = pinned ?: current

    fun showsCurrentWeek(current: Instant): Boolean = weekStart(current) == current

    /** Moves by whole weeks. Arriving at the current week goes back to following today. */
    fun moved(by: Int, current: Instant, zone: ZoneId): WeekSelection {
        val target = TimeRules.weekStart(weekStart(current), by, zone)
        return WeekSelection(pinned = if (target == current) null else target)
    }

    fun showingCurrentWeek(): WeekSelection = WeekSelection(pinned = null)

    /** The week with `instant` in it (a tapped notification, docs/app-ios.md §5.3): pinned, unless it is the current week, which is followed. */
    fun showing(weekContaining: Instant, current: Instant, zone: ZoneId): WeekSelection {
        val target = TimeRules.weekStart(weekContaining, zone)
        return WeekSelection(pinned = if (target == current) null else target)
    }

    fun todayAction(current: Instant): TodayAction =
        if (showsCurrentWeek(current)) TodayAction.SCROLL_TO_NOW else TodayAction.SHOW_CURRENT_WEEK
}

/**
 * When the grid goes to its first scroll position by itself (docs/design.md §5.6): when it first shows, and once
 * more when the week it shows has been loaded for the first time, from the cache or the server. The grid is on screen
 * before its week is read; a week that arrives with all-day events puts the strip above the time axis, the scrolling
 * area gets that much shorter, and a first position at the end of the axis is left with its last hour under the
 * navigation bar. After that the position is the user's.
 */
class WeekFirstScroll(hasAppeared: Boolean = false, hasShownLoadedWeek: Boolean = false) {
    /** The grid has come on screen once. Read back by the screen to survive a process death (`rememberSaveable`). */
    var hasAppeared: Boolean = hasAppeared
        private set

    /** A loaded week has been shown since the grid appeared. */
    var hasShownLoadedWeek: Boolean = hasShownLoadedWeek
        private set

    /** The grid came on screen. True when it should scroll to its first position: the first time only, not on every return to its tab. */
    fun appeared(isLoaded: Boolean): Boolean {
        if (hasAppeared) return false
        hasAppeared = true
        hasShownLoadedWeek = isLoaded
        return true
    }

    /**
     * The week on screen was loaded, or a week that is not loaded yet took its place. True when the grid should
     * scroll to its first position again: once, for the first week that arrives after the grid appeared.
     */
    fun loadedChanged(isLoaded: Boolean): Boolean {
        if (!hasAppeared || !isLoaded || hasShownLoadedWeek) return false
        hasShownLoadedWeek = true
        return true
    }
}

/** Reads a finished drag on the grid as a move between weeks. */
object WeekSwipe {
    /** Shorter drags are scrolling that drifted sideways, in dp. */
    const val MINIMUM_DISTANCE = 48f

    /**
     * +1 for a swipe towards the leading edge (the next week), −1 the other way; null unless the drag was long
     * enough and at least twice as wide as it was tall.
     */
    fun weekDelta(dx: Float, dy: Float): Int? {
        val horizontal = abs(dx)
        if (horizontal < MINIMUM_DISTANCE || horizontal <= 2 * abs(dy)) return null
        return if (dx < 0) 1 else -1
    }
}

/** What sits over a grid that has no blocks. */
enum class WeekPlaceholder {
    /** The week is being read for the first time. */
    LOADING,

    /** The week is loaded and has nothing in it: the reassuring state (design.md §1.4). */
    EMPTY,
    ;

    companion object {
        /**
         * null when the grid has something to show, and when a week could not be loaded at all — there is nothing
         * true to say over it, and the status line reports the failure.
         */
        fun make(isLoaded: Boolean, isLoading: Boolean, layout: WeekLayout): WeekPlaceholder? {
            if (!isLoaded) return if (isLoading) LOADING else null
            return if (layout.days.all { it.blocks.isEmpty() && it.allDay.isEmpty() }) EMPTY else null
        }
    }
}
