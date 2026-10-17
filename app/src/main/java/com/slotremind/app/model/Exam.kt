package com.slotremind.app.model

import com.slotremind.app.api.ApiInstant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * One exam session the user is registered for, as `GET /me/exams` mirrors it from the intra (docs/app-ios.md §4
 * "Home", §6): its name, time and place, the classes and events it overlaps — the agenda's rule, computed by the
 * server — and the open slot windows the user has during it: a slot left open during one's own exam gets booked,
 * and that evaluation then has to be cancelled. The model is the serialization type (app-android.md §2).
 */
@Serializable
data class Exam(
    /** 42 exam id. */
    val id: Long,
    val name: String,
    @SerialName("begin_at")
    val beginAt: ApiInstant,
    @SerialName("end_at")
    val endAt: ApiInstant,
    /** The intra's location string, e.g. "cluster3"; null when the intra gives none. An empty one is shown as none. */
    val location: String? = null,
    /** 42 campus id of the session. */
    @SerialName("campus_id")
    val campusId: Int? = null,
    /** Classes and personal events overlapping the exam; all-day events never conflict. */
    val conflicts: List<ConflictRef>,
    /** The user's open (unbooked) slot windows overlapping the exam, earliest first. */
    @SerialName("open_slot_windows")
    val openSlotWindows: List<ExamSlotWindow>,
) {
    val hasConflict: Boolean
        get() = conflicts.isNotEmpty()

    val hasOpenSlots: Boolean
        get() = openSlotWindows.isNotEmpty()

    /** [location] as a place to show: null when the intra gave none or an empty string. */
    val place: String?
        get() = location?.ifEmpty { null }
}

/** A run of free 15-minute chunks the user has open during an exam. */
@Serializable
data class ExamSlotWindow(
    @SerialName("begin_at")
    val beginAt: ApiInstant,
    @SerialName("end_at")
    val endAt: ApiInstant,
    @SerialName("chunk_count")
    val chunkCount: Int,
)

/** `listExams` for one range. */
@Serializable
data class ExamList(
    /** Whether the exam mirror is on for this account; [items] is empty when it is not, and the screen hides it. */
    @SerialName("enabled")
    val isEnabled: Boolean,
    /** When the registrations were last read from the intra; null until the first read. */
    @SerialName("as_of")
    val asOf: ApiInstant? = null,
    /** Registered exams overlapping the range, by start time. */
    val items: List<Exam>,
)
