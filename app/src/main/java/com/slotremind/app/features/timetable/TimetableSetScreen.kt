package com.slotremind.app.features.timetable

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.slotremind.app.R
import com.slotremind.app.model.ApiFailure
import com.slotremind.app.model.Timetable
import com.slotremind.app.model.TimetableItem
import com.slotremind.app.services.LoadState
import com.slotremind.app.ui.EmptyState
import com.slotremind.app.ui.LocalDependencies
import com.slotremind.app.ui.LocalEditors
import com.slotremind.app.ui.LocalFormatters
import com.slotremind.app.ui.LocalStrings
import com.slotremind.app.ui.SectionHeader
import com.slotremind.app.ui.theme.AppIcons
import com.slotremind.app.ui.theme.SlotRemindTheme
import com.slotremind.app.ui.theme.classColor
import kotlinx.coroutines.launch

/**
 * One timetable set (docs/app-ios.md §4, app-android.md §4): its classes, in the order of their first cell of the
 * week, under the set's period. A class opens its editor; the bar adds a class and opens the set's own editor —
 * name, period, delete. Pull down to read the sets again.
 *
 * A set that is gone — deleted here, or found deleted by a reload — takes its screen with it. After a process
 * death the list is not there yet: the screen waits for it (the tab reads it), and says so when it cannot be read.
 *
 * @param onGone the set is no longer on the server: this screen leaves, with whatever is open over it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimetableSetScreen(timetableId: Long, onBack: () -> Unit, onGone: () -> Unit) {
    val dependencies = LocalDependencies.current
    val editors = LocalEditors.current
    val strings = LocalStrings.current
    val state by dependencies.timetables.state.collectAsStateWithLifecycle()
    val timetable = state.set(timetableId)
    var isRefreshing by remember { mutableStateOf(false) }

    val isGone = timetable == null && state.loadState == LoadState.Loaded
    LaunchedEffect(isGone) {
        if (isGone) onGone()
    }

    fun reload() {
        dependencies.scope.launch { dependencies.timetables.load() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = timetable?.name ?: "",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.semantics { heading() },
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("timetable.set.back")) {
                        Icon(AppIcons.back, contentDescription = stringResource(R.string.back))
                    }
                },
                actions = {
                    if (timetable != null) {
                        IconButton(onClick = { editors.timetableDetails(timetableId) }, modifier = Modifier.testTag("timetable.set.details")) {
                            Icon(AppIcons.info, contentDescription = stringResource(R.string.timetable_details))
                        }
                        IconButton(onClick = { editors.newWeeklyEvent(timetableId) }, modifier = Modifier.testTag("timetable.set.add")) {
                            Icon(AppIcons.add, contentDescription = stringResource(R.string.add_weekly_event))
                        }
                    }
                },
            )
        },
        // The tab bar's inset is the outer scaffold's.
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
            val loadState = state.loadState
            when {
                timetable != null -> PullToRefreshBox(
                    isRefreshing = isRefreshing,
                    onRefresh = {
                        dependencies.scope.launch {
                            isRefreshing = true
                            try {
                                dependencies.timetables.load()
                            } finally {
                                isRefreshing = false
                            }
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                ) {
                    TimetableSetContent(
                        timetable = timetable,
                        onAdd = { editors.newWeeklyEvent(timetableId) },
                        onSelect = { editors.editWeeklyEvent(timetableId, it.id) },
                    )
                }
                loadState is LoadState.Failed -> EmptyState(
                    icon = failureIcon(loadState.failure),
                    title = stringResource(R.string.could_not_load_your_timetables),
                    description = loadState.failure.message(strings),
                    actionLabel = stringResource(R.string.try_again),
                    onAction = { reload() },
                )
                // Deleted — here or elsewhere — a moment before this screen goes.
                loadState == LoadState.Loaded -> EmptyState(title = ApiFailure.NotFound.message(strings))
                else -> CircularProgressIndicator()
            }
        }
    }
}

/** A set's screen under its bar, as values (design.md §6). */
@Composable
fun TimetableSetContent(
    timetable: Timetable,
    modifier: Modifier = Modifier,
    onAdd: () -> Unit = {},
    onSelect: (TimetableItem) -> Unit = {},
) {
    val formatters = LocalFormatters.current
    val items = remember(timetable.items) { TimetableSections.sortedItems(timetable.items) }
    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("timetable.items"),
            contentPadding = PaddingValues(bottom = 16.dp),
        ) {
            item(key = "period", contentType = "header") {
                SectionHeader(TimetableText.period(timetable.validFrom, timetable.validTo, formatters))
            }
            items(items, key = { it.id }, contentType = { "item" }) { item ->
                TimetableItemRow(
                    item = item,
                    modifier = Modifier
                        .clickable(role = Role.Button) { onSelect(item) }
                        .testTag("timetable.item.${item.id}"),
                )
            }
        }
        if (timetable.items.isEmpty()) {
            EmptyState(
                icon = AppIcons.classOccurrence,
                title = stringResource(R.string.no_weekly_events_yet),
                actionLabel = stringResource(R.string.add_weekly_event),
                actionTag = "timetable.set.addFirst",
                onAction = onAdd,
                modifier = Modifier.align(Alignment.Center),
            )
        }
    }
}

/** A class in its set's list: a dot in its colour, the title, its cells on a line and where it takes place. */
@Composable
fun TimetableItemRow(item: TimetableItem, modifier: Modifier = Modifier) {
    val strings = LocalStrings.current
    val formatters = LocalFormatters.current
    val tokens = SlotRemindTheme.tokens
    ListItem(
        leadingContent = {
            Box(
                modifier = Modifier
                    .size(DOT_SIZE.dp)
                    .background(tokens.classColor(item.color) ?: tokens.blockClassDefault, CircleShape)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                    .clearAndSetSemantics {},
            )
        },
        headlineContent = { Text(item.title) },
        supportingContent = {
            Column {
                Text(TimetableText.cellsSummary(item, strings, formatters))
                TimetableText.locationSummary(item, formatters)?.let { Text(it) }
            }
        },
        modifier = modifier,
    )
}

private const val DOT_SIZE = 12
