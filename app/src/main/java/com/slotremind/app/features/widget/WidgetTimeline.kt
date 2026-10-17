package com.slotremind.app.features.widget

import com.slotremind.app.model.AppLink
import com.slotremind.app.model.WidgetSnapshot
import java.time.Instant
import java.time.ZoneId

/**
 * What the widget draws at one moment (docs/app-ios.md §4.1, design.md §6): one of its three states, with what
 * that state says.
 */
sealed interface WidgetState {
    /** Nobody is signed in — there is no snapshot. */
    data object SignedOut : WidgetState

    /** The next evaluation: the first that has not ended, and whether it is under way. */
    data class Evaluation(val evaluation: WidgetSnapshot.Evaluation, val isUnderWay: Boolean) : WidgetState

    /**
     * No evaluation ahead: how many open slot windows remain in the next two days, and the nearest of them as what
     * can still be booked of it (`WidgetSnapshot.SlotWindow.remaining`). `next` is null when `count` is 0.
     */
    data class OpenSlots(val count: Int, val next: WidgetSnapshot.SlotWindow?) : WidgetState
}

/**
 * The widget's state as a pure function of the snapshot and the clock (docs/app-ios.md §4.1). iOS hands WidgetKit a
 * timeline of these — one entry at every moment the state can change, filled in every quarter hour; a `RemoteViews`
 * widget has no timeline, so Android draws the state at the moment it is asked to (app-android.md §4 "위젯").
 */
object WidgetTimeline {
    /**
     * The state at `at`. The evaluations and windows of the snapshot are by start, so the first evaluation that has
     * not ended is the next one; an evaluation under way is still that until it ends.
     */
    fun state(snapshot: WidgetSnapshot?, at: Instant, zone: ZoneId): WidgetState {
        if (snapshot == null) return WidgetState.SignedOut
        snapshot.evaluations.firstOrNull { it.endAt.isAfter(at) }?.let { evaluation ->
            return WidgetState.Evaluation(evaluation, isUnderWay = !evaluation.beginAt.isAfter(at))
        }
        val remaining = snapshot.slotWindows.mapNotNull { it.remaining(at, zone) }
        return WidgetState.OpenSlots(count = remaining.size, next = remaining.minByOrNull { it.beginAt })
    }
}

/**
 * The link a tap on the widget opens (docs/app-ios.md §4.1): `slotreminder://week`, the Week tab, with the day the
 * shown item is on — `?day=YYYY-MM-DD` in the display zone — so that the tab shows that day's week. The app reads it
 * with [AppLink]; the scheme is the one of the 42 login's callback.
 */
object WidgetLink {
    const val SCHEME = AppLink.SCHEME
    const val HOST = AppLink.HOST
    const val DAY_QUERY = AppLink.DAY_QUERY

    /** The link for `state`: the day of the next evaluation, of the nearest open window, or none. */
    fun url(state: WidgetState, zone: ZoneId): String = when (state) {
        WidgetState.SignedOut -> url(null, zone)
        is WidgetState.Evaluation -> url(state.evaluation.beginAt, zone)
        is WidgetState.OpenSlots -> url(state.next?.beginAt, zone)
    }

    fun url(day: Instant?, zone: ZoneId): String = AppLink.week(day?.atZone(zone)?.toLocalDate())
}
