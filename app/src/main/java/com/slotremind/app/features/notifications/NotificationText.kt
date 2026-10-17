package com.slotremind.app.features.notifications

import com.slotremind.app.R
import com.slotremind.app.model.ApiFailure
import com.slotremind.app.model.NotificationItem
import com.slotremind.app.model.PushRoute
import com.slotremind.app.model.TimeRules
import com.slotremind.app.text.Formatters
import com.slotremind.app.text.Skeletons
import com.slotremind.app.text.Strings
import java.time.Instant
import java.time.ZoneId

/**
 * The notification history's words (docs/app-ios.md §4). The icon of each kind is `AppIcons.notification` in
 * `ui/theme/Icons.kt`, the one place that names icons (design.md §4.4, app-android.md §3.4).
 */
object NotificationText {
    /** What a row says about its status; null for a sent one, which is the usual case and needs no word. */
    fun statusName(status: NotificationItem.Status, strings: Strings): String? = when (status) {
        NotificationItem.Status.SENT -> null
        NotificationItem.Status.PENDING -> strings.get(R.string.scheduled)
        NotificationItem.Status.FAILED -> strings.get(R.string.failed)
        NotificationItem.Status.CANCELLED -> strings.get(R.string.cancelled)
    }

    /**
     * Why what a notification is about could not be opened (the history and a tapped push alike): `NotFound` is
     * the one answer with a meaning of its own here, said for the exam or the evaluation the route names.
     */
    fun lookupMessage(failure: ApiFailure, strings: Strings, route: PushRoute? = null): String =
        if (failure == ApiFailure.NotFound) {
            if (route is PushRoute.Exam) strings.get(R.string.this_exam_is_no_longer_on_the_server) else strings.get(R.string.this_evaluation_is_no_longer_on_the_serv)
        } else {
            failure.message(strings)
        }

    /** The kinds whose icon is in the conflict colour: a conflict, and a slot open during an exam (design.md §4.4). */
    fun isWarning(kind: NotificationItem.Kind?): Boolean = when (kind) {
        NotificationItem.Kind.CONFLICT, NotificationItem.Kind.EXAM_CONFLICT, NotificationItem.Kind.EXAM_SLOT_OPEN -> true
        NotificationItem.Kind.EVALUATION_CREATED, NotificationItem.Kind.EVALUATION_CANCELLED, NotificationItem.Kind.EVALUATION_RESCHEDULED,
        NotificationItem.Kind.EVALUATION_REMINDER, NotificationItem.Kind.SLOT_REMINDER, NotificationItem.Kind.DAILY_DIGEST,
        NotificationItem.Kind.INTRA_TOKEN_INVALID, NotificationItem.Kind.EXAM_REMINDER, null,
        -> false
    }

    /** "4:30 PM": when the notification was, or is, due; the day is the section's. */
    fun time(instant: Instant, zone: ZoneId, formatters: Formatters): String =
        formatters.date(Skeletons.TIME, instant, zone)

    /**
     * "Today", "Yesterday", "Tomorrow" (a reminder still to come), else the weekday and date ("Wednesday, Oct 14").
     * `day` is a local midnight of `zone`, as `NotificationSections` makes them.
     */
    fun dayHeader(day: Instant, now: Instant, zone: ZoneId, strings: Strings, formatters: Formatters): String {
        val today = TimeRules.startOfDay(now, zone)
        return when (day) {
            today -> strings.get(R.string.today)
            TimeRules.day(today, -1, zone) -> strings.get(R.string.yesterday)
            TimeRules.day(today, 1, zone) -> strings.get(R.string.tomorrow)
            else -> formatters.date(Skeletons.WEEKDAY_WIDE_MONTH_DAY, day, zone)
        }
    }
}
