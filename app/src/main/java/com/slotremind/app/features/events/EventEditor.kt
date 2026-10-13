package com.slotremind.app.features.events

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.slotremind.app.R
import com.slotremind.app.api.ApiResult
import com.slotremind.app.features.timetable.ColorChoiceGrid
import com.slotremind.app.features.timetable.DayRow
import com.slotremind.app.features.timetable.FormIssueText
import com.slotremind.app.features.timetable.text
import com.slotremind.app.features.timetable.texts
import com.slotremind.app.model.PersonalEvent
import com.slotremind.app.model.TimeRules
import com.slotremind.app.model.signedInUser
import com.slotremind.app.text.Skeletons
import com.slotremind.app.ui.DayPickerDialog
import com.slotremind.app.ui.EditorScaffold
import com.slotremind.app.ui.FormDeleteButton
import com.slotremind.app.ui.FormGeneralIssues
import com.slotremind.app.ui.FormPlaces
import com.slotremind.app.ui.FormSection
import com.slotremind.app.ui.FormTextField
import com.slotremind.app.ui.LocalDependencies
import com.slotremind.app.ui.LocalFormatters
import com.slotremind.app.ui.PickerButton
import com.slotremind.app.ui.TimeOfDayPickerDialog
import com.slotremind.app.ui.formPlace
import com.slotremind.app.ui.jsonSaver
import com.slotremind.app.ui.theme.SlotRemindTheme
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.launch

/**
 * The editor that writes a personal event (docs/app-ios.md §4, app-android.md §3.2): a new one from a spot in the
 * grid, or one the agenda has. "Save" sends the whole event — `createEvent` or `updateEvent` — and the editor
 * closes when the server has stored it; when it has not, the form stays as it is and says why, where it went
 * wrong. Closing asks before it throws changes away.
 *
 * Times are shown and picked in the zone the grid shows — the device's — and an all-day event is bounded by the
 * midnights of the zone the server keeps for the user (§5.4).
 *
 * @param event null for a new event.
 * @param suggestedStart where a new event begins — the spot the grid was pressed on — for an hour.
 * @param onFinished the server has stored or deleted the event: the editor closes, and so does a detail sheet under it.
 */
@Composable
fun EventEditor(event: PersonalEvent?, suggestedStart: Instant?, onClose: () -> Unit, onFinished: () -> Unit) {
    val dependencies = LocalDependencies.current
    val sessionState by dependencies.session.state.collectAsStateWithLifecycle()
    val zone = remember { dependencies.agenda.state.value.zone }
    // The zone the server keeps for the user; the device's when this device does not know it.
    val allDayZone = sessionState.signedInUser?.timeZone ?: zone

    fun opening(): EventDraft = event?.let { EventDraft.of(it, zone, allDayZone) }
        ?: EventDraft.newFrom(suggestedStart ?: EventDraft.toTheMinute(Instant.now()), zone)

    // What "Cancel" goes back to: kept, so that a process death does not move a new event's hour to "now".
    val opened = rememberSaveable(stateSaver = jsonSaver<EventDraft?>()) { mutableStateOf<EventDraft?>(opening()) }
    val original = opened.value ?: remember { opening() }
    // What the form holds once it has been touched; null until then.
    var edited by rememberSaveable(stateSaver = jsonSaver<EventDraft?>()) { mutableStateOf(null) }
    val draft = edited ?: original
    var errors by remember { mutableStateOf(EventFormErrors()) }
    // Counts the saves that failed: the form scrolls to what went wrong each time.
    var failures by remember { mutableIntStateOf(0) }
    var isBusy by remember { mutableStateOf(false) }
    var isConfirmingDelete by rememberSaveable { mutableStateOf(false) }

    fun show(found: EventFormErrors) {
        errors = found
        failures += 1
    }

    /**
     * What can be told is wrong is said without asking the server; otherwise the event is sent, and a failure goes
     * where it belongs in the form (`EventFormErrors`).
     */
    fun save() {
        val localErrors = draft.localErrors
        if (!localErrors.isEmpty) {
            show(localErrors)
            return
        }
        val user = sessionState.signedInUser ?: return
        val input = draft.input(allDayZone)
        isBusy = true
        dependencies.scope.launch {
            val result = if (event != null) {
                dependencies.events.update(event.id, input, user)
            } else {
                dependencies.events.create(input, user)
            }
            isBusy = false
            when (result) {
                is ApiResult.Success -> onFinished()
                is ApiResult.Failure -> show(EventFormErrors.of(result.failure))
            }
        }
    }

    fun delete() {
        val id = event?.id ?: return
        val user = sessionState.signedInUser ?: return
        isBusy = true
        dependencies.scope.launch {
            val failure = dependencies.events.delete(id, user)
            isBusy = false
            if (failure != null) show(EventFormErrors.of(failure)) else onFinished()
        }
    }

    EditorScaffold(
        title = stringResource(if (event == null) R.string.new_event else R.string.edit_event),
        isBusy = isBusy,
        hasChanges = draft.differs(original),
        onClose = onClose,
        onSave = { save() },
        saveTag = "event.save",
    ) {
        EventForm(
            draft = draft,
            // An edit takes away what was said about the field it touched.
            onChange = { changed ->
                errors = errors.remaining(draft, changed)
                edited = changed
            },
            zone = zone,
            errors = errors,
            failures = failures,
            isEditing = event != null,
            enabled = !isBusy,
            onDelete = { isConfirmingDelete = true },
        )
    }
    if (isConfirmingDelete) {
        AlertDialog(
            onDismissRequest = { isConfirmingDelete = false },
            title = { Text(stringResource(R.string.delete_this_event)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        isConfirmingDelete = false
                        delete()
                    },
                    modifier = Modifier.testTag("event.delete.confirm"),
                ) {
                    Text(stringResource(R.string.delete_event), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { isConfirmingDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/**
 * The event editor's form, as values (design.md §6): the editor fills it from what is being written, previews pass
 * each state. The title and the place, the all-day switch with the two bounds under it — days when it is on, days
 * and times when it is off — the notes, then the colour.
 *
 * @param zone the zone the times are shown and picked in: the device's.
 * @param failures changes when a save has failed: the form then scrolls to the first thing that is wrong.
 * @param isEditing whether the event exists: it can then be deleted from here.
 */
@Composable
fun ColumnScope.EventForm(
    draft: EventDraft,
    onChange: (EventDraft) -> Unit,
    zone: ZoneId,
    errors: EventFormErrors = EventFormErrors(),
    failures: Int = 0,
    isEditing: Boolean = false,
    enabled: Boolean = true,
    onDelete: () -> Unit = {},
) {
    val places = remember { FormPlaces() }
    LaunchedEffect(failures) {
        if (failures > 0) errors.firstPlace?.let { places.show(it) }
    }

    FormGeneralIssues(errors.general.texts(), Modifier.formPlace(places, EventFormErrors.Place.GENERAL))
    Column(modifier = Modifier.padding(top = 8.dp).formPlace(places, EventFormErrors.Place.TITLE)) {
        FormTextField(
            value = draft.title,
            onValueChange = { onChange(draft.copy(title = it)) },
            label = stringResource(R.string.title),
            issue = errors.title.text(),
            enabled = enabled,
            tag = "event.title",
        )
    }
    Column(modifier = Modifier.formPlace(places, EventFormErrors.Place.LOCATION)) {
        FormTextField(
            value = draft.location,
            onValueChange = { onChange(draft.copy(location = it)) },
            label = stringResource(R.string.location),
            issue = errors.location.text(),
            enabled = enabled,
            tag = "event.location",
        )
    }
    Column(modifier = Modifier.formPlace(places, EventFormErrors.Place.TIME)) {
        ListItem(
            headlineContent = { Text(stringResource(R.string.all_day_27fa)) },
            trailingContent = { Switch(checked = draft.isAllDay, onCheckedChange = null, enabled = enabled) },
            modifier = Modifier
                .toggleable(
                    value = draft.isAllDay,
                    enabled = enabled,
                    role = Role.Switch,
                    onValueChange = { onChange(draft.settingAllDay(it, zone)) },
                )
                .testTag("event.allDay"),
        )
        if (draft.isAllDay) {
            // A last day is on or after the first: it follows a first day moved past it.
            DayRow(
                label = stringResource(R.string.starts),
                day = draft.firstDay,
                onPick = { onChange(draft.movingFirstDay(it)) },
                enabled = enabled,
                tag = "event.firstDay",
            )
            DayRow(
                label = stringResource(R.string.ends),
                day = draft.lastDay,
                earliest = draft.firstDay,
                onPick = { onChange(draft.movingLastDay(it)) },
                enabled = enabled,
                tag = "event.lastDay",
            )
        } else {
            // Moving the start takes the end along; an end comes at least a minute after the start.
            MomentRow(
                label = stringResource(R.string.starts),
                moment = draft.start,
                zone = zone,
                onPickDay = { onChange(draft.settingStartDay(it, zone)) },
                onPickMinute = { onChange(draft.settingStartMinute(it, zone)) },
                enabled = enabled,
                tag = "event.start",
            )
            MomentRow(
                label = stringResource(R.string.ends),
                moment = draft.end,
                zone = zone,
                earliestDay = draft.start.atZone(zone).toLocalDate(),
                onPickDay = { onChange(draft.settingEndDay(it, zone)) },
                onPickMinute = { onChange(draft.settingEndMinute(it, zone)) },
                enabled = enabled,
                tag = "event.end",
            )
        }
        for (issue in errors.time) {
            FormIssueText(issue)
        }
    }
    Column(modifier = Modifier.formPlace(places, EventFormErrors.Place.MEMO)) {
        FormTextField(
            value = draft.memo,
            onValueChange = { onChange(draft.copy(memo = it)) },
            label = stringResource(R.string.notes),
            issue = errors.memo.text(),
            enabled = enabled,
            isMultiline = true,
            tag = "event.memo",
        )
    }
    FormSection(stringResource(R.string.color), Modifier.formPlace(places, EventFormErrors.Place.COLOR)) {
        ColorChoiceGrid(
            selection = draft.color,
            onSelect = { onChange(draft.copy(color = it)) },
            standardFill = SlotRemindTheme.tokens.blockEvent,
            enabled = enabled,
        )
        errors.color?.let { FormIssueText(it) }
    }
    if (isEditing) {
        FormDeleteButton(
            label = stringResource(R.string.delete_event),
            onClick = onDelete,
            enabled = enabled,
            tag = "event.delete",
        )
    }
}

/**
 * A moment of a form — a day and a time of day in `zone` — as two buttons, each opening its picker: Material has
 * no picker for both at once (app-android.md §3.2).
 *
 * @param earliestDay the first day that can be picked; null for any.
 */
@Composable
private fun MomentRow(
    label: String,
    moment: Instant,
    zone: ZoneId,
    onPickDay: (LocalDate) -> Unit,
    onPickMinute: (Int) -> Unit,
    enabled: Boolean,
    tag: String,
    earliestDay: LocalDate? = null,
) {
    val formatters = LocalFormatters.current
    var isPickingDay by rememberSaveable { mutableStateOf(false) }
    var isPickingTime by rememberSaveable { mutableStateOf(false) }
    val day = formatters.date(Skeletons.DAY, moment, zone)
    val time = formatters.date(Skeletons.TIME, moment, zone)
    ListItem(
        headlineContent = { Text(label) },
        trailingContent = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PickerButton(
                    text = day,
                    onClick = { isPickingDay = true },
                    enabled = enabled,
                    description = stringResource(R.string.what_when, label, day),
                    modifier = Modifier.testTag("$tag.day"),
                )
                PickerButton(
                    text = time,
                    onClick = { isPickingTime = true },
                    enabled = enabled,
                    description = stringResource(R.string.what_when, label, time),
                    modifier = Modifier.testTag("$tag.time"),
                )
            }
        },
    )
    if (isPickingDay) {
        DayPickerDialog(
            day = moment.atZone(zone).toLocalDate(),
            earliest = earliestDay,
            onPick = onPickDay,
            onDismiss = { isPickingDay = false },
        )
    }
    if (isPickingTime) {
        TimeOfDayPickerDialog(
            minute = TimeRules.wallClockMinutes(moment, zone),
            onPick = onPickMinute,
            onDismiss = { isPickingTime = false },
        )
    }
}
