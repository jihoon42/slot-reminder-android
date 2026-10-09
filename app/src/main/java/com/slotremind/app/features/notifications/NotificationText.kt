package com.slotremind.app.features.notifications

import com.slotremind.app.R
import com.slotremind.app.model.ApiFailure
import com.slotremind.app.model.NotificationItem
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

    /** Why a notification's evaluation could not be opened: `NotFound` is the one answer with a meaning of its own here (the history and a tapped push alike). */
    fun lookupMessage(failure: ApiFailure, strings: Strings): String =
        if (failure == ApiFailure.NotFound) {
            strings.get(R.string.this_evaluation_is_no_longer_on_the_serv)
        } else {
            failure.message(strings)
        }

    /** "4:30 PM": when the notification was, or is, due; the day is the section's. */
    fun time(instant: Instant, zone: ZoneId, formatters: Formatters): String =
        formatters.date(Skeletons.TIME, instant, zone)
}
