package com.slotremind.app.model

import java.time.Instant
import java.time.LocalDate
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * iOS `PushRouteTests`: where a push payload leads (docs/app-ios.md §5.3): the eight kinds the server sends, numbers
 * however the payload wrote them, dates that do not parse, and payloads with nothing in them. FCM carries every
 * value as text (app-android.md §5.3), so the iOS cases typed as Int, Int64, Double and NSNumber are one case here —
 * a whole number as text is the id — and "an id as text" cannot be a failure: a text that is no number is.
 */
class PushRouteTest {
    private val begin: Instant = Instant.ofEpochSecond(1_791_342_000)
    private val end: Instant = Instant.ofEpochSecond(1_791_345_600)

    private data class Case(val name: String, val data: Map<String, String>, val kind: NotificationItem.Kind?, val route: PushRoute)

    private val cases = listOf(
        Case("eval_reminder", mapOf("kind" to "eval_reminder", "evaluation_id" to "7201", "notification_id" to "9000"), NotificationItem.Kind.EVALUATION_REMINDER, PushRoute.Evaluation(7201)),
        Case("eval_created", mapOf("kind" to "eval_created", "evaluation_id" to "7202"), NotificationItem.Kind.EVALUATION_CREATED, PushRoute.Evaluation(7202)),
        Case("eval_cancelled", mapOf("kind" to "eval_cancelled", "evaluation_id" to "7199"), NotificationItem.Kind.EVALUATION_CANCELLED, PushRoute.Evaluation(7199)),
        Case("eval_rescheduled", mapOf("kind" to "eval_rescheduled", "evaluation_id" to "7202"), NotificationItem.Kind.EVALUATION_RESCHEDULED, PushRoute.Evaluation(7202)),
        Case(
            "slot_reminder", mapOf("kind" to "slot_reminder", "window_begin" to "2026-10-07T03:00:00Z", "window_end" to "2026-10-07T04:00:00Z"),
            NotificationItem.Kind.SLOT_REMINDER, PushRoute.SlotWindow(begin, end),
        ),
        Case("slot_reminder without an end", mapOf("kind" to "slot_reminder", "window_begin" to "2026-10-07T03:00:00Z"), NotificationItem.Kind.SLOT_REMINDER, PushRoute.SlotWindow(begin, null)),
        Case("conflict about an evaluation", mapOf("kind" to "conflict", "evaluation_id" to "7201"), NotificationItem.Kind.CONFLICT, PushRoute.Evaluation(7201)),
        Case(
            "conflict about a window", mapOf("kind" to "conflict", "window_begin" to "2026-10-07T03:00:00Z", "window_end" to "2026-10-07T04:00:00Z"),
            NotificationItem.Kind.CONFLICT, PushRoute.SlotWindow(begin, end),
        ),
        Case("daily_digest", mapOf("kind" to "daily_digest", "date" to "2026-10-13"), NotificationItem.Kind.DAILY_DIGEST, PushRoute.Day(LocalDate.of(2026, 10, 13))),
        Case("intra_token_invalid", mapOf("kind" to "intra_token_invalid", "action" to "login"), NotificationItem.Kind.INTRA_TOKEN_INVALID, PushRoute.Login),
        Case("an id written as a whole double", mapOf("kind" to "eval_reminder", "evaluation_id" to "7201.0"), NotificationItem.Kind.EVALUATION_REMINDER, PushRoute.Evaluation(7201)),
        Case("an id with a fraction", mapOf("kind" to "eval_reminder", "evaluation_id" to "7201.5"), NotificationItem.Kind.EVALUATION_REMINDER, PushRoute.Week),
        Case("an id that is no number", mapOf("kind" to "eval_reminder", "evaluation_id" to "abc"), NotificationItem.Kind.EVALUATION_REMINDER, PushRoute.Week),
        Case("a window that does not parse", mapOf("kind" to "slot_reminder", "window_begin" to "tomorrow"), NotificationItem.Kind.SLOT_REMINDER, PushRoute.Week),
        Case(
            "a window whose end does not parse", mapOf("kind" to "slot_reminder", "window_begin" to "2026-10-07T03:00:00Z", "window_end" to "later"),
            NotificationItem.Kind.SLOT_REMINDER, PushRoute.SlotWindow(begin, null),
        ),
        Case("a digest date that does not parse", mapOf("kind" to "daily_digest", "date" to "2026-10-7"), NotificationItem.Kind.DAILY_DIGEST, PushRoute.Week),
        Case("a conflict with nothing", mapOf("kind" to "conflict"), NotificationItem.Kind.CONFLICT, PushRoute.Week),
        Case("a kind this app does not know", mapOf("kind" to "weekly_report", "evaluation_id" to "7201"), null, PushRoute.Week),
        Case("no kind", mapOf("evaluation_id" to "7201"), null, PushRoute.Week),
        Case("nothing", emptyMap(), null, PushRoute.Week),
    )

    @Test
    fun aPayloadIsReadIntoItsKindAndRoute() {
        for (case in cases) {
            val notice = PushNotice.fromData(case.data)
            assertEquals(case.name, case.kind, notice.kind)
            assertEquals(case.name, case.route, notice.route)
        }
    }

    @Test
    fun theNotificationsIdIsReadWhenItIsThereAndTheAgendaKindsAreToldFromTheRest() {
        val reminder = PushNotice.fromData(mapOf("kind" to "eval_reminder", "evaluation_id" to "1", "notification_id" to "9000"))
        assertEquals(9000L, reminder.notificationId)
        assertTrue(reminder.concernsAgenda)
        assertTrue(PushNotice.fromData(mapOf("kind" to "slot_reminder")).concernsAgenda)
        assertTrue(PushNotice.fromData(mapOf("kind" to "conflict")).concernsAgenda)
        assertFalse(PushNotice.fromData(mapOf("kind" to "daily_digest")).concernsAgenda)
        assertFalse(PushNotice.fromData(mapOf("kind" to "intra_token_invalid")).concernsAgenda)
        assertFalse(PushNotice.fromData(emptyMap()).concernsAgenda)
        assertNull(PushNotice.fromData(emptyMap()).notificationId)
    }

    @Test
    fun aHistoryRowHasTheRouteItsPushWouldHaveCarriedADigestOrAnExpiredLoginHasNone() {
        fun item(kind: NotificationItem.Kind, evaluationId: Long? = null, begin: Instant? = null, end: Instant? = null) = NotificationItem(
            id = 1, kind = kind, title = "", body = "", status = NotificationItem.Status.SENT, scheduledFor = this.begin, sentAt = null,
            createdAt = this.begin,
            data = buildJsonObject {
                evaluationId?.let { put("evaluation_id", it) }
                begin?.let { put("window_begin", it.toString()) }
                end?.let { put("window_end", it.toString()) }
            },
        )
        assertEquals(PushRoute.Evaluation(7), PushRoute.from(item(NotificationItem.Kind.EVALUATION_REMINDER, evaluationId = 7)))
        assertEquals(PushRoute.SlotWindow(begin, end), PushRoute.from(item(NotificationItem.Kind.SLOT_REMINDER, begin = begin, end = end)))
        assertEquals(PushRoute.Evaluation(7), PushRoute.from(item(NotificationItem.Kind.CONFLICT, evaluationId = 7, begin = begin)))
        assertNull(PushRoute.from(item(NotificationItem.Kind.DAILY_DIGEST)))
        assertNull(PushRoute.from(item(NotificationItem.Kind.INTRA_TOKEN_INVALID)))
    }
}
