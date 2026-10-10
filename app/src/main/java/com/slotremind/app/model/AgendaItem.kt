package com.slotremind.app.model

import com.slotremind.app.api.ApiInstant
import com.slotremind.app.api.ApiJson
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException

/**
 * One entry of the merged agenda (docs/app-ios.md §6), as the spec's `AgendaItem` with `type` telling the four
 * apart; the model is the serialization type (app-android.md §2, §6). The server decides conflicts; the app only
 * reads [conflicts].
 */
@Serializable
sealed interface AgendaItem {
    enum class Kind { CLASS_OCCURRENCE, EVENT, EVALUATION, SLOT_WINDOW }

    val kind: Kind

    /**
     * Stable across loads (iOS `id`): evaluations and events by server id, classes by cell and occurrence, slot
     * windows by start (the server identifies a window by its begin time too).
     */
    val key: String

    val startsAt: Instant
    val endsAt: Instant

    /** Only personal events can be all-day; the server keeps their bounds at local midnights. */
    val isAllDay: Boolean
        get() = false

    /** Evaluations and slot windows come from 42; they are drawn over classes and events (design.md §5.3). */
    val isIntraItem: Boolean

    /** Classes and events overlapping this item, as the server computed them. Empty for classes and events. */
    val conflicts: List<ConflictRef>

    val hasConflict: Boolean
        get() = conflicts.isNotEmpty()

    /** `#RRGGBB` the user chose for a class or event; null for 42 items and for uncoloured classes and events. */
    val color: String?

    companion object {
        /**
         * `items` as they can still be acted on at `now`: every slot window cut to its remaining part
         * ([SlotWindow.remaining]), and gone once nothing remains; evaluations, weekly events and personal events
         * are kept whole, past or not — they are history, not something to book.
         */
        fun remaining(items: List<AgendaItem>, now: Instant, zone: ZoneId): List<AgendaItem> =
            items.mapNotNull { item -> if (item is SlotWindow) item.remaining(now, zone) else item }

        /** The item as its wire JSON: what a screen keeps across a process death (`rememberSaveable`). */
        fun toJson(item: AgendaItem): String = ApiJson.encodeToString(serializer(), item)

        /** [toJson] read back; null for text that is not an item. */
        fun fromJson(text: String): AgendaItem? = try {
            ApiJson.decodeFromString(serializer(), text)
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}

/** One concrete occurrence of a weekly timetable cell, already expanded by the server in the user's zone. */
@Serializable
@SerialName("class")
data class ClassOccurrence(
    @SerialName("item_id")
    val itemId: Long,
    @SerialName("timetable_id")
    val timetableId: Long,
    val title: String,
    override val color: String? = null,
    val location: String? = null,
    @SerialName("starts_at")
    override val startsAt: ApiInstant,
    @SerialName("ends_at")
    override val endsAt: ApiInstant,
) : AgendaItem {
    override val kind: AgendaItem.Kind
        get() = AgendaItem.Kind.CLASS_OCCURRENCE
    override val key: String
        get() = "class:$itemId:${startsAt.epochSecond}"
    override val isIntraItem: Boolean
        get() = false
    override val conflicts: List<ConflictRef>
        get() = emptyList()
}

@Serializable
@SerialName("event")
data class PersonalEvent(
    val id: Long,
    val title: String,
    @SerialName("starts_at")
    override val startsAt: ApiInstant,
    @SerialName("ends_at")
    override val endsAt: ApiInstant,
    @SerialName("all_day")
    override val isAllDay: Boolean,
    val location: String? = null,
    val memo: String? = null,
    override val color: String? = null,
) : AgendaItem {
    override val kind: AgendaItem.Kind
        get() = AgendaItem.Kind.EVENT
    override val key: String
        get() = "event:$id"
    override val isIntraItem: Boolean
        get() = false
    override val conflicts: List<ConflictRef>
        get() = emptyList()
}

@Serializable
@SerialName("evaluation")
data class Evaluation(
    /** 42 scale_team id. */
    val id: Long,
    val role: Role,
    val status: Status,
    @SerialName("begin_at")
    val beginAt: ApiInstant,
    @SerialName("end_at")
    val endAt: ApiInstant,
    @SerialName("duration_seconds")
    val durationSeconds: Int,
    /** null until the server has looked the project up. */
    val project: Project? = null,
    val team: Team,
    /** null when 42 hides the corrector ("invisible"). */
    @SerialName("corrector_login")
    val correctorLogin: String? = null,
    @SerialName("corrected_logins")
    val correctedLogins: List<String>,
    @SerialName("final_mark")
    val finalMark: Int? = null,
    @SerialName("flag_name")
    val flagName: String? = null,
    @SerialName("filled_at")
    val filledAt: ApiInstant? = null,
    @SerialName("cancelled_at")
    val cancelledAt: ApiInstant? = null,
    override val conflicts: List<ConflictRef>,
) : AgendaItem {
    @Serializable
    enum class Role {
        /** The user evaluates someone else. */
        @SerialName("corrector")
        CORRECTOR,

        /** The user is being evaluated. */
        @SerialName("corrected")
        CORRECTED,
    }

    /** Derived by the server from `filled_at` / `cancelled_at`. */
    @Serializable
    enum class Status {
        @SerialName("scheduled")
        SCHEDULED,

        @SerialName("completed")
        COMPLETED,

        @SerialName("cancelled")
        CANCELLED,
    }

    @Serializable
    data class Project(val id: Long, val name: String, val slug: String)

    /** The evaluated team; `id` 0 and no name while the intra hides it from the corrector. */
    @Serializable
    data class Team(val id: Long, val name: String? = null)

    override val kind: AgendaItem.Kind
        get() = AgendaItem.Kind.EVALUATION
    override val key: String
        get() = "evaluation:$id"
    override val startsAt: Instant
        get() = beginAt
    override val endsAt: Instant
        get() = endAt
    override val isIntraItem: Boolean
        get() = true
    override val color: String?
        get() = null
}

/** A contiguous run of free 15-minute chunks the user opened on the intra: an open, unbooked time. */
@Serializable
@SerialName("slot_window")
data class SlotWindow(
    @SerialName("begin_at")
    val beginAt: ApiInstant,
    @SerialName("end_at")
    val endAt: ApiInstant,
    @SerialName("chunk_count")
    val chunkCount: Int,
    override val conflicts: List<ConflictRef>,
) : AgendaItem {
    override val kind: AgendaItem.Kind
        get() = AgendaItem.Kind.SLOT_WINDOW
    override val key: String
        get() = "slot_window:${beginAt.epochSecond}"
    override val startsAt: Instant
        get() = beginAt
    override val endsAt: Instant
        get() = endAt
    override val isIntraItem: Boolean
        get() = true
    override val color: String?
        get() = null

    /**
     * What can still be booked at `now` (docs/app-ios.md §4): a chunk that has begun cannot be, as on the intra, so
     * the window starts at the quarter hour at or after `now` on the wall clock of `zone` (the cut), loses the
     * chunks before it and the conflicts that end by it, and is null once it ends by the cut. A window in the
     * future is returned as it is. The result changes only when the cut does, every quarter hour.
     */
    fun remaining(now: Instant, zone: ZoneId): SlotWindow? {
        val cut = TimeRules.quarterHourCeiling(now, zone)
        if (!endAt.isAfter(cut)) return null
        if (!beginAt.isBefore(cut)) return this
        val consumed = (Duration.between(beginAt, cut).seconds / CHUNK_SECONDS).toInt()
        return SlotWindow(
            beginAt = cut,
            endAt = endAt,
            chunkCount = maxOf(chunkCount - consumed, 1),
            conflicts = conflicts.filter { it.endsAt.isAfter(cut) },
        )
    }

    companion object {
        /** 42 opens slots in chunks of 15 minutes. */
        const val CHUNK_SECONDS = 15 * 60
    }
}

/** A class or personal event the server found overlapping an evaluation or slot window. */
@Serializable
data class ConflictRef(
    @SerialName("type")
    val kind: Kind,
    /** `item_id` for classes, the event id for events; the spec leaves it optional. */
    val id: Long? = null,
    val title: String,
    @SerialName("starts_at")
    val startsAt: ApiInstant,
    @SerialName("ends_at")
    val endsAt: ApiInstant,
) {
    @Serializable
    enum class Kind {
        @SerialName("class")
        CLASS_OCCURRENCE,

        @SerialName("event")
        EVENT,
    }
}
