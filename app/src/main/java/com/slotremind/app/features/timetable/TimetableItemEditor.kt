package com.slotremind.app.features.timetable

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.slotremind.app.R
import com.slotremind.app.api.ApiResult
import com.slotremind.app.model.CellTime
import com.slotremind.app.model.signedInUser
import com.slotremind.app.ui.EditorScaffold
import com.slotremind.app.ui.FormDeleteButton
import com.slotremind.app.ui.FormGeneralIssues
import com.slotremind.app.ui.FormPlaces
import com.slotremind.app.ui.FormSection
import com.slotremind.app.ui.FormTextField
import com.slotremind.app.ui.LocalDependencies
import com.slotremind.app.ui.formPlace
import com.slotremind.app.ui.jsonSaver
import com.slotremind.app.ui.theme.AppIcons
import com.slotremind.app.ui.theme.SlotRemindTheme
import kotlinx.coroutines.launch

/**
 * The editor that writes a class (docs/app-ios.md §4, app-android.md §3.2): a new one in a set, or one the set
 * has. "Save" sends the whole class — `createTimetableItem` or `replaceTimetableItem` — and the editor closes when
 * the server has stored it; when it has not, the form stays as it is and says why, where it went wrong. Closing
 * asks before it throws changes away.
 *
 * The form as it was opened and as it is now are kept across a process death; what the server said about it is
 * not — saving again says it again (app-android.md §12-11).
 *
 * @param itemId null for a new class.
 * @param firstCell the one cell a new class starts with — the spot the grid was pressed on; Monday morning when null.
 * @param onClose closes the editor.
 * @param onFinished the server has stored or deleted the class: the editor closes, and so does a detail sheet under it.
 */
@Composable
fun TimetableItemEditor(timetableId: Long, itemId: Long?, firstCell: CellTime?, onClose: () -> Unit, onFinished: () -> Unit) {
    val dependencies = LocalDependencies.current
    val sessionState by dependencies.session.state.collectAsStateWithLifecycle()

    // What "Cancel" goes back to. Read from the list once: after a process death the list is gone and this is not.
    val opened = rememberSaveable(stateSaver = jsonSaver<TimetableItemDraft?>()) {
        val timetable = dependencies.timetables.state.value.set(timetableId)
        mutableStateOf(
            if (itemId == null) {
                timetable?.let { TimetableItemDraft.newIn(it, firstCell ?: TimetableItemDraft.FIRST_CELL) }
            } else {
                timetable?.items?.firstOrNull { it.id == itemId }?.let(TimetableItemDraft::of)
            },
        )
    }
    val original = opened.value
    if (original == null) {
        // The class went while the editor was on its way: there is nothing to edit.
        LaunchedEffect(Unit) { onClose() }
        return
    }
    // What the form holds once it has been touched; null until then.
    var edited by rememberSaveable(stateSaver = jsonSaver<TimetableItemDraft?>()) { mutableStateOf(null) }
    val draft = edited ?: original
    var errors by remember { mutableStateOf(ItemFormErrors()) }
    // Counts the saves that failed: the form scrolls to what went wrong each time.
    var failures by remember { mutableIntStateOf(0) }
    var isBusy by remember { mutableStateOf(false) }
    var isConfirmingDelete by rememberSaveable { mutableStateOf(false) }

    fun show(found: ItemFormErrors) {
        errors = found
        failures += 1
    }

    /**
     * What can be told is wrong is said without asking the server; otherwise the class is sent, and a failure goes
     * where it belongs in the form (`ItemFormErrors`), which keeps everything typed.
     */
    fun save() {
        val localErrors = draft.localErrors
        if (!localErrors.isEmpty) {
            show(localErrors)
            return
        }
        val user = sessionState.signedInUser ?: return
        val sent = draft
        isBusy = true
        dependencies.scope.launch {
            val result = dependencies.timetables.saveItem(sent.input, itemId, timetableId, user)
            isBusy = false
            when (result) {
                is ApiResult.Success -> onFinished()
                is ApiResult.Failure -> show(ItemFormErrors.of(result.failure, sent))
            }
        }
    }

    fun delete() {
        val id = itemId ?: return
        val user = sessionState.signedInUser ?: return
        val sent = draft
        isBusy = true
        dependencies.scope.launch {
            val failure = dependencies.timetables.deleteItem(id, timetableId, user)
            isBusy = false
            if (failure != null) show(ItemFormErrors.of(failure, sent)) else onFinished()
        }
    }

    EditorScaffold(
        title = stringResource(if (itemId == null) R.string.new_weekly_event else R.string.edit_weekly_event),
        isBusy = isBusy,
        hasChanges = draft.differs(original),
        onClose = onClose,
        onSave = { save() },
        saveTag = "timetable.item.save",
    ) {
        TimetableItemForm(
            draft = draft,
            // An edit takes away what was said about the field it touched.
            onChange = { changed ->
                errors = errors.remaining(draft, changed)
                edited = changed
            },
            errors = errors,
            failures = failures,
            isEditing = itemId != null,
            enabled = !isBusy,
            onDelete = { isConfirmingDelete = true },
        )
    }
    if (isConfirmingDelete) {
        AlertDialog(
            onDismissRequest = { isConfirmingDelete = false },
            title = { Text(stringResource(R.string.delete_this_weekly_event)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        isConfirmingDelete = false
                        delete()
                    },
                    modifier = Modifier.testTag("timetable.item.delete.confirm"),
                ) {
                    Text(stringResource(R.string.delete_weekly_event), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { isConfirmingDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/**
 * The class editor's form, as values (design.md §6): the editor fills it from what is being written, previews pass
 * each state. The title and the notes, the colour, then the cells — "times and places", as Everytime calls them.
 *
 * @param failures changes when a save has failed: the form then scrolls to the first thing that is wrong, which
 *   may be off the screen — a cell far down, or the line over the form.
 * @param isEditing whether the class exists: it can then be deleted from here.
 */
@Composable
fun ColumnScope.TimetableItemForm(
    draft: TimetableItemDraft,
    onChange: (TimetableItemDraft) -> Unit,
    errors: ItemFormErrors = ItemFormErrors(),
    failures: Int = 0,
    isEditing: Boolean = false,
    enabled: Boolean = true,
    onDelete: () -> Unit = {},
) {
    val places = remember { FormPlaces() }
    LaunchedEffect(failures) {
        if (failures > 0) errors.firstPlace(draft)?.let { places.show(it) }
    }

    FormGeneralIssues(errors.general.texts(), Modifier.formPlace(places, ItemFormErrors.Place.General))
    Column(modifier = Modifier.padding(top = 8.dp).formPlace(places, ItemFormErrors.Place.Title)) {
        FormTextField(
            value = draft.title,
            onValueChange = { onChange(draft.copy(title = it)) },
            label = stringResource(R.string.title),
            issue = errors.title.text(),
            enabled = enabled,
            tag = "timetable.item.title",
        )
    }
    Column(modifier = Modifier.formPlace(places, ItemFormErrors.Place.Memo)) {
        FormTextField(
            value = draft.memo,
            onValueChange = { onChange(draft.copy(memo = it)) },
            label = stringResource(R.string.notes),
            issue = errors.memo.text(),
            enabled = enabled,
            isMultiline = true,
            tag = "timetable.item.memo",
        )
    }
    FormSection(stringResource(R.string.color), Modifier.formPlace(places, ItemFormErrors.Place.Color)) {
        ColorChoiceGrid(
            selection = draft.color,
            onSelect = { onChange(draft.copy(color = it)) },
            standardFill = SlotRemindTheme.tokens.blockClassDefault,
            enabled = enabled,
        )
        errors.color?.let { FormIssueText(it) }
    }
    FormSection(stringResource(R.string.times_and_places)) {
        for (cell in draft.cells) {
            key(cell.id) {
                CellEditor(
                    cell = cell,
                    issues = errors.cells[cell.id].orEmpty(),
                    onChange = { changed -> onChange(draft.updateCell(cell.id) { changed }) },
                    onDelete = if (draft.canRemoveCell) ({ onChange(draft.removeCell(cell.id)) }) else null,
                    enabled = enabled,
                    modifier = Modifier.formPlace(places, ItemFormErrors.Place.Cell(cell.id)),
                )
            }
        }
        TextButton(
            onClick = { onChange(draft.addCell()) },
            enabled = enabled && draft.canAddCell,
            modifier = Modifier.padding(horizontal = 4.dp).testTag("timetable.item.addTime"),
        ) {
            Icon(AppIcons.add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(stringResource(R.string.add_time))
        }
        errors.times?.let { FormIssueText(it, Modifier.formPlace(places, ItemFormErrors.Place.Times)) }
    }
    if (isEditing) {
        FormDeleteButton(
            label = stringResource(R.string.delete_weekly_event),
            onClick = onDelete,
            enabled = enabled,
            tag = "timetable.item.delete",
        )
    }
}
