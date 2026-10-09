package com.slotremind.app.model

import java.time.Instant
import java.time.ZoneId

/** Where the agenda stands against the server, for the status line (design.md §6). One value at a time. */
sealed interface SyncState {
    /** Nothing has been loaded or restored yet. */
    data object Unknown : SyncState

    /** The last load succeeded. [lastSyncAt] is the agenda's `last_sync_at`; null for demo accounts. */
    data class Synced(override val lastSyncAt: Instant?) : SyncState

    /** The last load failed; the cached agenda is what is shown. */
    data class Offline(override val lastSyncAt: Instant?) : SyncState

    /**
     * The server paused the 42 sync (`paused_reason == token_invalid`, or `requestSync` answered 409); the user has
     * to log in to 42 again. The agenda still loads from the mirror.
     */
    data class Paused(override val lastSyncAt: Instant?) : SyncState

    val lastSyncAt: Instant?
        get() = null
}

/**
 * The device is in one zone and the server schedules in another, at another offset from UTC right now
 * (docs/app-ios.md §2): the Week tab's banner offers to change the server's zone with `updateMe`.
 */
data class TimeZoneMismatch(val device: ZoneId, val server: ZoneId)

/** What the last refresh did about the 42 sync, for the status line and the Debug readout. */
sealed interface RefreshOutcome {
    /** `requestSync` answered: true when the server moved the sync forward, false when one ran within the last 60 s. */
    data class Requested(val moved: Boolean) : RefreshOutcome

    /**
     * No sync was asked for: demo accounts have none, a request less than 60 s old is not repeated (`getSyncStatus`
     * is read instead), and after signing in to 42 again the server schedules one itself.
     */
    data object NotRequested : RefreshOutcome

    /** `requestSync` itself failed; the agenda was loaded regardless. [ApiFailure.SyncPaused] when the server answered 409. */
    data class Failed(val failure: ApiFailure) : RefreshOutcome
}
