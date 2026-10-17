package com.slotremind.app.features.notifications

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.slotremind.app.model.ApiFailure
import com.slotremind.app.model.NotificationItem
import com.slotremind.app.services.LoadState
import com.slotremind.app.services.SampleAgenda
import com.slotremind.app.services.SampleNotifications
import com.slotremind.app.ui.ProvideText
import com.slotremind.app.ui.theme.SlotRemindTheme
import java.time.Instant
import java.time.ZoneId
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The notification history in the states of docs/design.md §6, each light and dark where more than the words differ:
 * the list with its day sections and status words, empty, loading, failed, loading its next page, that page failed,
 * and a row of a kind this app does not know (1.1). The rows are `SampleNotifications` as of the Week previews'
 * fixed "now". Debug only, like `SampleNotifications`.
 */
private object NotificationSample {
    val zone: ZoneId get() = ZoneId.systemDefault()
    val now: Instant get() = SampleAgenda.previewNow(zone)

    val items: List<NotificationItem>
        get() = SampleNotifications.notifications(now, SampleNotifications.EvaluationIds(cached = 1, fetched = 2), examId = 3)

    val firstPage: List<NotificationSection> get() = NotificationSections.make(items.take(12), zone)

    /** The first rows with one of a kind this app does not know among them: a plain row with the server's words. */
    val withUnknownKind: List<NotificationSection>
        get() {
            val unknown = NotificationItem(
                id = 8999, kindName = "weekly_report", title = "Your week", body = "3 evaluations and 5 open slots this week.",
                data = JsonObject(mapOf("week" to JsonPrimitive("2026-10-05"))), status = NotificationItem.Status.SENT,
                scheduledFor = now.minusSeconds(3600), sentAt = now.minusSeconds(3600), createdAt = now.minusSeconds(7200),
            )
            return NotificationSections.make(items.take(4) + unknown, zone)
        }

    /** The rows about an evaluation or an exam: buttons. */
    fun openable(sections: List<NotificationSection>): Set<Long> =
        sections.flatMap { it.items }.filter { it.evaluationId != null || it.examId != null }.map { it.id }.toSet()
}

@Composable
private fun HistoryPreview(
    sections: List<NotificationSection> = NotificationSample.firstPage,
    loadState: LoadState = LoadState.Loaded,
    isLoadingMore: Boolean = false,
    loadMoreFailure: ApiFailure? = null,
) {
    SlotRemindTheme {
        ProvideText {
            NotificationHistoryContent(
                sections = sections,
                loadState = loadState,
                now = NotificationSample.now,
                zone = NotificationSample.zone,
                isLoadingMore = isLoadingMore,
                hasMore = true,
                loadMoreFailure = loadMoreFailure,
                openable = NotificationSample.openable(sections),
            )
        }
    }
}

@Preview(name = "Notifications · list", heightDp = 1200)
@Preview(name = "Notifications · list · dark", heightDp = 1200, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun NotificationsListPreview() = HistoryPreview()

@Preview(name = "Notifications · empty")
@Preview(name = "Notifications · empty · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun NotificationsEmptyPreview() = HistoryPreview(sections = emptyList())

@Preview(name = "Notifications · loading")
@Composable
private fun NotificationsLoadingPreview() = HistoryPreview(sections = emptyList(), loadState = LoadState.Loading)

@Preview(name = "Notifications · could not load")
@Composable
private fun NotificationsCouldNotLoadPreview() = HistoryPreview(sections = emptyList(), loadState = LoadState.Failed(ApiFailure.Network))

@Preview(name = "Notifications · loading more", heightDp = 1200)
@Preview(name = "Notifications · loading more · dark", heightDp = 1200, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun NotificationsLoadingMorePreview() = HistoryPreview(sections = NotificationSections.make(NotificationSample.items.take(5), NotificationSample.zone), isLoadingMore = true)

@Preview(name = "Notifications · next page failed")
@Composable
private fun NotificationsNextPageFailedPreview() = HistoryPreview(sections = NotificationSections.make(NotificationSample.items.take(5), NotificationSample.zone), loadMoreFailure = ApiFailure.Network)

@Preview(name = "Notifications · a kind this app does not know")
@Preview(name = "Notifications · a kind this app does not know · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun NotificationsUnknownKindPreview() = HistoryPreview(sections = NotificationSample.withUnknownKind)
