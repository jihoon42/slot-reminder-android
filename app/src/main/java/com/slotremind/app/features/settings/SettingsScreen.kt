package com.slotremind.app.features.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.slotremind.app.R
import com.slotremind.app.features.timetable.failureIcon
import com.slotremind.app.features.week.TimeZoneSwitch
import com.slotremind.app.features.week.TimeZoneSwitchDialog
import com.slotremind.app.features.week.WeekStatusText
import com.slotremind.app.model.NotificationSettings
import com.slotremind.app.model.SupportLinks
import com.slotremind.app.model.User
import com.slotremind.app.model.signedInUser
import com.slotremind.app.services.AppConfiguration
import com.slotremind.app.services.AppLog
import com.slotremind.app.services.LoadState
import com.slotremind.app.services.SettingsStore
import com.slotremind.app.ui.IssueLine
import com.slotremind.app.ui.LocalDependencies
import com.slotremind.app.ui.LocalFormatters
import com.slotremind.app.ui.LocalStrings
import com.slotremind.app.ui.SectionFootnote
import com.slotremind.app.ui.SectionHeader
import com.slotremind.app.ui.theme.AppIcons
import java.time.ZoneId
import kotlinx.coroutines.launch

/** Which reminder a leads picker edits (docs/app-ios.md §4): the one before an evaluation, or before an open slot. */
enum class LeadsKind {
    EVALUATION,
    SLOT,
    ;

    /** The section a change of these leads is reported under. */
    val section: SettingsStore.Section
        get() = when (this) {
            EVALUATION -> SettingsStore.Section.EVALUATION_LEADS
            SLOT -> SettingsStore.Section.SLOT_LEADS
        }

    fun leads(settings: NotificationSettings): List<Int> = when (this) {
        EVALUATION -> settings.evaluationLeads
        SLOT -> settings.slotLeads
    }

    fun withLeads(settings: NotificationSettings, leads: List<Int>): NotificationSettings = when (this) {
        EVALUATION -> settings.copy(evaluationLeads = leads)
        SLOT -> settings.copy(slotLeads = leads)
    }
}

/** What a button of the Settings tab is doing, and how its last try ended (iOS `SettingsProgress`). */
data class SettingsProgress(
    val isBusy: Boolean = false,
    /** One line under the section: why the last try did not work. */
    val message: String? = null,
)

/**
 * The Settings tab (docs/app-ios.md §4, app-android.md §4): the notification settings, saved as they are changed
 * (`SettingsStore`), the language the server renders in, the two time zones, the way to the calendar feeds, the
 * account — who is logged in, log out, delete the account (on the shared demo account too: the server puts the
 * sample data back) — and the "About" section: the version, the server and the privacy policy and support pages
 * (`SupportLinks`). The settings are read when the tab is entered with nothing read; leaving it sends a change that
 * was still waiting for its half second.
 *
 * @param onOpenLeads opens the picker of one reminder's leads, a screen under the tab.
 * @param onOpenFeeds opens the calendar feeds, a screen under the tab.
 */
@Composable
fun SettingsScreen(onOpenLeads: (LeadsKind) -> Unit, onOpenFeeds: () -> Unit) {
    val dependencies = LocalDependencies.current
    val context = LocalContext.current
    val strings = LocalStrings.current
    val sessionState by dependencies.session.state.collectAsStateWithLifecycle()
    val settings by dependencies.settings.state.collectAsStateWithLifecycle()
    val user = sessionState.signedInUser ?: return
    var zoneSwitch by remember { mutableStateOf(SettingsProgress()) }
    var deletion by remember { mutableStateOf(SettingsProgress()) }
    var isConfirmingDeletion by rememberSaveable { mutableStateOf(false) }
    var isConfirmingZoneSwitch by rememberSaveable { mutableStateOf(false) }
    val deviceZoneId = ZoneId.systemDefault().id

    // Entered with nothing read yet: read (iOS `.task`).
    LaunchedEffect(Unit) {
        if (dependencies.settings.state.value.loadState == LoadState.Idle) dependencies.settings.load()
    }
    // Leaving the tab — for another tab, or a screen under this one — sends a change still waiting for the half second.
    DisposableEffect(Unit) {
        onDispose { dependencies.scope.launch { dependencies.settings.flush() } }
    }

    /** The time zone section's "Switch", once confirmed: the same path as the Week tab's banner (`TimeZoneSwitch`). */
    fun switchTimeZone() {
        dependencies.scope.launch {
            zoneSwitch = SettingsProgress(isBusy = true)
            val failure = TimeZoneSwitch.perform(deviceZoneId, dependencies.session, dependencies.agenda)
            zoneSwitch = SettingsProgress(message = failure?.let { WeekStatusText.timeZoneFailure(it, strings) })
        }
    }

    /** `deleteMe`, then the login screen; a failure is said under the account section and nothing changes. */
    fun deleteAccount() {
        dependencies.scope.launch {
            deletion = SettingsProgress(isBusy = true)
            val failure = dependencies.session.deleteAccount()
            deletion = SettingsProgress(message = failure?.message(strings))
        }
    }

    fun openUrl(url: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
        } catch (_: ActivityNotFoundException) {
            AppLog.info("settings", "no browser for a support link")
        }
    }

    SettingsContent(
        user = user,
        settings = settings.settings,
        loadState = settings.loadState,
        saveFailure = settings.saveFailure,
        deviceZoneId = deviceZoneId,
        zoneSwitch = zoneSwitch,
        deletion = deletion,
        version = stringResource(R.string.version_and_build, AppConfiguration.version, AppConfiguration.build),
        server = dependencies.apiBaseUrl,
        onChange = { section, change -> dependencies.settings.update(section, change) },
        onRetryLoad = { dependencies.scope.launch { dependencies.settings.load() } },
        onOpenLeads = onOpenLeads,
        onSwitchTimeZone = { isConfirmingZoneSwitch = true },
        onOpenFeeds = onOpenFeeds,
        onLogOut = { dependencies.scope.launch { dependencies.session.logOut() } },
        onDeleteAccount = { isConfirmingDeletion = true },
        onOpenUrl = { openUrl(it) },
    )
    if (isConfirmingZoneSwitch) {
        TimeZoneSwitchDialog(device = deviceZoneId, onSwitch = { switchTimeZone() }, onDismiss = { isConfirmingZoneSwitch = false })
    }
    if (isConfirmingDeletion) {
        AlertDialog(
            onDismissRequest = { isConfirmingDeletion = false },
            title = { Text(stringResource(R.string.delete_your_account)) },
            text = { Text(stringResource(R.string.your_notification_settings_timetables_ev)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        isConfirmingDeletion = false
                        deleteAccount()
                    },
                    modifier = Modifier.testTag("settings.deleteAccount.confirm"),
                ) {
                    Text(stringResource(R.string.delete_account), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { isConfirmingDeletion = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/**
 * The Settings tab as values (design.md §6): `SettingsScreen` fills it from the stores, previews pass each state.
 *
 * @param settings null until the notification settings are loaded: their sections then stand in for themselves.
 * @param deviceZoneId this device's zone, against the server's.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Suppress("LongParameterList")
@Composable
fun SettingsContent(
    user: User,
    settings: NotificationSettings?,
    loadState: LoadState,
    saveFailure: SettingsStore.SaveFailure?,
    deviceZoneId: String,
    version: String,
    server: String,
    modifier: Modifier = Modifier,
    zoneSwitch: SettingsProgress = SettingsProgress(),
    deletion: SettingsProgress = SettingsProgress(),
    onChange: (SettingsStore.Section, (NotificationSettings) -> NotificationSettings) -> Unit = { _, _ -> },
    onRetryLoad: () -> Unit = {},
    onOpenLeads: (LeadsKind) -> Unit = {},
    onSwitchTimeZone: () -> Unit = {},
    onOpenFeeds: () -> Unit = {},
    onLogOut: () -> Unit = {},
    onDeleteAccount: () -> Unit = {},
    onOpenUrl: (String) -> Unit = {},
) {
    Scaffold(
        modifier = modifier,
        topBar = { TopAppBar(title = { Text(stringResource(R.string.settings)) }) },
        // The tab bar's inset is the outer scaffold's.
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).testTag("settings.list"),
            contentPadding = PaddingValues(bottom = 16.dp),
        ) {
            if (settings != null) {
                notificationSettingsSections(
                    settings = settings,
                    saveFailure = saveFailure,
                    serverZoneId = user.timeZoneId,
                    deviceZoneId = deviceZoneId,
                    onChange = onChange,
                    onOpenLeads = onOpenLeads,
                )
            } else {
                loadingSection(loadState, onRetryLoad)
            }
            languageSection(user)
            timeZoneSection(user, deviceZoneId, zoneSwitch, onSwitchTimeZone)
            feedsSection(onOpenFeeds)
            accountSection(user, deletion, onLogOut, onDeleteAccount)
            aboutSection(version, server, onOpenUrl)
        }
    }
}

/** Where the notification sections go while they are not there: a spinner, or what went wrong and a retry. */
private fun LazyListScope.loadingSection(loadState: LoadState, onRetry: () -> Unit) {
    item(key = "notifications.header", contentType = "header") { SectionHeader(stringResource(R.string.notifications)) }
    when (loadState) {
        LoadState.Idle, LoadState.Loading, LoadState.Loaded -> item(key = "settings.loading", contentType = "loading") {
            Box(modifier = Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(modifier = Modifier.testTag("settings.loading"))
            }
        }
        is LoadState.Failed -> item(key = "settings.loadFailure", contentType = "failure") {
            val strings = LocalStrings.current
            ListItem(
                leadingContent = { Icon(failureIcon(loadState.failure), contentDescription = null) },
                headlineContent = { Text(loadState.failure.message(strings)) },
                trailingContent = { TextButton(onClick = onRetry) { Text(stringResource(R.string.try_again)) } },
                modifier = Modifier.testTag("settings.loadFailure"),
            )
        }
    }
}

/** The language the server writes notifications in (docs/app-ios.md §8): read-only, it follows the device's. */
private fun LazyListScope.languageSection(user: User) {
    item(key = "language", contentType = "row") {
        val locale = LocalFormatters.current.locale
        Column {
            Spacer(modifier = Modifier.height(16.dp))
            ListItem(
                headlineContent = { Text(stringResource(R.string.notification_language)) },
                trailingContent = {
                    Text(SettingsText.languageName(user.locale, locale), style = MaterialTheme.typography.bodyLarge)
                },
                modifier = Modifier.testTag("settings.language"),
            )
            SectionFootnote(stringResource(R.string.notification_language_footer))
        }
    }
}

/** The device's zone and the server's, and the switch to the device's when they differ (not on the demo account). */
private fun LazyListScope.timeZoneSection(user: User, deviceZoneId: String, progress: SettingsProgress, onSwitch: () -> Unit) {
    val differs = user.timeZoneId != deviceZoneId
    item(key = "timeZone.header", contentType = "header") { SectionHeader(stringResource(R.string.time_zone)) }
    item(key = "timeZone.device", contentType = "row") {
        ListItem(
            headlineContent = { Text(stringResource(R.string.this_device)) },
            trailingContent = { Text(deviceZoneId, style = MaterialTheme.typography.bodyLarge) },
            modifier = Modifier.testTag("settings.deviceZone"),
        )
    }
    item(key = "timeZone.server", contentType = "row") {
        ListItem(
            headlineContent = { Text(stringResource(R.string.server)) },
            trailingContent = { Text(user.timeZoneId, style = MaterialTheme.typography.bodyLarge) },
            modifier = Modifier.testTag("settings.serverZone"),
        )
    }
    if (differs && !user.isDemo) {
        item(key = "timeZone.switch", contentType = "button") {
            Row(modifier = Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onSwitch, enabled = !progress.isBusy, modifier = Modifier.testTag("settings.switchTimeZone")) {
                    Text(stringResource(R.string.switch_time_zone))
                }
                if (progress.isBusy) CircularProgressIndicator(modifier = Modifier.size(20.dp).clearAndSetSemantics {})
            }
        }
    }
    item(key = "timeZone.footer", contentType = "footer") {
        Column {
            if (differs) SectionFootnote(stringResource(R.string.your_timetable_and_notifications_follow))
            progress.message?.let { IssueLine(it, tag = "settings.issue") }
        }
    }
}

/** The way to the calendar feeds. */
private fun LazyListScope.feedsSection(onOpenFeeds: () -> Unit) {
    item(key = "feeds", contentType = "row") {
        Column {
            Spacer(modifier = Modifier.height(16.dp))
            ListItem(
                leadingContent = { Icon(AppIcons.feed, contentDescription = null) },
                headlineContent = { Text(stringResource(R.string.calendar_feeds)) },
                trailingContent = { Icon(AppIcons.disclosure, contentDescription = null) },
                modifier = Modifier
                    .clickable(role = Role.Button, onClick = onOpenFeeds)
                    .testTag("settings.feeds"),
            )
            SectionFootnote(stringResource(R.string.show_your_evaluations_and_open_slots_in))
        }
    }
}

/** Who is logged in, log out, delete the account — on the demo account too (docs/app-ios.md §12-10). */
private fun LazyListScope.accountSection(user: User, deletion: SettingsProgress, onLogOut: () -> Unit, onDeleteAccount: () -> Unit) {
    item(key = "account.header", contentType = "header") { SectionHeader(stringResource(R.string.account)) }
    item(key = "account.login", contentType = "row") {
        ListItem(
            headlineContent = { Text(stringResource(R.string.login)) },
            trailingContent = { Text(user.login, style = MaterialTheme.typography.bodyLarge) },
            modifier = Modifier.testTag("settings.login"),
        )
    }
    user.displayName?.let { name ->
        item(key = "account.name", contentType = "row") {
            ListItem(
                headlineContent = { Text(stringResource(R.string.name)) },
                trailingContent = { Text(name, style = MaterialTheme.typography.bodyLarge) },
            )
        }
    }
    SettingsText.campus(user)?.let { campus ->
        item(key = "account.campus", contentType = "row") {
            ListItem(
                headlineContent = { Text(stringResource(R.string.campus)) },
                trailingContent = { Text(campus, style = MaterialTheme.typography.bodyLarge) },
            )
        }
    }
    item(key = "account.buttons", contentType = "buttons") {
        Column(modifier = Modifier.padding(horizontal = 8.dp)) {
            TextButton(onClick = onLogOut, enabled = !deletion.isBusy, modifier = Modifier.testTag("settings.logOut")) {
                Text(stringResource(R.string.log_out))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onDeleteAccount, enabled = !deletion.isBusy, modifier = Modifier.testTag("settings.deleteAccount")) {
                    Text(
                        text = stringResource(R.string.delete_account),
                        color = if (deletion.isBusy) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                    )
                }
                if (deletion.isBusy) CircularProgressIndicator(modifier = Modifier.size(20.dp).clearAndSetSemantics {})
            }
        }
    }
    item(key = "account.footer", contentType = "footer") {
        Column {
            if (user.isDemo) SectionFootnote(stringResource(R.string.demo_account_for_app_store_review_nothin))
            deletion.message?.let { IssueLine(it, tag = "settings.issue") }
        }
    }
}

/** The version, the server, and the two pages the store listings point at too — opened in the browser. */
private fun LazyListScope.aboutSection(version: String, server: String, onOpenUrl: (String) -> Unit) {
    item(key = "about.header", contentType = "header") { SectionHeader(stringResource(R.string.about)) }
    item(key = "about.version", contentType = "row") {
        ListItem(
            headlineContent = { Text(stringResource(R.string.version)) },
            trailingContent = { Text(version, style = MaterialTheme.typography.bodyLarge) },
        )
    }
    item(key = "about.server", contentType = "row") {
        ListItem(
            headlineContent = { Text(stringResource(R.string.server)) },
            supportingContent = { SelectionContainer { Text(server) } },
        )
    }
    item(key = "about.privacy", contentType = "link") {
        LinkRow(stringResource(R.string.privacy_policy), onClick = { onOpenUrl(SupportLinks.privacyPolicy) }, tag = "settings.privacyPolicy")
    }
    item(key = "about.support", contentType = "link") {
        LinkRow(stringResource(R.string.support), onClick = { onOpenUrl(SupportLinks.support) }, tag = "settings.support")
    }
}

/** A row that leaves the app for a page in the browser (iOS's `Link` row). */
@Composable
private fun LinkRow(title: String, onClick: () -> Unit, tag: String) {
    ListItem(
        leadingContent = { Icon(AppIcons.openInBrowser, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        headlineContent = { Text(title, color = MaterialTheme.colorScheme.primary) },
        modifier = Modifier
            .clickable(role = Role.Button, onClick = onClick)
            .testTag(tag),
    )
}
