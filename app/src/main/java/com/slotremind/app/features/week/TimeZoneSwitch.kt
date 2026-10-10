package com.slotremind.app.features.week

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.slotremind.app.R
import com.slotremind.app.api.ApiResult
import com.slotremind.app.model.ApiFailure
import com.slotremind.app.services.AgendaStore
import com.slotremind.app.services.SessionStore

/**
 * Moving the server to the device's zone (docs/app-ios.md §2, §4): the confirmation the Week tab's banner and the
 * Settings tab's time zone section (step 4d) both ask, and the one path both take — `updateMe`, then every loaded
 * week again from the server. When `updateMe` fails nothing is touched and the failure is returned for the
 * caller's line.
 */
object TimeZoneSwitch {
    suspend fun perform(zoneId: String, session: SessionStore, agenda: AgendaStore): ApiFailure? =
        when (val result = session.updateTimeZone(zoneId)) {
            is ApiResult.Success -> {
                agenda.reloadAfterServerZoneChange(result.value)
                null
            }
            is ApiResult.Failure -> result.failure
        }
}

/** "Switch to {device}?": what changing the server's zone moves, and the button that does it (app-android.md §3.2). */
@Composable
fun TimeZoneSwitchDialog(device: String, onSwitch: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.switch_to, device)) },
        text = { Text(stringResource(R.string.your_weekly_events_quiet_hours_and_daily, device)) },
        confirmButton = {
            TextButton(
                onClick = {
                    onDismiss()
                    onSwitch()
                },
                modifier = Modifier.testTag("timeZone.switch"),
            ) {
                Text(stringResource(R.string.switch_))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}
