package com.slotremind.app.features.timetable

import android.content.res.Configuration
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.slotremind.app.model.ApiFailure
import com.slotremind.app.model.Timetable
import com.slotremind.app.services.LoadState
import com.slotremind.app.services.SampleAgenda
import com.slotremind.app.services.SampleTimetables
import com.slotremind.app.ui.EditorScaffold
import com.slotremind.app.ui.ProvideText
import com.slotremind.app.ui.theme.SlotRemindTheme
import java.time.LocalDate
import java.time.ZoneId

/**
 * The Timetable tab in the states of docs/design.md §6 — the list, a set, the timetable editor and the class
 * editor — drawn from the sample sets at the same fixed "now" as the Week previews. Every state the list of §6
 * names has a preview; the ones that differ by more than their words also have a dark one. Debug only, like
 * `SampleTimetables`.
 */
private object TimetableSample {
    val zone: ZoneId get() = ZoneId.systemDefault()
    val today: LocalDate get() = SampleAgenda.previewNow(zone).atZone(zone).toLocalDate()
    val sets: List<Timetable> get() = SampleTimetables.sets(SampleAgenda.previewNow(zone), originHour = 9, zone = zone)
    val current: Timetable get() = sets.firstOrNull { it.id == SampleTimetables.CURRENT_SET_ID } ?: sets.first()

    /** The second class with a cell added the day after: what a 409 and a 400 are shown on. */
    val overlapping: TimetableItemDraft get() = TimetableItemDraft.of(current.items[1]).addCell()
}

@Composable
private fun PreviewFrame(content: @Composable () -> Unit) {
    SlotRemindTheme {
        ProvideText(content)
    }
}

// ---------------------------------------------------------------- The list

@Composable
private fun ListPreview(sets: List<Timetable>, loadState: LoadState = LoadState.Loaded) {
    PreviewFrame {
        TimetableListContent(sections = TimetableSections.make(sets, TimetableSample.today), loadState = loadState)
    }
}

@Preview(name = "Timetable · sections")
@Preview(name = "Timetable · sections · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun TimetableSectionsPreview() = ListPreview(TimetableSample.sets)

@Preview(name = "Timetable · empty")
@Preview(name = "Timetable · empty · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun TimetableEmptyPreview() = ListPreview(emptyList())

@Preview(name = "Timetable · loading")
@Preview(name = "Timetable · loading · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun TimetableLoadingPreview() = ListPreview(emptyList(), LoadState.Loading)

@Preview(name = "Timetable · could not load")
@Preview(name = "Timetable · could not load · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun TimetableFailedPreview() = ListPreview(emptyList(), LoadState.Failed(ApiFailure.Network))

@Preview(name = "Timetable · reload failed over the list")
@Composable
private fun TimetableReloadFailedPreview() = ListPreview(TimetableSample.sets, LoadState.Failed(ApiFailure.ServerError))

// ---------------------------------------------------------------- A set

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SetPreview(timetable: Timetable) {
    PreviewFrame {
        Scaffold(topBar = { TopAppBar(title = { Text(timetable.name) }) }) { padding ->
            Box(modifier = Modifier.padding(padding)) {
                TimetableSetContent(timetable)
            }
        }
    }
}

@Preview(name = "Set · classes")
@Preview(name = "Set · classes · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun SetClassesPreview() = SetPreview(TimetableSample.current)

@Preview(name = "Set · no classes")
@Composable
private fun SetEmptyPreview() = SetPreview(TimetableSample.current.copy(items = emptyList()))

@Composable
private fun SetEditorPreview(errors: SetFormErrors = SetFormErrors()) {
    PreviewFrame {
        var draft by remember { mutableStateOf(TimetableSetDraft.newFrom(TimetableSample.today)) }
        EditorScaffold(title = "New timetable", isBusy = false, hasChanges = false, onClose = {}, onSave = {}, saveTag = "preview") {
            TimetableSetForm(draft = draft, onChange = { draft = it }, errors = errors)
        }
    }
}

@Preview(name = "Set · editor")
@Preview(name = "Set · editor · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun SetEditorNewPreview() = SetEditorPreview()

@Preview(name = "Set · editor · name missing")
@Composable
private fun SetEditorNameMissingPreview() = SetEditorPreview(TimetableSetDraft.newFrom(TimetableSample.today).localErrors)

// ---------------------------------------------------------------- The class editor

@Composable
private fun EditorPreview(initial: TimetableItemDraft, errors: ItemFormErrors = ItemFormErrors(), isEditing: Boolean = false) {
    PreviewFrame {
        var draft by remember { mutableStateOf(initial) }
        EditorScaffold(
            title = if (isEditing) "Edit weekly event" else "New weekly event",
            isBusy = false,
            hasChanges = false,
            onClose = {},
            onSave = {},
            saveTag = "preview",
        ) {
            TimetableItemForm(draft = draft, onChange = { draft = it }, errors = errors, isEditing = isEditing)
        }
    }
}

@Preview(name = "Class · new")
@Preview(name = "Class · new · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ClassNewPreview() = EditorPreview(TimetableItemDraft.newIn(TimetableSample.current))

@Preview(name = "Class · editing", heightDp = 900)
@Preview(name = "Class · editing · dark", heightDp = 900, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ClassEditingPreview() = EditorPreview(TimetableItemDraft.of(TimetableSample.current.items[0]), isEditing = true)

@Preview(name = "Class · 409 under the cell", heightDp = 900)
@Preview(name = "Class · 409 under the cell · dark", heightDp = 900, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ClassOverlapPreview() {
    val draft = TimetableSample.overlapping
    EditorPreview(draft, ItemFormErrors.of(ApiFailure.Overlap(draft.cells[1].time), draft), isEditing = true)
}

@Preview(name = "Class · 400 under the fields", heightDp = 900)
@Preview(name = "Class · 400 under the fields · dark", heightDp = 900, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ClassValidationPreview() {
    val draft = TimetableSample.overlapping
    val failure = ApiFailure.Validation(mapOf("title" to "x", "times[0].location" to "y", "times[1]" to "z"))
    EditorPreview(draft, ItemFormErrors.of(failure, draft), isEditing = true)
}

@Preview(name = "Class · could not reach the server", heightDp = 900)
@Composable
private fun ClassOfflinePreview() {
    val draft = TimetableSample.overlapping
    EditorPreview(draft, ItemFormErrors.of(ApiFailure.Network, draft), isEditing = true)
}
