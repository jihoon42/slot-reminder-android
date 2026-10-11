package com.slotremind.app.features.events

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.tooling.preview.Preview
import com.slotremind.app.model.ApiFailure
import com.slotremind.app.model.PersonalEvent
import com.slotremind.app.model.TimeRules
import com.slotremind.app.services.SampleAgenda
import com.slotremind.app.ui.EditorScaffold
import com.slotremind.app.ui.ProvideText
import com.slotremind.app.ui.theme.SlotRemindTheme
import java.time.ZoneId

/**
 * The event editor in the states of docs/design.md §6, on the sample week's events at the same fixed "now" as the
 * Week previews: a new event, the dentist appointment being changed, the all-day hackathon, what a 400 says under
 * the fields, all-day dates the server refused, and a save that could not reach the server. Debug only, like
 * `SampleAgenda`.
 */
private object EventSample {
    val zone: ZoneId get() = ZoneId.systemDefault()

    private val events: List<PersonalEvent>
        get() {
            val weekStart = TimeRules.weekStart(SampleAgenda.previewNow(zone), zone)
            return SampleAgenda.items(weekStart = weekStart, zone = zone).filterIsInstance<PersonalEvent>()
        }

    /** A new event from a spot a few hours after "now". */
    val newDraft: EventDraft get() = EventDraft.newFrom(SampleAgenda.previewNow(zone).plusSeconds(220 * 60), zone)

    val dentist: EventDraft get() = draft(events.firstOrNull { it.memo != null })
    val hackathon: EventDraft get() = draft(events.firstOrNull { it.isAllDay && it.color != null })

    private fun draft(event: PersonalEvent?): EventDraft = event?.let { EventDraft.of(it, zone, zone) } ?: newDraft
}

@Composable
private fun EditorPreview(initial: EventDraft, errors: EventFormErrors = EventFormErrors(), isEditing: Boolean = false) {
    SlotRemindTheme {
        ProvideText {
            var draft by remember { mutableStateOf(initial) }
            EditorScaffold(
                title = if (isEditing) "Edit event" else "New event",
                isBusy = false,
                hasChanges = false,
                onClose = {},
                onSave = {},
                saveTag = "preview",
            ) {
                EventForm(draft = draft, onChange = { draft = it }, zone = EventSample.zone, errors = errors, isEditing = isEditing)
            }
        }
    }
}

@Preview(name = "Event · new", heightDp = 900)
@Preview(name = "Event · new · dark", heightDp = 900, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun EventNewPreview() = EditorPreview(EventSample.newDraft)

@Preview(name = "Event · editing", heightDp = 900)
@Preview(name = "Event · editing · dark", heightDp = 900, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun EventEditingPreview() = EditorPreview(EventSample.dentist, isEditing = true)

@Preview(name = "Event · all-day", heightDp = 900)
@Preview(name = "Event · all-day · dark", heightDp = 900, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun EventAllDayPreview() = EditorPreview(EventSample.hackathon, isEditing = true)

@Preview(name = "Event · 400 under the fields", heightDp = 900)
@Preview(name = "Event · 400 under the fields · dark", heightDp = 900, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun EventValidationPreview() = EditorPreview(
    EventSample.dentist,
    EventFormErrors.of(ApiFailure.Validation(mapOf("title" to "x", "ends_at" to "y", "location" to "z"))),
    isEditing = true,
)

@Preview(name = "Event · all-day refused", heightDp = 900)
@Composable
private fun EventAllDayRefusedPreview() =
    EditorPreview(EventSample.hackathon, EventFormErrors.of(ApiFailure.Validation(mapOf("all_day" to "x"))), isEditing = true)

@Preview(name = "Event · could not reach the server", heightDp = 900)
@Preview(name = "Event · could not reach the server · dark", heightDp = 900, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun EventOfflinePreview() = EditorPreview(EventSample.dentist, EventFormErrors.of(ApiFailure.Network), isEditing = true)
