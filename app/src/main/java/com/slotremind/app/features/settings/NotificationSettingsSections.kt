package com.slotremind.app.features.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.slotremind.app.R
import com.slotremind.app.features.timetable.QuarterHourPicker
import com.slotremind.app.model.NotificationSettings
import com.slotremind.app.model.QuietHours
import com.slotremind.app.services.SettingsStore
import com.slotremind.app.ui.IssueLine
import com.slotremind.app.ui.LocalFormatters
import com.slotremind.app.ui.LocalStrings
import com.slotremind.app.ui.SectionFootnote
import com.slotremind.app.ui.SectionHeader
import com.slotremind.app.ui.SwitchRow
import com.slotremind.app.ui.theme.AppIcons

/** What the digest switch turns on: 08:00 in the server's zone (docs/app-ios.md §4). */
const val STANDARD_DIGEST_MINUTE = 480

/**
 * The notification settings as sections of the Settings list (docs/app-ios.md §4, app-android.md §4): the two
 * reminders' leads, which kinds are sent, the daily summary, the quiet hours. Each change goes back whole through
 * `onChange` with the section it came from; a save that failed is said under that section. The device's permission
 * row comes with the push step.
 *
 * @param serverZoneId the zone the digest and the quiet hours are counted in; a note says so when it is not the device's.
 */
@Suppress("LongParameterList")
fun LazyListScope.notificationSettingsSections(
    settings: NotificationSettings,
    saveFailure: SettingsStore.SaveFailure?,
    serverZoneId: String,
    deviceZoneId: String,
    onChange: (SettingsStore.Section, (NotificationSettings) -> NotificationSettings) -> Unit,
    onOpenLeads: (LeadsKind) -> Unit,
) {
    val zoneNote = serverZoneId.takeIf { it != deviceZoneId }

    // Reminders
    item(key = "reminders.header", contentType = "header") { SectionHeader(stringResource(R.string.reminders)) }
    item(key = "reminders.evaluation", contentType = "row") {
        LeadsRow(
            title = stringResource(R.string.evaluation_reminders),
            leads = settings.evaluationLeads,
            onClick = { onOpenLeads(LeadsKind.EVALUATION) },
            tag = "settings.evaluationLeads",
        )
    }
    item(key = "reminders.slot", contentType = "row") {
        LeadsRow(
            title = stringResource(R.string.open_slot_reminders),
            leads = settings.slotLeads,
            onClick = { onOpenLeads(LeadsKind.SLOT) },
            tag = "settings.slotLeads",
        )
    }
    item(key = "reminders.footer", contentType = "footer") {
        Column {
            SectionFootnote(stringResource(R.string.an_open_slot_reminder_means_nobody_has_b))
            SectionFootnote(stringResource(R.string.exam_reminders_use_the_evaluation_leads))
            FailureLine(saveFailure, setOf(SettingsStore.Section.EVALUATION_LEADS, SettingsStore.Section.SLOT_LEADS))
        }
    }

    // Which kinds are sent
    item(key = "kinds.header", contentType = "header") { SectionHeader(stringResource(R.string.notifications)) }
    item(key = "kinds.created", contentType = "switch") {
        SwitchRow(
            title = stringResource(R.string.new_evaluation_booked),
            checked = settings.notifyEvaluationCreated,
            onCheckedChange = { on -> onChange(SettingsStore.Section.KINDS) { it.copy(notifyEvaluationCreated = on) } },
            tag = "settings.notifyEvaluationCreated",
        )
    }
    item(key = "kinds.cancelled", contentType = "switch") {
        SwitchRow(
            title = stringResource(R.string.evaluation_cancelled),
            checked = settings.notifyEvaluationCancelled,
            onCheckedChange = { on -> onChange(SettingsStore.Section.KINDS) { it.copy(notifyEvaluationCancelled = on) } },
            tag = "settings.notifyEvaluationCancelled",
        )
    }
    item(key = "kinds.conflict", contentType = "switch") {
        SwitchRow(
            title = stringResource(R.string.conflict_with_an_event),
            checked = settings.notifyConflict,
            onCheckedChange = { on -> onChange(SettingsStore.Section.KINDS) { it.copy(notifyConflict = on) } },
            tag = "settings.notifyConflict",
        )
    }
    item(key = "kinds.footer", contentType = "footer") {
        FailureLine(saveFailure, setOf(SettingsStore.Section.KINDS))
    }

    // The daily summary
    item(key = "digest.header", contentType = "header") { SectionHeader(stringResource(R.string.daily_summary)) }
    item(key = "digest.switch", contentType = "switch") {
        SwitchRow(
            title = stringResource(R.string.daily_summary),
            checked = settings.dailyDigestMinute != null,
            onCheckedChange = { on ->
                onChange(SettingsStore.Section.DAILY_DIGEST) { it.copy(dailyDigestMinute = if (on) STANDARD_DIGEST_MINUTE else null) }
            },
            tag = "settings.dailyDigest",
        )
    }
    settings.dailyDigestMinute?.let { minute ->
        item(key = "digest.time", contentType = "picker") {
            TimeRow(
                label = stringResource(R.string.time),
                minute = minute,
                onPick = { picked -> onChange(SettingsStore.Section.DAILY_DIGEST) { it.copy(dailyDigestMinute = picked) } },
                tag = "settings.dailyDigestTime",
            )
        }
    }
    item(key = "digest.footer", contentType = "footer") {
        Column {
            zoneNote?.let { SectionFootnote(stringResource(R.string.times_follow_the_server_s_time_zone, it)) }
            FailureLine(saveFailure, setOf(SettingsStore.Section.DAILY_DIGEST))
        }
    }

    // The quiet hours
    item(key = "quiet.header", contentType = "header") { SectionHeader(stringResource(R.string.quiet_hours)) }
    item(key = "quiet.rows", contentType = "quiet") {
        QuietHoursRows(settings.quietHours, zoneNote, saveFailure, onChange)
    }
}

/**
 * The quiet hours' switch, its two pickers while they are on, and the footer — one item, so that the line about a
 * start and an end set to the same minute lives beside the pickers that made it.
 */
@Composable
private fun QuietHoursRows(
    hours: QuietHours?,
    zoneNote: String?,
    saveFailure: SettingsStore.SaveFailure?,
    onChange: (SettingsStore.Section, (NotificationSettings) -> NotificationSettings) -> Unit,
) {
    // The server refuses a start and an end at the same minute: such a pick is not followed, and this says why.
    var clash by rememberSaveable { mutableStateOf(false) }

    fun pick(changed: QuietHours) {
        if (!changed.isValid) {
            clash = true
            return
        }
        clash = false
        onChange(SettingsStore.Section.QUIET_HOURS) { it.copy(quietHours = changed) }
    }

    Column {
        SwitchRow(
            title = stringResource(R.string.quiet_hours),
            checked = hours != null,
            onCheckedChange = { on ->
                clash = false
                onChange(SettingsStore.Section.QUIET_HOURS) { it.copy(quietHours = if (on) QuietHours.STANDARD else null) }
            },
            tag = "settings.quietHours",
        )
        if (hours != null) {
            TimeRow(
                label = stringResource(R.string.start),
                minute = hours.startMinute,
                onPick = { pick(hours.copy(startMinute = it)) },
                tag = "settings.quietHoursStart",
            )
            TimeRow(
                label = stringResource(R.string.end),
                minute = hours.endMinute,
                onPick = { pick(hours.copy(endMinute = it)) },
                tag = "settings.quietHoursEnd",
            )
        }
        SectionFootnote(stringResource(R.string.quiet_hours_may_run_past_midnight_remind))
        zoneNote?.let { SectionFootnote(stringResource(R.string.times_follow_the_server_s_time_zone, it)) }
        if (clash) IssueLine(stringResource(R.string.start_and_end_must_differ), tag = "settings.issue")
        FailureLine(saveFailure, setOf(SettingsStore.Section.QUIET_HOURS))
    }
}

/** A reminder's row: its name, the leads summed up, and the way to its picker. */
@Composable
private fun LeadsRow(title: String, leads: List<Int>, onClick: () -> Unit, tag: String) {
    val strings = LocalStrings.current
    val formatters = LocalFormatters.current
    ListItem(
        headlineContent = { Text(title) },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = SettingsText.leadsSummary(leads, strings, formatters),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.width(4.dp))
                Icon(AppIcons.disclosure, contentDescription = null)
            }
        },
        modifier = Modifier
            .clickable(role = Role.Button, onClick = onClick)
            .testTag(tag),
    )
}

/** A time of day in quarter hours, picked as in the class editor. 00:00 is midnight, never the end of the day. */
@Composable
private fun TimeRow(label: String, minute: Int, onPick: (Int) -> Unit, tag: String) {
    ListItem(
        headlineContent = { Text(label) },
        trailingContent = { QuarterHourPicker(minute = minute, onPick = onPick, title = label, tag = tag) },
    )
}

/** What a failed save says under the sections it came from; nothing elsewhere. */
@Composable
private fun FailureLine(saveFailure: SettingsStore.SaveFailure?, sections: Set<SettingsStore.Section>) {
    if (saveFailure == null || saveFailure.sections.none { it in sections }) return
    IssueLine(SettingsText.saveFailureMessage(saveFailure.failure, LocalStrings.current), tag = "settings.issue")
}
