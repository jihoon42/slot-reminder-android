package com.slotremind.app.model

import com.slotremind.app.api.ApiInstant
import java.time.Instant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/**
 * One row of the notification history (docs/app-ios.md §4): the spec's `Notification`. The server renders the title
 * and the body in the user's locale when it plans the notification, so they are shown as they are. (Not
 * `Notification`: Android has one.)
 */
@Serializable
data class NotificationItem(
    val id: Long,
    val kind: Kind,
    val title: String,
    val body: String,
    /** The deep-link payload, free-form: `evaluation_id`, `window_begin`/`window_end`, `date`, `action`. */
    val data: JsonObject? = null,
    val status: Status,
    /** When it was, or is, due. */
    @SerialName("scheduled_for")
    val scheduledFor: ApiInstant,
    @SerialName("sent_at")
    val sentAt: ApiInstant? = null,
    @SerialName("created_at")
    val createdAt: ApiInstant,
) {
    /** The spec's `kind` (data-model.md §6); [wire] is the value on it, also the FCM channel id (app-android.md §5.3). */
    @Serializable
    enum class Kind(val wire: String) {
        @SerialName("eval_created")
        EVALUATION_CREATED("eval_created"),

        @SerialName("eval_cancelled")
        EVALUATION_CANCELLED("eval_cancelled"),

        @SerialName("eval_rescheduled")
        EVALUATION_RESCHEDULED("eval_rescheduled"),

        @SerialName("eval_reminder")
        EVALUATION_REMINDER("eval_reminder"),

        @SerialName("slot_reminder")
        SLOT_REMINDER("slot_reminder"),

        @SerialName("conflict")
        CONFLICT("conflict"),

        @SerialName("daily_digest")
        DAILY_DIGEST("daily_digest"),

        /** The server could not refresh the 42 login and paused the sync. */
        @SerialName("intra_token_invalid")
        INTRA_TOKEN_INVALID("intra_token_invalid"),
        ;

        companion object {
            /** The kind a push payload names; null for one this app does not know. */
            fun fromWire(value: String?): Kind? = entries.firstOrNull { it.wire == value }
        }
    }

    @Serializable
    enum class Status {
        /** Not due yet. */
        @SerialName("pending")
        PENDING,

        @SerialName("sent")
        SENT,

        /** Every delivery attempt failed. */
        @SerialName("failed")
        FAILED,

        /** Withdrawn before it was due: the evaluation moved or was cancelled. */
        @SerialName("cancelled")
        CANCELLED,
    }

    /** `data.evaluation_id`: the evaluation the notification is about, when it is about one. */
    val evaluationId: Long?
        get() = JsonValues.integer(data?.get("evaluation_id"))

    /**
     * `data.window_begin` and `data.window_end`: the open slot window a slot reminder is about, as it was when the
     * reminder was planned. The agenda's window is found by overlap with this range (`Router.slotWindow`): its
     * begin may have moved since — a chunk that has begun is not shown (docs/app-ios.md §4), or the intra changed it.
     */
    val slotWindowBegin: Instant?
        get() = JsonValues.instant(data?.get("window_begin"))

    val slotWindowEnd: Instant?
        get() = JsonValues.instant(data?.get("window_end"))
}

/** One page of `listNotifications`, newest first. */
@Serializable
data class NotificationPage(
    val items: List<NotificationItem>,
    /** The `offset` of the next page; null when this was the last. */
    @SerialName("next_offset")
    val nextOffset: Int? = null,
)
