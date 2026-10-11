package com.slotremind.app.features.timetable

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.slotremind.app.R
import com.slotremind.app.api.ApiResult
import com.slotremind.app.model.Timetable
import com.slotremind.app.model.signedInUser
import com.slotremind.app.text.Skeletons
import com.slotremind.app.ui.DayPickerDialog
import com.slotremind.app.ui.EditorScaffold
import com.slotremind.app.ui.FormDeleteButton
import com.slotremind.app.ui.FormGeneralIssues
import com.slotremind.app.ui.FormTextField
import com.slotremind.app.ui.LocalDependencies
import com.slotremind.app.ui.LocalFormatters
import com.slotremind.app.ui.PickerButton
import com.slotremind.app.ui.jsonSaver
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.launch

/**
 * The editor that writes a timetable set (docs/app-ios.md §4, app-android.md §3.2): its name and the first and
 * last day it applies on. A new set runs from today for four months; an existing one can also be deleted from
 * here, with its classes, after a confirmation that says how many those are. Closing never asks: the form is
 * three fields.
 *
 * @param timetableId null for a new set.
 * @param onSaved the server has stored the set: called with what it stored; the caller closes the editor.
 * @param onDeleted the set is gone; the caller closes the editor.
 */
@Composable
fun TimetableSetEditor(timetableId: Long?, onClose: () -> Unit, onSaved: (Timetable) -> Unit, onDeleted: () -> Unit) {
    val dependencies = LocalDependencies.current
    val sessionState by dependencies.session.state.collectAsStateWithLifecycle()
    val timetables by dependencies.timetables.state.collectAsStateWithLifecycle()

    val opened = rememberSaveable(stateSaver = jsonSaver<TimetableSetDraft?>()) {
        mutableStateOf(
            if (timetableId == null) {
                TimetableSetDraft.newFrom(LocalDate.now(ZoneId.systemDefault()))
            } else {
                dependencies.timetables.state.value.set(timetableId)?.let(TimetableSetDraft::of)
            },
        )
    }
    val original = opened.value
    if (original == null) {
        // The set went while the editor was on its way.
        LaunchedEffect(Unit) { onClose() }
        return
    }
    var edited by rememberSaveable(stateSaver = jsonSaver<TimetableSetDraft?>()) { mutableStateOf(null) }
    val draft = edited ?: original
    var errors by remember { mutableStateOf(SetFormErrors()) }
    var isBusy by remember { mutableStateOf(false) }
    var isConfirmingDelete by rememberSaveable { mutableStateOf(false) }

    fun save() {
        val localErrors = draft.localErrors
        if (!localErrors.isEmpty) {
            errors = localErrors
            return
        }
        val user = sessionState.signedInUser ?: return
        val input = draft.input
        isBusy = true
        dependencies.scope.launch {
            val result = if (timetableId != null) {
                dependencies.timetables.updateSet(timetableId, input, user)
            } else {
                dependencies.timetables.createSet(input)
            }
            isBusy = false
            when (result) {
                is ApiResult.Success -> onSaved(result.value)
                is ApiResult.Failure -> errors = SetFormErrors.of(result.failure)
            }
        }
    }

    fun delete() {
        val id = timetableId ?: return
        val user = sessionState.signedInUser ?: return
        isBusy = true
        dependencies.scope.launch {
            val failure = dependencies.timetables.deleteSet(id, user)
            isBusy = false
            if (failure != null) errors = SetFormErrors.of(failure) else onDeleted()
        }
    }

    EditorScaffold(
        title = stringResource(if (timetableId == null) R.string.new_timetable else R.string.timetable_details),
        isBusy = isBusy,
        hasChanges = false,
        onClose = onClose,
        onSave = { save() },
        saveTag = "timetable.set.save",
    ) {
        TimetableSetForm(
            draft = draft,
            onChange = { changed ->
                errors = errors.remaining(draft, changed)
                edited = changed
            },
            errors = errors,
            isEditing = timetableId != null,
            enabled = !isBusy,
            onDelete = { isConfirmingDelete = true },
        )
    }
    if (isConfirmingDelete) {
        val count = timetableId?.let(timetables::set)?.items?.size ?: 0
        AlertDialog(
            onDismissRequest = { isConfirmingDelete = false },
            title = { Text(stringResource(R.string.delete_this_timetable)) },
            text = if (count > 0) {
                { Text(pluralStringResource(R.plurals.weekly_events_will_be_deleted_too, count, count)) }
            } else {
                null
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        isConfirmingDelete = false
                        delete()
                    },
                    modifier = Modifier.testTag("timetable.set.delete.confirm"),
                ) {
                    Text(stringResource(R.string.delete_timetable), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { isConfirmingDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** The timetable editor's form, as values (design.md §6): the name, the two days, and for an existing set the way to delete it. */
@Composable
fun ColumnScope.TimetableSetForm(
    draft: TimetableSetDraft,
    onChange: (TimetableSetDraft) -> Unit,
    errors: SetFormErrors = SetFormErrors(),
    isEditing: Boolean = false,
    enabled: Boolean = true,
    onDelete: () -> Unit = {},
) {
    FormGeneralIssues(errors.general.texts())
    Column(modifier = Modifier.padding(top = 8.dp)) {
        FormTextField(
            value = draft.name,
            onValueChange = { onChange(draft.copy(name = it)) },
            label = stringResource(R.string.name),
            issue = errors.name.text(),
            enabled = enabled,
            tag = "timetable.set.name",
        )
    }
    // A period ends on or after the day it starts: the last day follows a first day moved past it.
    DayRow(
        label = stringResource(R.string.first_day),
        day = draft.validFrom,
        onPick = { onChange(draft.movingFirstDay(it)) },
        enabled = enabled,
        tag = "timetable.set.firstDay",
    )
    DayRow(
        label = stringResource(R.string.last_day),
        day = draft.validTo,
        earliest = draft.validFrom,
        onPick = { onChange(draft.copy(validTo = it)) },
        enabled = enabled,
        tag = "timetable.set.lastDay",
    )
    errors.period?.let { FormIssueText(it) }
    if (isEditing) {
        FormDeleteButton(
            label = stringResource(R.string.delete_timetable),
            onClick = onDelete,
            enabled = enabled,
            tag = "timetable.set.delete",
        )
    }
}

/**
 * A day of a form: its name, and the day as the button that opens the date picker. A day is a date, not a moment:
 * it is written in UTC, where no zone of the device moves it.
 *
 * @param earliest the first day that can be picked; null for any.
 */
@Composable
fun DayRow(
    label: String,
    day: LocalDate,
    onPick: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    earliest: LocalDate? = null,
    enabled: Boolean = true,
    tag: String? = null,
) {
    val formatters = LocalFormatters.current
    var isPicking by rememberSaveable { mutableStateOf(false) }
    val text = formatters.date(Skeletons.DAY, day.atStartOfDay(ZoneOffset.UTC).toInstant(), ZoneOffset.UTC)
    ListItem(
        headlineContent = { Text(label) },
        trailingContent = {
            PickerButton(
                text = text,
                onClick = { isPicking = true },
                enabled = enabled,
                description = stringResource(R.string.what_when, label, text),
                modifier = if (tag != null) Modifier.testTag(tag) else Modifier,
            )
        },
        modifier = modifier,
    )
    if (isPicking) {
        DayPickerDialog(day = day, earliest = earliest, onPick = onPick, onDismiss = { isPicking = false })
    }
}
