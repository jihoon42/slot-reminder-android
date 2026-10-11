package com.slotremind.app.ui

import androidx.compose.runtime.saveable.Saver
import com.slotremind.app.api.ApiJson
import kotlinx.serialization.serializer

/**
 * Keeps a serializable value across a process death as its JSON (docs/app-android.md §3.3): what `rememberSaveable`
 * takes for an editor's draft — `TimetableItemDraft`, `TimetableSetDraft`, `EventDraft` — which stay the pure
 * values they are. Text that no longer reads as the type (the app was updated in between) restores nothing; an
 * editor keeps its drafts as nullable states for that reason, and null is "nothing was kept".
 */
inline fun <reified T> jsonSaver(): Saver<T, String> = Saver(
    save = { ApiJson.encodeToString(serializer<T>(), it) },
    restore = { text ->
        try {
            ApiJson.decodeFromString(serializer<T>(), text)
        } catch (_: IllegalArgumentException) {
            null
        }
    },
)
