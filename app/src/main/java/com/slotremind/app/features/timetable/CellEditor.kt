package com.slotremind.app.features.timetable

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.slotremind.app.R
import com.slotremind.app.ui.FormIssueLine
import com.slotremind.app.ui.LocalFormatters
import com.slotremind.app.ui.LocalStrings
import com.slotremind.app.ui.PickerButtonPadding
import com.slotremind.app.ui.theme.AppIcons

/**
 * One cell of a class in the editor (docs/app-ios.md §4, app-android.md §3.2), as two rows of the form: the day of
 * the week with the start and the end, in quarter hours, and under it where it takes place, with the button that
 * removes the cell at its end — unless it is the class's only one. What is wrong with the cell is said under the
 * location.
 *
 * @param onDelete null when the cell cannot be removed: a class keeps one.
 */
@Composable
fun CellEditor(
    cell: TimetableItemDraft.Cell,
    issues: List<FormIssue>,
    onChange: (TimetableItemDraft.Cell) -> Unit,
    onDelete: (() -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val strings = LocalStrings.current
    val formatters = LocalFormatters.current
    Column(modifier = modifier.padding(vertical = 4.dp)) {
        // TalkBack reads the row as the cell — "Monday, 9:00 – 10:30 AM" — and then its three controls.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .semantics { contentDescription = TimetableText.cellDescription(cell.time, strings, formatters) },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DayMenu(
                weekday = cell.time.weekday,
                onPick = { onChange(cell.copy(time = cell.time.copy(weekday = it))) },
                enabled = enabled,
                tag = "timetable.cell.${cell.id}.day",
            )
            Spacer(modifier = Modifier.weight(1f))
            QuarterHourPicker(
                minute = cell.time.startMinute,
                onPick = { onChange(cell.copy(time = cell.time.copy(startMinute = it))) },
                title = stringResource(R.string.start),
                enabled = enabled,
                tag = "timetable.cell.${cell.id}.start",
            )
            Text(
                text = "–",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.clearAndSetSemantics {},
            )
            QuarterHourPicker(
                minute = cell.time.endMinute,
                onPick = { onChange(cell.copy(time = cell.time.copy(endMinute = it))) },
                title = stringResource(R.string.end),
                isEnd = true,
                enabled = enabled,
                tag = "timetable.cell.${cell.id}.end",
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = if (onDelete != null) 4.dp else 16.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = cell.location,
                onValueChange = { onChange(cell.copy(location = it)) },
                label = { Text(stringResource(R.string.location)) },
                enabled = enabled,
                singleLine = true,
                isError = issues.any { it == FormIssue.LocationTooLong },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                modifier = Modifier.weight(1f).testTag("timetable.cell.${cell.id}.location"),
            )
            if (onDelete != null) {
                IconButton(onClick = onDelete, enabled = enabled, modifier = Modifier.testTag("timetable.cell.${cell.id}.delete")) {
                    Icon(AppIcons.delete, contentDescription = stringResource(R.string.delete))
                }
            }
        }
        for (issue in issues) {
            FormIssueText(issue)
        }
    }
}

/**
 * The days from Monday, by the names the locale gives them. Closed, the menu shows the short name: the full one
 * and two time pickers do not fit a 360 dp row. TalkBack hears "Day" and the full name.
 */
@Composable
private fun DayMenu(weekday: Int, onPick: (Int) -> Unit, enabled: Boolean, tag: String) {
    val locale = LocalFormatters.current.locale
    val label = stringResource(R.string.day)
    val name = TimetableText.weekdayName(weekday, locale)
    var isOpen by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(
            onClick = { isOpen = true },
            enabled = enabled,
            contentPadding = PickerButtonPadding,
            modifier = Modifier
                .testTag(tag)
                .semantics {
                    contentDescription = label
                    stateDescription = name
                },
        ) {
            Text(TimetableText.shortWeekdayName(weekday, locale), maxLines = 1)
            Spacer(modifier = Modifier.width(4.dp))
            Icon(AppIcons.dayMenu, contentDescription = null, modifier = Modifier.size(18.dp))
        }
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            for (option in 1..DAYS_PER_WEEK) {
                DropdownMenuItem(
                    text = { Text(TimetableText.weekdayName(option, locale)) },
                    onClick = {
                        onPick(option)
                        isOpen = false
                    },
                )
            }
        }
    }
}

private const val DAYS_PER_WEEK = 7

/** One line that says what is wrong, under the field or the cell it is about, or over the form. */
@Composable
fun FormIssueText(issue: FormIssue, modifier: Modifier = Modifier) {
    FormIssueLine(issue.message(LocalStrings.current), modifier)
}

/** What is wrong, as the words to show under a field; null when nothing is. */
@Composable
fun FormIssue?.text(): String? = this?.message(LocalStrings.current)

/** The lines over a form, as words. */
@Composable
fun List<FormIssue>.texts(): List<String> {
    val strings = LocalStrings.current
    return map { it.message(strings) }
}
