package com.slotremind.app.ui

import android.text.format.DateFormat
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.slotremind.app.R
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/*
 * The system's pickers for a day and for a time of day, each in its dialog (docs/app-android.md §3.2): what iOS's
 * `DatePicker` rows are. Material's pickers count a day in UTC milliseconds; a `LocalDate` goes in and comes out.
 */

/**
 * Material's date picker for one day.
 *
 * @param earliest the first day that can be picked; null for any.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DayPickerDialog(day: LocalDate, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit, earliest: LocalDate? = null) {
    val selectable = remember(earliest) {
        object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean = earliest == null || utcTimeMillis >= earliest.utcMillis()

            override fun isSelectableYear(year: Int): Boolean = earliest == null || year >= earliest.year
        }
    }
    val state = rememberDatePickerState(initialSelectedDateMillis = day.utcMillis(), selectableDates = selectable)
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    state.selectedDateMillis?.let { onPick(Instant.ofEpochMilli(it).atOffset(ZoneOffset.UTC).toLocalDate()) }
                    onDismiss()
                },
                modifier = Modifier.testTag("picker.ok"),
            ) {
                Text(stringResource(android.R.string.ok))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    ) {
        DatePicker(state = state)
    }
}

/** Material's time picker for a time of day to the minute, on the clock the device counts hours with. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeOfDayPickerDialog(minute: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    val state = rememberTimePickerState(
        initialHour = minute / MINUTES_PER_HOUR,
        initialMinute = minute % MINUTES_PER_HOUR,
        is24Hour = DateFormat.is24HourFormat(LocalContext.current),
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    onPick(state.hour * MINUTES_PER_HOUR + state.minute)
                    onDismiss()
                },
                modifier = Modifier.testTag("picker.ok"),
            ) {
                Text(stringResource(android.R.string.ok))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
        text = { TimePicker(state = state) },
    )
}

private const val MINUTES_PER_HOUR = 60

private fun LocalDate.utcMillis(): Long = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
