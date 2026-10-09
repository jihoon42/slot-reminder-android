package com.slotremind.app.model

import com.slotremind.app.api.ApiInstant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** `getAgenda` for one range (docs/app-ios.md §6). The store keeps one per week. */
@Serializable
data class Agenda(
    /** Inclusive start of the range the items were fetched for. */
    val from: ApiInstant,
    /** Exclusive end. */
    val to: ApiInstant,
    @SerialName("generated_at")
    val generatedAt: ApiInstant,
    /** When the 42 data in this agenda was last refreshed; null for demo accounts, which have no sync. */
    @SerialName("last_sync_at")
    val lastSyncAt: ApiInstant? = null,
    /** Sorted by the server: start time, then kind (class, event, evaluation, slot window), then id. */
    val items: List<AgendaItem>,
)

/** `getSyncStatus` / `requestSync`: where the 42 mirror sync stands for this user (architecture.md §5.2). */
@Serializable
data class SyncStatus(
    @SerialName("last_success_at")
    val lastSuccessAt: ApiInstant? = null,
    @SerialName("next_sync_at")
    val nextSyncAt: ApiInstant,
    @SerialName("consecutive_failures")
    val consecutiveFailures: Int,
    @SerialName("paused_reason")
    val pausedReason: PausedReason? = null,
    /**
     * True when a `requestSync` call moved the sync forward; false when one ran within the last 60 seconds, and
     * always false from `getSyncStatus`.
     */
    val requested: Boolean,
) {
    @Serializable
    enum class PausedReason {
        /** The 42 refresh token was rejected; the sync stays paused until the user logs in again. */
        @SerialName("token_invalid")
        TOKEN_INVALID,
    }
}
