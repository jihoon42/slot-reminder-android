package com.slotremind.app.features.feeds

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.slotremind.app.R
import com.slotremind.app.features.timetable.failureIcon
import com.slotremind.app.model.ApiFailure
import com.slotremind.app.model.Feed
import com.slotremind.app.services.LoadState
import com.slotremind.app.text.Skeletons
import com.slotremind.app.ui.EmptyState
import com.slotremind.app.ui.FormDeleteButton
import com.slotremind.app.ui.IssueLine
import com.slotremind.app.ui.LocalDependencies
import com.slotremind.app.ui.LocalFormatters
import com.slotremind.app.ui.LocalStrings
import com.slotremind.app.ui.SectionFootnote
import com.slotremind.app.ui.SectionHeader
import com.slotremind.app.ui.rememberNow
import com.slotremind.app.ui.theme.AppIcons
import com.slotremind.app.ui.theme.SlotRemindTheme
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.launch

/**
 * One feed (docs/app-ios.md §4, app-android.md §4): when it was made and last read, what it carries, and the button
 * that revokes it — after a confirmation. The URL is not here; it was shown once when the feed was made. A feed that
 * is gone — revoked here, or found gone by a reload — takes its screen with it. After a process death the list is
 * not there yet: the screen reads it and says so when it cannot.
 *
 * @param onGone the feed is no longer on the server: this screen leaves.
 */
@Composable
fun FeedDetailScreen(feedId: Long, onBack: () -> Unit, onGone: () -> Unit) {
    val dependencies = LocalDependencies.current
    val state by dependencies.feeds.state.collectAsStateWithLifecycle()
    val feed = state.feed(feedId)
    val now by rememberNow()
    val zone = remember(now) { ZoneId.systemDefault() }
    var isConfirmingRevoke by rememberSaveable { mutableStateOf(false) }
    var isBusy by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<ApiFailure?>(null) }

    LaunchedEffect(Unit) {
        if (dependencies.feeds.state.value.loadState == LoadState.Idle) dependencies.feeds.load()
    }
    val isGone = feed == null && state.loadState == LoadState.Loaded
    LaunchedEffect(isGone) {
        if (isGone) onGone()
    }

    fun revoke() {
        isBusy = true
        failure = null
        dependencies.scope.launch {
            failure = dependencies.feeds.revoke(feedId)
            isBusy = false
        }
    }

    FeedDetailContent(
        feed = feed,
        loadState = state.loadState,
        now = now,
        zone = zone,
        isBusy = isBusy,
        failure = failure,
        onBack = onBack,
        onRetry = { dependencies.scope.launch { dependencies.feeds.load() } },
        onRevoke = { isConfirmingRevoke = true },
    )
    if (isConfirmingRevoke) {
        RevokeFeedDialog(
            onRevoke = {
                isConfirmingRevoke = false
                revoke()
            },
            onDismiss = { isConfirmingRevoke = false },
        )
    }
}

/**
 * The feed's screen as values (design.md §6): its rows, or what stands in for them while the feed is not on hand.
 *
 * @param feed null while the list is not loaded (a spinner), or once the feed is gone (the screen is on its way out).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Suppress("LongParameterList")
@Composable
fun FeedDetailContent(
    feed: Feed?,
    loadState: LoadState,
    now: Instant,
    zone: ZoneId,
    modifier: Modifier = Modifier,
    isBusy: Boolean = false,
    failure: ApiFailure? = null,
    onBack: () -> Unit = {},
    onRetry: () -> Unit = {},
    onRevoke: () -> Unit = {},
) {
    val strings = LocalStrings.current
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.feed), modifier = Modifier.semantics { heading() }) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("feed.back")) {
                        Icon(AppIcons.back, contentDescription = stringResource(R.string.back))
                    }
                },
            )
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
            when {
                feed != null -> FeedRows(feed, now, zone, isBusy, failure, onRevoke)
                loadState is LoadState.Failed -> EmptyState(
                    icon = failureIcon(loadState.failure),
                    title = stringResource(R.string.could_not_load_your_feeds),
                    description = loadState.failure.message(strings),
                    actionLabel = stringResource(R.string.try_again),
                    onAction = onRetry,
                )
                // Revoked — here or elsewhere — a moment before this screen goes.
                loadState == LoadState.Loaded -> EmptyState(title = ApiFailure.NotFound.message(strings))
                else -> CircularProgressIndicator(modifier = Modifier.testTag("feed.loading"))
            }
        }
    }
}

@Composable
private fun FeedRows(feed: Feed, now: Instant, zone: ZoneId, isBusy: Boolean, failure: ApiFailure?, onRevoke: () -> Unit) {
    val strings = LocalStrings.current
    val formatters = LocalFormatters.current
    val accent = SlotRemindTheme.tokens.accent
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 16.dp)
            .testTag("feed.detail"),
    ) {
        ListItem(
            headlineContent = { Text(stringResource(R.string.created)) },
            trailingContent = {
                Text(formatters.date(Skeletons.YEAR_MONTH_DAY, feed.createdAt, zone), style = MaterialTheme.typography.bodyLarge)
            },
        )
        ListItem(
            headlineContent = { Text(stringResource(R.string.last_read)) },
            trailingContent = {
                Text(FeedText.lastFetched(feed.lastFetchedAt, now, strings, formatters), style = MaterialTheme.typography.bodyLarge)
            },
        )
        SectionHeader(stringResource(R.string.include))
        for (source in FeedText.Source.entries) {
            val isIncluded = source.isIncluded(feed)
            ListItem(
                headlineContent = {
                    Text(
                        text = source.name(strings),
                        color = if (isIncluded) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                trailingContent = if (isIncluded) {
                    { Icon(AppIcons.selected, contentDescription = null, tint = accent) }
                } else {
                    null
                },
                modifier = Modifier.semantics(mergeDescendants = true) { selected = isIncluded },
            )
        }
        Row(modifier = Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            FormDeleteButton(label = stringResource(R.string.revoke_feed), onClick = onRevoke, enabled = !isBusy, tag = "feed.revoke")
            if (isBusy) CircularProgressIndicator(modifier = Modifier.size(20.dp).clearAndSetSemantics {})
        }
        SectionFootnote(stringResource(R.string.the_url_stops_working_at_once_a_feed_can))
        failure?.let { IssueLine(it.message(strings), tag = "feed.issue") }
    }
}
