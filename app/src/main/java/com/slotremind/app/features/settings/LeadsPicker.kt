package com.slotremind.app.features.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.slotremind.app.R
import com.slotremind.app.features.timetable.failureIcon
import com.slotremind.app.model.LeadMinutes
import com.slotremind.app.services.LoadState
import com.slotremind.app.ui.EmptyState
import com.slotremind.app.ui.IssueLine
import com.slotremind.app.ui.LocalDependencies
import com.slotremind.app.ui.LocalFormatters
import com.slotremind.app.ui.LocalStrings
import com.slotremind.app.ui.SectionFootnote
import com.slotremind.app.ui.SectionHeader
import com.slotremind.app.ui.theme.AppIcons
import com.slotremind.app.ui.theme.SlotRemindTheme
import kotlinx.coroutines.launch

/**
 * The leads of one reminder (docs/app-ios.md §4, app-android.md §4): how long before an evaluation, or an open slot,
 * the notification goes out. The presets are rows to check, any other number of minutes is typed in; the server
 * takes ten at most, between a minute and a week. Every change is handed back whole and saved by the settings store
 * as the Settings tab's are. A screen under the Settings tab; after a process death the settings are not there yet,
 * so the screen reads them (as the tab would) and says so when it cannot.
 */
@Composable
fun LeadsPickerScreen(kind: LeadsKind, onBack: () -> Unit) {
    val dependencies = LocalDependencies.current
    val state by dependencies.settings.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) {
        if (dependencies.settings.state.value.loadState == LoadState.Idle) dependencies.settings.load()
    }
    LeadsPickerContent(
        kind = kind,
        leads = state.settings?.let(kind::leads),
        loadState = state.loadState,
        onBack = onBack,
        onChange = { leads -> dependencies.settings.update(kind.section) { kind.withLeads(it, leads) } },
        onRetry = { dependencies.scope.launch { dependencies.settings.load() } },
    )
}

/**
 * The picker as values (design.md §6): the presets, the leads the user typed, the field for another one.
 *
 * @param leads what is on now, descending; null while the settings are not on hand.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LeadsPickerContent(
    kind: LeadsKind,
    leads: List<Int>?,
    loadState: LoadState,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    onChange: (List<Int>) -> Unit = {},
    onRetry: () -> Unit = {},
) {
    val strings = LocalStrings.current
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(if (kind == LeadsKind.EVALUATION) R.string.evaluation_reminders else R.string.open_slot_reminders),
                        modifier = Modifier.semantics { heading() },
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("leads.back")) {
                        Icon(AppIcons.back, contentDescription = stringResource(R.string.back))
                    }
                },
            )
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
            when {
                leads != null -> LeadsList(leads, onChange)
                loadState is LoadState.Failed -> EmptyState(
                    icon = failureIcon(loadState.failure),
                    title = loadState.failure.message(strings),
                    actionLabel = stringResource(R.string.try_again),
                    onAction = onRetry,
                )
                else -> CircularProgressIndicator(modifier = Modifier.testTag("leads.loading"))
            }
        }
    }
}

@Composable
private fun LeadsList(leads: List<Int>, onChange: (List<Int>) -> Unit) {
    val strings = LocalStrings.current
    val formatters = LocalFormatters.current
    val accent = SlotRemindTheme.tokens.accent
    var customText by rememberSaveable { mutableStateOf("") }
    var inputIssue by remember { mutableStateOf<LeadMinutes.InputIssue?>(null) }
    val custom = LeadMinutes.custom(leads)

    fun add() {
        when (val parsed = LeadMinutes.parse(customText, leads)) {
            is LeadMinutes.Parsed.Accepted -> {
                onChange(LeadMinutes.normalized(leads + parsed.minutes))
                customText = ""
                inputIssue = null
            }
            is LeadMinutes.Parsed.Rejected -> inputIssue = parsed.issue
        }
    }

    LazyColumn(modifier = Modifier.fillMaxSize().testTag("leads.list"), contentPadding = PaddingValues(bottom = 16.dp)) {
        item(key = "presets.header", contentType = "header") { SectionHeader(stringResource(R.string.before_it_begins)) }
        items(LeadMinutes.PRESETS, key = { "preset:$it" }, contentType = { "preset" }) { preset ->
            val isOn = preset in leads
            ListItem(
                headlineContent = { Text(SettingsText.leadName(preset, formatters)) },
                trailingContent = if (isOn) {
                    { Icon(AppIcons.selected, contentDescription = null, tint = accent) }
                } else {
                    null
                },
                modifier = Modifier
                    .selectable(
                        selected = isOn,
                        // The server takes ten: one more cannot be turned on, those on can be turned off.
                        enabled = isOn || leads.size < LeadMinutes.MAX_COUNT,
                        role = Role.Checkbox,
                        onClick = { onChange(LeadMinutes.toggling(preset, leads)) },
                    )
                    .testTag("leads.preset.$preset"),
            )
        }
        if (leads.isEmpty()) {
            item(key = "presets.footer", contentType = "footer") {
                SectionFootnote(stringResource(R.string.no_reminder_is_sent_while_nothing_is_cho))
            }
        }
        item(key = "custom.header", contentType = "header") { SectionHeader(stringResource(R.string.custom)) }
        items(custom, key = { "custom:$it" }, contentType = { "custom" }) { lead ->
            ListItem(
                headlineContent = { Text(SettingsText.leadName(lead, formatters)) },
                trailingContent = {
                    // The end of the row, where a cell's button is in the class editor (app-android.md §3.2); iOS swipes.
                    IconButton(
                        onClick = { onChange(LeadMinutes.normalized(leads.filter { it != lead })) },
                        modifier = Modifier.testTag("leads.custom.$lead.delete"),
                    ) {
                        Icon(AppIcons.delete, contentDescription = stringResource(R.string.delete))
                    }
                },
                modifier = Modifier.testTag("leads.custom.$lead"),
            )
        }
        item(key = "custom.field", contentType = "field") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = customText,
                    onValueChange = {
                        customText = it
                        inputIssue = null
                    },
                    label = { Text(stringResource(R.string.minutes)) },
                    singleLine = true,
                    isError = inputIssue != null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { add() }),
                    modifier = Modifier.weight(1f).testTag("leads.customField"),
                )
                TextButton(onClick = { add() }, enabled = customText.isNotBlank(), modifier = Modifier.testTag("leads.add")) {
                    Text(stringResource(R.string.add))
                }
            }
        }
        item(key = "custom.footer", contentType = "footer") {
            val issue = inputIssue
            if (issue != null) {
                IssueLine(SettingsText.inputIssueMessage(issue, strings), tag = "leads.issue")
            } else {
                SectionFootnote(stringResource(R.string.any_number_of_minutes_from_1_to_10_080_a))
            }
        }
    }
}
