package com.slotremind.app.features.feeds

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberSwipeToDismissBoxState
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.slotremind.app.R
import com.slotremind.app.features.timetable.failureIcon
import com.slotremind.app.model.ApiFailure
import com.slotremind.app.model.Feed
import com.slotremind.app.services.LoadState
import com.slotremind.app.ui.EmptyState
import com.slotremind.app.ui.LocalDependencies
import com.slotremind.app.ui.LocalFormatters
import com.slotremind.app.ui.LocalStrings
import com.slotremind.app.ui.SectionFootnote
import com.slotremind.app.ui.jsonSaver
import com.slotremind.app.ui.rememberNow
import com.slotremind.app.ui.theme.AppIcons
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.launch

/**
 * The calendar feeds (docs/app-ios.md §4, app-android.md §4), reached from Settings: the active feeds as a list,
 * one row each, read from the server when the screen is entered and when it is pulled down. "+" makes a feed and
 * shows its URL the one time it exists (`FeedCreateSheet`); a row leads to the feed's details, and a swipe revokes
 * it after a confirmation.
 *
 * @param onCreate opens the sheet that makes a feed.
 * @param onOpenFeed opens one feed's screen.
 */
@Composable
fun FeedsScreen(onBack: () -> Unit, onCreate: () -> Unit, onOpenFeed: (Long) -> Unit) {
    val dependencies = LocalDependencies.current
    val state by dependencies.feeds.state.collectAsStateWithLifecycle()
    // "Last read 5 minutes ago" moves on every minute.
    val now by rememberNow()
    val zone = remember(now) { ZoneId.systemDefault() }
    var isRefreshing by remember { mutableStateOf(false) }
    // The feed a swipe asked to revoke: its confirmation is up.
    var revoking by rememberSaveable(stateSaver = jsonSaver<Feed?>()) { mutableStateOf<Feed?>(null) }
    var revokeFailure by remember { mutableStateOf<ApiFailure?>(null) }

    LaunchedEffect(Unit) {
        if (dependencies.feeds.state.value.loadState == LoadState.Idle) dependencies.feeds.load()
    }

    fun refresh() {
        dependencies.scope.launch {
            isRefreshing = true
            try {
                dependencies.feeds.load()
            } finally {
                isRefreshing = false
            }
        }
    }

    fun revoke(feed: Feed) {
        dependencies.scope.launch { revokeFailure = dependencies.feeds.revoke(feed.id) }
    }

    FeedsContent(
        feeds = state.feeds,
        loadState = state.loadState,
        now = now,
        zone = zone,
        isRefreshing = isRefreshing,
        revokeFailure = revokeFailure,
        revoking = revoking,
        onBack = onBack,
        onRefresh = { refresh() },
        onCreate = onCreate,
        onRetry = { dependencies.scope.launch { dependencies.feeds.load() } },
        onRevoke = { revoking = it },
        onSelect = { onOpenFeed(it.id) },
    )
    revoking?.let { feed ->
        RevokeFeedDialog(
            onRevoke = {
                revoking = null
                revoke(feed)
            },
            onDismiss = { revoking = null },
        )
    }
}

/**
 * The feeds screen as values (design.md §6): the rows, or what stands in for them — a spinner for the first load,
 * what went wrong with a way to try again, or one line and a button when there are none.
 *
 * @param now the current time, for "last read 5 minutes ago".
 * @param revoking the feed whose revoke confirmation is up: its row stays swiped away.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Suppress("LongParameterList")
@Composable
fun FeedsContent(
    feeds: List<Feed>,
    loadState: LoadState,
    now: Instant,
    zone: ZoneId,
    modifier: Modifier = Modifier,
    isRefreshing: Boolean = false,
    revokeFailure: ApiFailure? = null,
    revoking: Feed? = null,
    onBack: () -> Unit = {},
    onRefresh: () -> Unit = {},
    onCreate: () -> Unit = {},
    onRetry: () -> Unit = {},
    onRevoke: (Feed) -> Unit = {},
    onSelect: (Feed) -> Unit = {},
) {
    val strings = LocalStrings.current
    val formatters = LocalFormatters.current
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.calendar_feeds), modifier = Modifier.semantics { heading() }) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("feeds.back")) {
                        Icon(AppIcons.back, contentDescription = stringResource(R.string.back))
                    }
                },
                actions = {
                    IconButton(onClick = onCreate, modifier = Modifier.testTag("feeds.create")) {
                        Icon(AppIcons.add, contentDescription = stringResource(R.string.create_feed))
                    }
                },
            )
        },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().testTag("feeds.list"),
                contentPadding = PaddingValues(bottom = 16.dp),
            ) {
                // A reload that failed leaves the feeds it could not replace, and says so above them.
                if (loadState is LoadState.Failed && feeds.isNotEmpty()) {
                    item(key = "failure", contentType = "failure") {
                        ListItem(
                            leadingContent = { Icon(failureIcon(loadState.failure), contentDescription = null) },
                            headlineContent = { Text(loadState.failure.message(strings)) },
                            trailingContent = { TextButton(onClick = onRetry) { Text(stringResource(R.string.try_again)) } },
                            modifier = Modifier.testTag("feeds.failure"),
                        )
                    }
                }
                if (revokeFailure != null) {
                    item(key = "revokeFailure", contentType = "failure") {
                        ListItem(
                            leadingContent = { Icon(failureIcon(revokeFailure), contentDescription = null) },
                            headlineContent = { Text(revokeFailure.message(strings)) },
                            modifier = Modifier.testTag("feeds.revokeFailure"),
                        )
                    }
                }
                items(feeds, key = { it.id }, contentType = { "feed" }) { feed ->
                    FeedRow(
                        title = FeedText.includes(feed, strings, formatters),
                        subtitle = stringResource(
                            R.string.two_apart,
                            FeedText.created(feed.createdAt, zone, strings, formatters),
                            FeedText.lastFetched(feed.lastFetchedAt, now, strings, formatters),
                        ),
                        isRevoking = revoking?.id == feed.id,
                        onClick = { onSelect(feed) },
                        onRevoke = { onRevoke(feed) },
                        modifier = Modifier.testTag("feed.row.${feed.id}"),
                    )
                }
                if (feeds.isNotEmpty()) {
                    item(key = "footer", contentType = "footer") {
                        SectionFootnote(stringResource(R.string.a_calendar_app_reads_a_feed_on_its_own_s), modifier = Modifier.padding(vertical = 8.dp))
                    }
                }
            }
            if (feeds.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    when (loadState) {
                        LoadState.Idle, LoadState.Loading -> CircularProgressIndicator(modifier = Modifier.testTag("feeds.loading"))
                        is LoadState.Failed -> EmptyState(
                            icon = failureIcon(loadState.failure),
                            title = stringResource(R.string.could_not_load_your_feeds),
                            description = loadState.failure.message(strings),
                            actionLabel = stringResource(R.string.try_again),
                            onAction = onRetry,
                        )
                        LoadState.Loaded -> EmptyState(
                            icon = AppIcons.feed,
                            title = stringResource(R.string.no_calendar_feeds),
                            description = stringResource(R.string.a_feed_puts_your_evaluations_and_open_sl),
                            actionLabel = stringResource(R.string.create_feed),
                            actionTag = "feeds.createFirst",
                            onAction = onCreate,
                            modifier = Modifier.testTag("feeds.empty"),
                        )
                    }
                }
            }
        }
    }
}

/**
 * What a feed includes in `bodyLarge`, when it was made and last read in `bodyMedium` (app-android.md §3.5). The row
 * opens the feed; a swipe from the end asks to revoke it (§3.2) — the row stays swiped away while the confirmation
 * is up and slides back when the answer is no.
 *
 * @param isRevoking the confirmation is up for this feed.
 */
@Composable
private fun FeedRow(
    title: String,
    subtitle: String,
    isRevoking: Boolean,
    onClick: () -> Unit,
    onRevoke: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val swipe = rememberSwipeToDismissBoxState()
    // The question was answered without a revoke: the row comes back.
    LaunchedEffect(isRevoking) {
        if (!isRevoking && swipe.currentValue != SwipeToDismissBoxValue.Settled) swipe.reset()
    }
    SwipeToDismissBox(
        state = swipe,
        enableDismissFromStartToEnd = false,
        onDismiss = { value -> if (value == SwipeToDismissBoxValue.EndToStart) onRevoke() },
        backgroundContent = {
            Box(
                modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.errorContainer).padding(horizontal = 16.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Icon(AppIcons.revoke, contentDescription = stringResource(R.string.revoke_feed), tint = MaterialTheme.colorScheme.onErrorContainer)
            }
        },
        modifier = modifier,
    ) {
        ListItem(
            headlineContent = { Text(title) },
            supportingContent = { Text(subtitle) },
            modifier = Modifier.clickable(role = Role.Button, onClick = onClick),
        )
    }
}

/** "Revoke this feed?": what revoking does, and the button that does it. The list's swipe and the detail's button both ask. */
@Composable
fun RevokeFeedDialog(onRevoke: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.revoke_this_feed)) },
        text = { Text(stringResource(R.string.calendars_subscribed_to_this_feed_will_n)) },
        confirmButton = {
            TextButton(onClick = onRevoke, modifier = Modifier.testTag("feed.revoke.confirm")) {
                Text(stringResource(R.string.revoke_feed), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
