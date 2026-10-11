package com.slotremind.app.features.timetable

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.slotremind.app.R
import com.slotremind.app.ui.LocalFormatters
import com.slotremind.app.ui.PickerButton

/**
 * A time of day in quarter hours (docs/app-android.md §3.2): the button that shows it, and behind it a dialog with
 * the hour in a menu — counted the way the device counts hours — and the quarter in four segments. Material's own
 * time picker has no minute interval, as SwiftUI's has none; iOS wraps `UIDatePicker`, here the picker is put
 * together from Material's parts.
 *
 * @param minute minutes after midnight. A value off the quarter hour — another client stored it — stays as it is
 *   until the user picks a time.
 * @param title what the time is: "Start", "End" — the dialog's title, and how TalkBack names the button.
 * @param isEnd an end time: 00:00 stands for 24:00, the end of the day.
 * @param tag for UI tests.
 */
@Composable
fun QuarterHourPicker(
    minute: Int,
    onPick: (Int) -> Unit,
    title: String,
    modifier: Modifier = Modifier,
    isEnd: Boolean = false,
    enabled: Boolean = true,
    tag: String? = null,
) {
    val formatters = LocalFormatters.current
    var isPicking by rememberSaveable { mutableStateOf(false) }
    val time = TimetableText.time(minute, formatters)
    PickerButton(
        text = time,
        onClick = { isPicking = true },
        enabled = enabled,
        description = stringResource(R.string.what_when, title, time),
        modifier = if (tag != null) modifier.testTag(tag) else modifier,
    )
    if (isPicking) {
        QuarterHourDialog(
            minute = minute,
            title = title,
            onPick = { picked -> onPick(QuarterHour.snap(picked, isEnd)) },
            onDismiss = { isPicking = false },
        )
    }
}

/** The dialog of [QuarterHourPicker]: the hour, the quarter, OK. What it hands back is still to be snapped. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QuarterHourDialog(minute: Int, title: String, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    val formatters = LocalFormatters.current
    val shown = remember(minute) { QuarterHour.shown(minute) }
    var hour by rememberSaveable { mutableIntStateOf(shown.first) }
    var quarter by rememberSaveable { mutableIntStateOf(shown.second - shown.second % QuarterHour.STEP) }
    var isChoosingHour by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                ExposedDropdownMenuBox(expanded = isChoosingHour, onExpandedChange = { isChoosingHour = it }) {
                    OutlinedTextField(
                        value = TimetableText.hourName(hour, formatters),
                        onValueChange = {},
                        readOnly = true,
                        singleLine = true,
                        label = { Text(stringResource(R.string.hour)) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = isChoosingHour) },
                        modifier = Modifier
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                            .fillMaxWidth()
                            .testTag("quarterHour.hour"),
                    )
                    ExposedDropdownMenu(expanded = isChoosingHour, onDismissRequest = { isChoosingHour = false }) {
                        for (option in 0 until HOURS_PER_DAY) {
                            DropdownMenuItem(
                                text = { Text(TimetableText.hourName(option, formatters)) },
                                onClick = {
                                    hour = option
                                    isChoosingHour = false
                                },
                                modifier = Modifier.testTag("quarterHour.hour.$option"),
                            )
                        }
                    }
                }
                val quarters = (0 until MINUTES_PER_HOUR step QuarterHour.STEP).toList()
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    quarters.forEachIndexed { index, option ->
                        SegmentedButton(
                            selected = quarter == option,
                            onClick = { quarter = option },
                            shape = SegmentedButtonDefaults.itemShape(index = index, count = quarters.size),
                            // The check mark of a chosen segment would take the room of the two digits.
                            icon = {},
                            modifier = Modifier.testTag("quarterHour.minute.$option"),
                        ) {
                            Text(String.format(formatters.locale, "%02d", option))
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onPick(hour * MINUTES_PER_HOUR + quarter)
                    onDismiss()
                },
                modifier = Modifier.testTag("quarterHour.ok"),
            ) {
                Text(stringResource(android.R.string.ok))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

private const val HOURS_PER_DAY = 24
private const val MINUTES_PER_HOUR = 60
