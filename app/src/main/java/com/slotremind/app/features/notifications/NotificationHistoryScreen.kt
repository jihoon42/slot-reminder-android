package com.slotremind.app.features.notifications

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.slotremind.app.R
import com.slotremind.app.features.detail.AgendaItemSaver
import com.slotremind.app.features.detail.ItemDetailSheet
import com.slotremind.app.features.home.ExamDetailSheet
import com.slotremind.app.features.home.ExamSaver
import com.slotremind.app.features.timetable.failureIcon
import com.slotremind.app.model.AgendaItem
import com.slotremind.app.model.ApiFailure
import com.slotremind.app.model.Exam
import com.slotremind.app.model.NotificationItem
import com.slotremind.app.model.PushRoute
import com.slotremind.app.services.LoadState
import com.slotremind.app.services.Router
import com.slotremind.app.ui.EmptyState
import com.slotremind.app.ui.LocalDependencies
import com.slotremind.app.ui.LocalFormatters
import com.slotremind.app.ui.LocalStrings
import com.slotremind.app.ui.rememberNow
import com.slotremind.app.ui.theme.AppIcons
import com.slotremind.app.ui.theme.SlotRemindTheme
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.launch

/**
 * The notification history (docs/app-ios.md §4, app-android.md §4), reached from the Week tab's bell: every
 * notification the server planned for the user, newest first, a section per day. The end of the list asks for the
 * next page; pulling down reads the first page again. A row about an evaluation opens its detail sheet — from the
 * agenda on hand, or from the server through `Router`; a slot reminder opens its window's sheet when the agenda on
 * hand still has that window and something of it can still be booked, and is a plain row otherwise; a row about an
 * exam (1.1) opens the exam's sheet. A row of a kind this app does not know is a plain row with the server's title
 * and body. A row's route is the one a push about it carries (`PushRoute`), resolved the same way (`Router.resolve`).
 */
@Composable
fun NotificationHistoryScreen(onBack: () -> Unit) {
    val dependencies = LocalDependencies.current
    val strings = LocalStrings.current
    val history by dependencies.notifications.state.collectAsStateWithLifecycle()
    val agenda by dependencies.agenda.state.collectAsStateWithLifecycle()
    // Which slot reminders still open something moves on with the minute, as does "Today".
    val now by rememberNow()
    val zone = remember(now) { ZoneId.systemDefault() }
    val sections = remember(history.items, zone) { NotificationSections.make(history.items, zone) }
    val agendaItems = remember(agenda.weeks) { agenda.allItems }
    val openable = remember(history.items, agendaItems, now, zone) { NotificationSections.openable(history.items, agendaItems, now, zone) }

    var selectedItem by rememberSaveable(stateSaver = AgendaItemSaver) { mutableStateOf<AgendaItem?>(null) }
    var selectedExam by rememberSaveable(stateSaver = ExamSaver) { mutableStateOf<Exam?>(null) }
    // The row whose evaluation or exam is being looked up.
    var lookingUp by remember { mutableStateOf<Long?>(null) }
    // Why the last lookup did not open anything; shown in a dialog.
    var lookupMessage by remember { mutableStateOf<String?>(null) }
    var isRefreshing by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (dependencies.notifications.state.value.loadState == LoadState.Idle) dependencies.notifications.load()
    }

    fun refresh() {
        dependencies.scope.launch {
            isRefreshing = true
            try {
                dependencies.notifications.load()
            } finally {
                isRefreshing = false
            }
        }
    }

    /**
     * A row about an evaluation: the evaluation from the agenda, or from the server around the notification's time.
     * A row about an exam: the exam from the Home tab's list, or from the server the same way. A slot reminder: what
     * remains of its window, from the agenda. The same path as a tapped push.
     */
    fun open(item: NotificationItem) {
        if (lookingUp != null) return
        val route = PushRoute.from(item) ?: return
        lookingUp = item.id
        dependencies.scope.launch {
            val resolution = dependencies.router.resolve(route, item.scheduledFor)
            lookingUp = null
            when (resolution) {
                is Router.Resolution.Item -> selectedItem = resolution.item
                is Router.Resolution.Exam -> selectedExam = resolution.exam
                Router.Resolution.NotFound -> lookupMessage = NotificationText.lookupMessage(ApiFailure.NotFound, strings, route)
                is Router.Resolution.Failed -> lookupMessage = NotificationText.lookupMessage(resolution.failure, strings, route)
                // A row is a button only while its window is on hand; the rest never come from a row.
                is Router.Resolution.Time, is Router.Resolution.Week, Router.Resolution.Login, Router.Resolution.WeekTab -> Unit
            }
        }
    }

    NotificationHistoryContent(
        sections = sections,
        loadState = history.loadState,
        now = now,
        zone = zone,
        isLoadingMore = history.isLoadingMore,
        hasMore = history.hasMore,
        loadMoreFailure = history.loadMoreFailure,
        openable = openable,
        lookingUp = lookingUp,
        isRefreshing = isRefreshing,
        onBack = onBack,
        onRefresh = { refresh() },
        onRetry = { dependencies.scope.launch { dependencies.notifications.load() } },
        onLoadMore = { dependencies.scope.launch { dependencies.notifications.loadMore() } },
        onSelect = { open(it) },
    )
    selectedItem?.let { item ->
        ItemDetailSheet(item = item, zone = zone, onDismiss = { selectedItem = null })
    }
    selectedExam?.let { exam ->
        ExamDetailSheet(exam = exam, zone = zone, onDismiss = { selectedExam = null })
    }
    lookupMessage?.let { message ->
        AlertDialog(
            onDismissRequest = { lookupMessage = null },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = { lookupMessage = null }, modifier = Modifier.testTag("notifications.lookup.ok")) {
                    Text(stringResource(android.R.string.ok))
                }
            },
            modifier = Modifier.testTag("notifications.lookup"),
        )
    }
}

/**
 * The history as values (design.md §6): the day sections, the end of the list asking for more, and what stands in
 * for the rows while there are none.
 *
 * @param openable the rows that are buttons: they open an evaluation, an exam or a slot window.
 * @param lookingUp the row whose evaluation or exam is being looked up: it shows a spinner.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Suppress("LongParameterList")
@Composable
fun NotificationHistoryContent(
    sections: List<NotificationSection>,
    loadState: LoadState,
    now: Instant,
    zone: ZoneId,
    modifier: Modifier = Modifier,
    isLoadingMore: Boolean = false,
    hasMore: Boolean = false,
    loadMoreFailure: ApiFailure? = null,
    openable: Set<Long> = emptySet(),
    lookingUp: Long? = null,
    isRefreshing: Boolean = false,
    onBack: () -> Unit = {},
    onRefresh: () -> Unit = {},
    onRetry: () -> Unit = {},
    onLoadMore: () -> Unit = {},
    onSelect: (NotificationItem) -> Unit = {},
) {
    val strings = LocalStrings.current
    val formatters = LocalFormatters.current
    val lastItemId = sections.lastOrNull()?.items?.lastOrNull()?.id
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.notifications), modifier = Modifier.semantics { heading() }) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("notifications.back")) {
                        Icon(AppIcons.back, contentDescription = stringResource(R.string.back))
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
                modifier = Modifier.fillMaxSize().testTag("notifications.list"),
                contentPadding = PaddingValues(bottom = 16.dp),
            ) {
                // A reload that failed leaves the rows it could not replace, and says so above them.
                if (loadState is LoadState.Failed && sections.isNotEmpty()) {
                    item(key = "failure", contentType = "failure") {
                        ListItem(
                            leadingContent = { Icon(failureIcon(loadState.failure), contentDescription = null) },
                            headlineContent = { Text(loadState.failure.message(strings)) },
                            trailingContent = { TextButton(onClick = onRetry) { Text(stringResource(R.string.try_again)) } },
                            modifier = Modifier.testTag("notifications.failure"),
                        )
                    }
                }
                for (section in sections) {
                    stickyHeader(key = "day:${section.day.epochSecond}", contentType = "day") {
                        DayHeader(NotificationText.dayHeader(section.day, now, zone, strings, formatters))
                    }
                    items(section.items, key = { it.id }, contentType = { "row" }) { item ->
                        NotificationRow(
                            item = item,
                            time = NotificationText.time(item.scheduledFor, zone, formatters),
                            isLookingUp = lookingUp == item.id,
                            onClick = if (item.id in openable) ({ onSelect(item) }) else null,
                        )
                        // The last row is on screen: ask for the next page (iOS `onAppear`).
                        if (item.id == lastItemId) {
                            LaunchedEffect(item.id, hasMore, isLoadingMore) {
                                if (hasMore && !isLoadingMore) onLoadMore()
                            }
                        }
                    }
                }
                if (isLoadingMore) {
                    item(key = "loadingMore", contentType = "loading") {
                        Box(modifier = Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(modifier = Modifier.testTag("notifications.loadingMore"))
                        }
                    }
                } else if (loadMoreFailure != null) {
                    item(key = "loadMoreFailure", contentType = "failure") {
                        ListItem(
                            leadingContent = { Icon(failureIcon(loadMoreFailure), contentDescription = null) },
                            headlineContent = { Text(loadMoreFailure.message(strings)) },
                            trailingContent = { TextButton(onClick = onLoadMore) { Text(stringResource(R.string.try_again)) } },
                            modifier = Modifier.testTag("notifications.loadMoreFailure"),
                        )
                    }
                }
            }
            if (sections.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    when (loadState) {
                        LoadState.Idle, LoadState.Loading -> CircularProgressIndicator(modifier = Modifier.testTag("notifications.loading"))
                        is LoadState.Failed -> EmptyState(
                            icon = failureIcon(loadState.failure),
                            title = stringResource(R.string.could_not_load_your_notifications),
                            description = loadState.failure.message(strings),
                            actionLabel = stringResource(R.string.try_again),
                            onAction = onRetry,
                        )
                        LoadState.Loaded -> EmptyState(
                            icon = AppIcons.historyEmpty,
                            title = stringResource(R.string.no_notifications_yet),
                            description = stringResource(R.string.reminders_and_changes_to_your_evaluation),
                            modifier = Modifier.testTag("notifications.empty"),
                        )
                    }
                }
            }
        }
    }
}

/** A day of the list: "Today", "Yesterday", else the weekday and date; drawn on the screen's background as it sticks. */
@Composable
private fun DayHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .semantics { heading() },
    )
}

/**
 * Kind icon (design.md §4.4; a conflict and a slot open during an exam in the conflict colour, the rest secondary),
 * title in `bodyLarge` with the time at the end of its line, the body in `bodyMedium` on two lines, and a word for
 * a status other than sent — failed in the error colour (app-android.md §3.5).
 *
 * @param onClick null for a plain row.
 */
@Composable
private fun NotificationRow(item: NotificationItem, time: String, isLookingUp: Boolean, onClick: (() -> Unit)?) {
    val strings = LocalStrings.current
    val status = NotificationText.statusName(item.status, strings)
    val tint = if (NotificationText.isWarning(item.kind)) SlotRemindTheme.tokens.conflictBadge else MaterialTheme.colorScheme.onSurfaceVariant
    ListItem(
        leadingContent = { Icon(AppIcons.notification(item.kind), contentDescription = null, tint = tint) },
        headlineContent = {
            Row(verticalAlignment = Alignment.Top) {
                Text(item.title, modifier = Modifier.weight(1f))
                Spacer(modifier = Modifier.width(8.dp))
                Text(text = time, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        supportingContent = {
            Column {
                Text(item.body, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (status != null) {
                    Text(
                        text = status,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (item.status == NotificationItem.Status.FAILED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        trailingContent = if (isLookingUp) {
            { CircularProgressIndicator(modifier = Modifier.size(24.dp)) }
        } else {
            null
        },
        modifier = Modifier
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .testTag("notification.row.${item.id}"),
    )
}
