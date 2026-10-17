package com.slotremind.app.services

import com.slotremind.app.model.NotificationItem
import com.slotremind.app.model.NotificationPage
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The notification history behind the fake server, the previews and the tests (docs/app-ios.md §9): forty-five
 * notifications of every kind and status — the three exam kinds of 1.1 among them — newest first, hung on the moment
 * the server was started so that the pages stay put. The texts are what the server would have rendered in English;
 * the ids count down.
 */
object SampleNotifications {
    const val COUNT = 45

    /** Five hours between notifications: nine days of history, so the list has day sections and two pages. */
    const val SPACING_SECONDS = 5 * 3600L

    /** The newest notification is three hours ahead: a reminder that is still pending. */
    const val LEAD_SECONDS = 3 * 3600L
    const val FIRST_ID = 9000L

    /** The evaluations the notifications point at: one in the agenda the app has loaded, one it has to ask the server for. */
    data class EvaluationIds(val cached: Long, val fetched: Long)

    /** The kinds in the order they repeat. */
    val kinds: List<NotificationItem.Kind> = listOf(
        NotificationItem.Kind.EVALUATION_REMINDER, NotificationItem.Kind.SLOT_REMINDER, NotificationItem.Kind.EVALUATION_CREATED,
        NotificationItem.Kind.CONFLICT, NotificationItem.Kind.EVALUATION_RESCHEDULED, NotificationItem.Kind.DAILY_DIGEST,
        NotificationItem.Kind.EVALUATION_CANCELLED, NotificationItem.Kind.INTRA_TOKEN_INVALID, NotificationItem.Kind.EXAM_REMINDER,
        NotificationItem.Kind.EXAM_CONFLICT, NotificationItem.Kind.EXAM_SLOT_OPEN,
    )

    /**
     * `listNotifications` for `limit` and `offset`: the page, and the offset of the next one while there is one.
     * `limit` is clamped to the server's bounds. `examId` is the exam the exam kinds point at.
     */
    fun page(now: Instant, limit: Int?, offset: Int?, evaluationIds: EvaluationIds, examId: Long): NotificationPage {
        val size = (limit ?: 30).coerceIn(1, 100)
        val from = (offset ?: 0).coerceAtLeast(0)
        val all = notifications(now, evaluationIds, examId)
        val items = all.drop(from).take(size)
        val next = from + size
        return NotificationPage(items = items, nextOffset = if (next < all.size) next else null)
    }

    /** Every notification, newest first. `examId` is the exam the exam kinds point at. */
    fun notifications(now: Instant, evaluationIds: EvaluationIds, examId: Long): List<NotificationItem> =
        (0 until COUNT).map { notification(it, now, evaluationIds, examId) }

    private fun notification(index: Int, now: Instant, evaluationIds: EvaluationIds, examId: Long): NotificationItem {
        val kind = kinds[index % kinds.size]
        val scheduledFor = now.plusSeconds(LEAD_SECONDS - index * SPACING_SECONDS)
        val status = when (index) {
            0 -> NotificationItem.Status.PENDING
            4, 20 -> NotificationItem.Status.FAILED
            9, 14, 30 -> NotificationItem.Status.CANCELLED
            else -> NotificationItem.Status.SENT
        }
        // The evaluation ids alternate every cycle of kinds: the first cycle's are in the loaded agenda.
        val evaluationId = if ((index / kinds.size) % 2 == 0) evaluationIds.cached else evaluationIds.fetched
        val (title, body) = text(kind)
        return NotificationItem(
            id = FIRST_ID - index, kind = kind, title = title, body = body,
            data = data(kind, scheduledFor, evaluationId, examId), status = status, scheduledFor = scheduledFor,
            sentAt = if (status == NotificationItem.Status.SENT) scheduledFor.plusSeconds(3) else null,
            createdAt = scheduledFor.minusSeconds(86_400),
        )
    }

    /** What the server renders for each kind (`i18n`), in English. */
    fun text(kind: NotificationItem.Kind): Pair<String, String> = when (kind) {
        NotificationItem.Kind.EVALUATION_REMINDER -> "Evaluation in 15 minutes" to "Philosophers · you evaluate student2's group."
        NotificationItem.Kind.SLOT_REMINDER -> "Open slot in 30 minutes" to "Your slot has not been booked yet."
        NotificationItem.Kind.EVALUATION_CREATED -> "New evaluation booked" to "minishell · student3 evaluates your group on Thursday."
        NotificationItem.Kind.CONFLICT -> "Evaluation overlaps a class" to "Philosophers overlaps Operating systems on Monday."
        NotificationItem.Kind.EVALUATION_RESCHEDULED -> "Evaluation moved" to "minishell now starts 45 minutes later on Thursday."
        NotificationItem.Kind.DAILY_DIGEST -> "Today" to "1 evaluation and 2 open slots. The first is at 10:00."
        NotificationItem.Kind.EVALUATION_CANCELLED -> "Evaluation cancelled" to "Philosophers on Monday was cancelled by the other team."
        NotificationItem.Kind.INTRA_TOKEN_INVALID -> "Your 42 login expired" to "Sign in again to keep your evaluations and slots in sync."
        NotificationItem.Kind.EXAM_REMINDER -> "Exam in 1 day" to "Tomorrow 15:00 · Exam Rank 02 · Cluster 3"
        NotificationItem.Kind.EXAM_CONFLICT -> "Exam overlaps an event" to "Tomorrow 15:00 Exam Rank 02 overlaps: Operating systems"
        NotificationItem.Kind.EXAM_SLOT_OPEN -> "Open slot during your exam" to
            "You have a slot open during Exam Rank 02 at tomorrow 15:00 (15 min from 16:00). Close it now, or you will have to cancel the evaluation."
    }

    /** The deep-link payload of each kind (`notify/plan.go`). */
    private fun data(kind: NotificationItem.Kind, scheduledFor: Instant, evaluationId: Long, examId: Long): JsonObject = when (kind) {
        NotificationItem.Kind.EVALUATION_REMINDER, NotificationItem.Kind.EVALUATION_CREATED, NotificationItem.Kind.CONFLICT,
        NotificationItem.Kind.EVALUATION_RESCHEDULED, NotificationItem.Kind.EVALUATION_CANCELLED,
        -> JsonObject(mapOf("evaluation_id" to JsonPrimitive(evaluationId)))
        NotificationItem.Kind.SLOT_REMINDER -> {
            val begin = scheduledFor.plusSeconds(30 * 60)
            JsonObject(mapOf("window_begin" to JsonPrimitive(iso(begin)), "window_end" to JsonPrimitive(iso(begin.plusSeconds(3600)))))
        }
        NotificationItem.Kind.DAILY_DIGEST -> JsonObject(mapOf("date" to JsonPrimitive(DateTimeFormatter.ISO_LOCAL_DATE.format(scheduledFor.atOffset(ZoneOffset.UTC)))))
        NotificationItem.Kind.INTRA_TOKEN_INVALID -> JsonObject(mapOf("action" to JsonPrimitive("login")))
        NotificationItem.Kind.EXAM_REMINDER, NotificationItem.Kind.EXAM_CONFLICT -> JsonObject(mapOf("exam_id" to JsonPrimitive(examId)))
        NotificationItem.Kind.EXAM_SLOT_OPEN -> {
            val begin = scheduledFor.plusSeconds(60 * 60)
            JsonObject(
                mapOf(
                    "exam_id" to JsonPrimitive(examId), "window_begin" to JsonPrimitive(iso(begin)),
                    "window_end" to JsonPrimitive(iso(begin.plusSeconds(15 * 60))),
                ),
            )
        }
    }

    /** RFC 3339 in UTC without fractions, as the server writes dates into `data`. */
    fun iso(instant: Instant): String = DateTimeFormatter.ISO_INSTANT.format(instant.minusNanos(instant.nano.toLong()))
}
