package com.slotremind.app.features.timetable

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.slotremind.app.R
import com.slotremind.app.model.ApiFailure
import com.slotremind.app.model.Timetable
import com.slotremind.app.services.LoadState
import com.slotremind.app.ui.AfterNewTimetable
import com.slotremind.app.ui.EmptyState
import com.slotremind.app.ui.LocalDependencies
import com.slotremind.app.ui.LocalEditors
import com.slotremind.app.ui.LocalFormatters
import com.slotremind.app.ui.LocalStrings
import com.slotremind.app.ui.SectionHeader
import com.slotremind.app.ui.rememberNow
import com.slotremind.app.ui.theme.AppIcons
import java.time.ZoneId
import kotlinx.coroutines.launch

/**
 * The Timetable tab (docs/app-ios.md §4, app-android.md §4): the timetable sets, grouped by where they stand
 * against today — in use, coming up, past — each leading to its classes. The sets are read from the server
 * whenever the tab is entered (`MainTabView`) and when the list is pulled down; nothing is kept on disk. "+" makes
 * a set and goes straight into it.
 */
@Composable
fun TimetableListScreen(onOpenSet: (Long) -> Unit) {
    val dependencies = LocalDependencies.current
    val editors = LocalEditors.current
    val state by dependencies.timetables.state.collectAsStateWithLifecycle()
    // "Today" moves on at midnight, and with it a set from one section to the next.
    val now by rememberNow()
    val today = remember(now) { now.atZone(ZoneId.systemDefault()).toLocalDate() }
    val sections = remember(state.sets, today) { TimetableSections.make(state.sets, today) }
    var isRefreshing by remember { mutableStateOf(false) }

    TimetableListContent(
        sections = sections,
        loadState = state.loadState,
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
        onCreate = { editors.newTimetable(AfterNewTimetable.OpenIt) },
        onRetry = { dependencies.scope.launch { dependencies.timetables.load() } },
        onSelect = { onOpenSet(it.id) },
    )
}

/**
 * The Timetable tab as values (design.md §6): the sections, or what stands in for them while there are none — a
 * spinner for the first load, what went wrong with a way to try again, or one line and a button when the account
 * has no timetable.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimetableListContent(
    sections: List<TimetableSection>,
    loadState: LoadState,
    modifier: Modifier = Modifier,
    isRefreshing: Boolean = false,
    onRefresh: () -> Unit = {},
    onCreate: () -> Unit = {},
    onRetry: () -> Unit = {},
    onSelect: (Timetable) -> Unit = {},
) {
    val strings = LocalStrings.current
    val formatters = LocalFormatters.current
    Scaffold(
        modifier = modifier,
        topBar = { TopAppBar(title = { Text(stringResource(R.string.timetable)) }) },
        floatingActionButton = {
            FloatingActionButton(onClick = onCreate, modifier = Modifier.testTag("timetable.create")) {
                Icon(AppIcons.add, contentDescription = stringResource(R.string.new_timetable))
            }
        },
        // The tab bar's inset is the outer scaffold's.
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().testTag("timetable.list"),
                // Room under the last row for the button that floats over the list.
                contentPadding = PaddingValues(bottom = 88.dp),
            ) {
                // A reload that failed leaves the sets it could not replace, and says so above them.
                if (loadState is LoadState.Failed && sections.isNotEmpty()) {
                    item(key = "failure") {
                        ListItem(
                            leadingContent = { Icon(failureIcon(loadState.failure), contentDescription = null) },
                            headlineContent = { Text(loadState.failure.message(strings)) },
                            trailingContent = {
                                TextButton(onClick = onRetry) { Text(stringResource(R.string.try_again)) }
                            },
                            modifier = Modifier.testTag("timetable.list.failure"),
                        )
                    }
                }
                for (section in sections) {
                    item(key = "section:${section.period}", contentType = "header") {
                        SectionHeader(TimetableText.periodName(section.period, strings))
                    }
                    items(section.sets, key = { it.id }, contentType = { "set" }) { timetable ->
                        ListItem(
                            headlineContent = { Text(timetable.name) },
                            supportingContent = { Text(TimetableText.period(timetable.validFrom, timetable.validTo, formatters)) },
                            modifier = Modifier
                                .clickable(role = Role.Button) { onSelect(timetable) }
                                .testTag("timetable.set.${timetable.id}"),
                        )
                    }
                }
            }
            if (sections.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    when (loadState) {
                        LoadState.Idle, LoadState.Loading -> CircularProgressIndicator(modifier = Modifier.testTag("timetable.loading"))
                        is LoadState.Failed -> EmptyState(
                            icon = failureIcon(loadState.failure),
                            title = stringResource(R.string.could_not_load_your_timetables),
                            description = loadState.failure.message(strings),
                            actionLabel = stringResource(R.string.try_again),
                            onAction = onRetry,
                        )
                        LoadState.Loaded -> EmptyState(
                            icon = AppIcons.timetable,
                            title = stringResource(R.string.no_timetables_yet),
                            actionLabel = stringResource(R.string.create_timetable),
                            actionTag = "timetable.createFirst",
                            onAction = onCreate,
                        )
                    }
                }
            }
        }
    }
}

/** design.md §4.4: no network has its own icon. */
fun failureIcon(failure: ApiFailure): ImageVector = if (failure == ApiFailure.Network) AppIcons.offline else AppIcons.conflict
