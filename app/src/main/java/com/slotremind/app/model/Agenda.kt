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
