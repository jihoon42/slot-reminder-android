package com.slotremind.app.features.feeds

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipDescription
import android.content.Intent
import android.os.Build
import android.os.PersistableBundle
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.slotremind.app.R
import com.slotremind.app.api.ApiResult
import com.slotremind.app.model.ApiFailure
import com.slotremind.app.model.FeedCreated
import com.slotremind.app.model.FeedInput
import com.slotremind.app.services.AppLog
import com.slotremind.app.ui.DialogWindowAppearance
import com.slotremind.app.ui.IssueLine
import com.slotremind.app.ui.LocalDependencies
import com.slotremind.app.ui.LocalStrings
import com.slotremind.app.ui.SectionFootnote
import com.slotremind.app.ui.SectionHeader
import com.slotremind.app.ui.SwitchRow
import com.slotremind.app.ui.jsonSaver
import com.slotremind.app.ui.theme.AppIcons
import kotlinx.coroutines.launch

/**
 * The sheet that makes a feed (docs/app-ios.md §4, app-android.md §3.2, §4): a full-screen dialog over the feeds.
 * Four switches for what it carries — evaluations and open slots to begin with — then "Create", and the sheet
 * becomes the one place the feed's URL is ever shown: copy it, or open it in the browser; a note says how a
 * calendar app subscribes to it, since no Android app takes a `webcal` link (§12-4). Closing asks once more, as the
 * URL cannot be seen again. The URL survives a process death with the sheet (saved state), not longer.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeedCreateSheet(onClose: () -> Unit) {
    val dependencies = LocalDependencies.current
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val copiedText = stringResource(R.string.copied)
    val clipLabel = stringResource(R.string.feed_url)

    var input by rememberSaveable(stateSaver = jsonSaver<FeedInput?>()) { mutableStateOf<FeedInput?>(FeedInput()) }
    val draft = input ?: FeedInput()
    var isBusy by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<ApiFailure?>(null) }
    // The feed once the server has made it: the URL screen is up.
    var created by rememberSaveable(stateSaver = jsonSaver<FeedCreated?>()) { mutableStateOf<FeedCreated?>(null) }
    var isConfirmingClose by rememberSaveable { mutableStateOf(false) }

    fun create() {
        isBusy = true
        failure = null
        dependencies.scope.launch {
            val result = dependencies.feeds.create(draft)
            isBusy = false
            when (result) {
                is ApiResult.Success -> created = result.value
                is ApiResult.Failure -> failure = result.failure
            }
        }
    }

    /**
     * The URL to the clipboard, marked sensitive so that Android 13+ does not preview it in its copy confirmation.
     * That confirmation is the system's there; before 13 the app says it (app-android.md §3.2).
     */
    fun copy() {
        val url = created?.url ?: return
        scope.launch {
            val clip = ClipData.newPlainText(clipLabel, url)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
            }
            clipboard.setClipEntry(ClipEntry(clip))
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) snackbar.showSnackbar(copiedText)
        }
    }

    fun open() {
        val url = created?.url ?: return
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
        } catch (_: ActivityNotFoundException) {
            AppLog.info("feeds", "no browser for the feed URL")
        }
    }

    /** The close button and back: nothing while the server is working, the question once the URL is up. */
    fun close() {
        when {
            isBusy -> Unit
            created != null -> isConfirmingClose = true
            else -> onClose()
        }
    }

    DialogWindowAppearance()
    // Back closes the untouched form by itself; it is taken over only to wait or to ask (a lambda, not `::close`).
    BackHandler(enabled = isBusy || created != null, onBack = { close() })
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            val made = created
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(if (made == null) R.string.create_feed else R.string.feed_url),
                        modifier = Modifier.semantics { heading() },
                    )
                },
                navigationIcon = {
                    if (made == null) {
                        IconButton(onClick = { close() }, enabled = !isBusy, modifier = Modifier.testTag("feed.close")) {
                            Icon(AppIcons.close, contentDescription = stringResource(R.string.cancel))
                        }
                    }
                },
                actions = {
                    when {
                        made != null -> TextButton(onClick = { close() }, modifier = Modifier.testTag("feed.url.done")) {
                            Text(stringResource(R.string.done))
                        }
                        isBusy -> CircularProgressIndicator(modifier = Modifier.padding(horizontal = 16.dp).size(24.dp))
                        else -> TextButton(onClick = { create() }, enabled = draft.includesSomething, modifier = Modifier.testTag("feed.create")) {
                            Text(stringResource(R.string.create))
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp),
        ) {
            val made = created
            if (made == null) {
                FeedCreateForm(input = draft, onChange = { input = it }, failure = failure, enabled = !isBusy)
            } else {
                FeedUrlContent(created = made, onCopy = { copy() }, onOpen = { open() })
            }
        }
    }
    if (isConfirmingClose) {
        AlertDialog(
            onDismissRequest = { isConfirmingClose = false },
            title = { Text(stringResource(R.string.close_without_the_url)) },
            text = { Text(stringResource(R.string.you_will_not_see_this_url_again_you_can)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        isConfirmingClose = false
                        onClose()
                    },
                    modifier = Modifier.testTag("feed.url.close"),
                ) {
                    Text(stringResource(R.string.close), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { isConfirmingClose = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** The four switches, and the line that says why the server refused (design.md §6). */
@Composable
fun ColumnScope.FeedCreateForm(input: FeedInput, onChange: (FeedInput) -> Unit, failure: ApiFailure? = null, enabled: Boolean = true) {
    val strings = LocalStrings.current
    SectionHeader(stringResource(R.string.include))
    SwitchRow(
        title = stringResource(R.string.evaluations),
        checked = input.includeEvaluations,
        onCheckedChange = { onChange(input.copy(includeEvaluations = it)) },
        enabled = enabled,
        tag = "feed.includeEvaluations",
    )
    SwitchRow(
        title = stringResource(R.string.open_slots),
        checked = input.includeSlots,
        onCheckedChange = { onChange(input.copy(includeSlots = it)) },
        enabled = enabled,
        tag = "feed.includeSlots",
    )
    SwitchRow(
        title = stringResource(R.string.weekly_events),
        checked = input.includeTimetable,
        onCheckedChange = { onChange(input.copy(includeTimetable = it)) },
        enabled = enabled,
        tag = "feed.includeTimetable",
    )
    SwitchRow(
        title = stringResource(R.string.events),
        checked = input.includePersonal,
        onCheckedChange = { onChange(input.copy(includePersonal = it)) },
        enabled = enabled,
        tag = "feed.includePersonal",
    )
    SectionFootnote(stringResource(R.string.open_slots_appear_as_free_time_not_as_ap))
    failure?.let { IssueLine(FeedText.creationFailure(it, strings), tag = "feed.issue") }
}

/** The URL, shown once, with the two things to do with it and how a calendar app takes it (design.md §6). */
@Composable
fun ColumnScope.FeedUrlContent(created: FeedCreated, onCopy: () -> Unit = {}, onOpen: () -> Unit = {}) {
    SectionHeader(stringResource(R.string.feed_url))
    SelectionContainer {
        Text(
            text = created.url,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).testTag("feed.url"),
        )
    }
    SectionFootnote(stringResource(R.string.shown_only_once_the_server_keeps_no_copy))
    ListItem(
        leadingContent = { Icon(AppIcons.copy, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        headlineContent = { Text(stringResource(R.string.copy_url), color = MaterialTheme.colorScheme.primary) },
        modifier = Modifier
            .padding(top = 16.dp)
            .clickable(role = Role.Button, onClick = onCopy)
            .testTag("feed.url.copy"),
    )
    ListItem(
        leadingContent = { Icon(AppIcons.openInBrowser, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        headlineContent = { Text(stringResource(R.string.open_in_browser), color = MaterialTheme.colorScheme.primary) },
        modifier = Modifier
            .clickable(role = Role.Button, onClick = onOpen)
            .testTag("feed.url.open"),
    )
    SectionFootnote(stringResource(R.string.add_the_feed_url_in_your_calendar_app))
}
