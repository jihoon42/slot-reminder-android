package com.slotremind.app.model

import com.slotremind.app.api.parseApiDate
import java.time.Instant
import java.time.LocalDate

/**
 * Where a notification leads when it is opened (docs/app-ios.md §5.3, app-android.md §5.3): read from a push's
 * data — `kind` and the deep-link keys the server puts beside it — or from a row of the history. Nothing here looks
 * anything up; `Router.resolve` does (step 3), on the Week tab.
 */
sealed interface PushRoute {
    /** `evaluation_id`: the evaluation's detail sheet, found in the agenda or on the server, cancelled or not. */
    data class Evaluation(val id: Long) : PushRoute

    /** `window_begin`/`window_end`: what remains of the open slot window overlapping that range, or just that time. */
    data class SlotWindow(val begin: Instant, val end: Instant?) : PushRoute

    /** `date` of a daily digest: the week with that day, at the first scroll position. */
    data class Day(val date: LocalDate) : PushRoute

    /** The 42 login expired: sign in again, as from the paused-sync banner. */
    data object Login : PushRoute

    /** A kind this app does not know, or a payload without what its kind needs: the Week tab and nothing more. */
    data object Week : PushRoute

    companion object {
        /**
         * The route of a payload of `kind`. FCM carries every value of `data` as text, so numbers and dates are read
         * from strings; whatever does not parse makes the route [Week]. A conflict notice names an evaluation or a
         * window.
         */
        fun of(kind: NotificationItem.Kind?, data: Map<String, String>): PushRoute {
            val evaluation = JsonValues.integer(data["evaluation_id"])?.let(::Evaluation)
            val window = JsonValues.instant(data["window_begin"])?.let { begin ->
                SlotWindow(begin, JsonValues.instant(data["window_end"]))
            }
            return when (kind) {
                NotificationItem.Kind.EVALUATION_CREATED,
                NotificationItem.Kind.EVALUATION_CANCELLED,
                NotificationItem.Kind.EVALUATION_RESCHEDULED,
                NotificationItem.Kind.EVALUATION_REMINDER,
                -> evaluation ?: Week
                NotificationItem.Kind.SLOT_REMINDER -> window ?: Week
                NotificationItem.Kind.CONFLICT -> evaluation ?: window ?: Week
                NotificationItem.Kind.DAILY_DIGEST -> data["date"]?.let(::parseApiDate)?.let(::Day) ?: Week
                NotificationItem.Kind.INTRA_TOKEN_INVALID -> Login
                null -> Week
            }
        }

        /**
         * The route of a row of the history (docs/app-ios.md §4), the same as the push about it would have; null for
         * a row that opens nothing (the daily digest, the expired login).
         */
        fun from(item: NotificationItem): PushRoute? {
            item.evaluationId?.let { return Evaluation(it) }
            item.slotWindowBegin?.let { return SlotWindow(it, item.slotWindowEnd) }
            return null
        }
    }
}

/** A push as the messaging service hands it on: what kind of notification it was, which one, and where it leads. */
data class PushNotice(
    /** null for a kind this app does not know. */
    val kind: NotificationItem.Kind?,
    val notificationId: Long? = null,
    val route: PushRoute,
) {
    /**
     * Whether the agenda may have changed with this notification: a booking, a cancellation, a move, a reminder of
     * something to be in the agenda, or a conflict with it.
     */
    val concernsAgenda: Boolean
        get() = when (kind) {
            NotificationItem.Kind.EVALUATION_CREATED,
            NotificationItem.Kind.EVALUATION_CANCELLED,
            NotificationItem.Kind.EVALUATION_RESCHEDULED,
            NotificationItem.Kind.EVALUATION_REMINDER,
            NotificationItem.Kind.SLOT_REMINDER,
            NotificationItem.Kind.CONFLICT,
            -> true
            NotificationItem.Kind.DAILY_DIGEST, NotificationItem.Kind.INTRA_TOKEN_INVALID, null -> false
        }

    companion object {
        /**
         * The `data` of an FCM message (`RemoteMessage.data`, also the extras a tapped notification puts on the
         * launcher intent): `kind`, `notification_id` and the deep-link keys, all as text.
         */
        fun fromData(data: Map<String, String>): PushNotice {
            val kind = NotificationItem.Kind.fromWire(data["kind"])
            return PushNotice(
                kind = kind,
                notificationId = JsonValues.integer(data["notification_id"]),
                route = PushRoute.of(kind, data),
            )
        }
    }
}
