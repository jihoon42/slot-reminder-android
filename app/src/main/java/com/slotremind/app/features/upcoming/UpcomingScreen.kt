package com.slotremind.app.features.upcoming

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.slotremind.app.R
import com.slotremind.app.features.detail.AgendaItemSaver
import com.slotremind.app.features.detail.ItemDetailSheet
import com.slotremind.app.model.AgendaItem
import com.slotremind.app.model.displayTitle
import com.slotremind.app.model.signedInUser
import com.slotremind.app.services.AgendaStore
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
 * The Upcoming tab (docs/app-ios.md §4, app-android.md §4): evaluations, open slot windows and personal events
 * for the next 14 days, a section per day. A row opens the same detail sheet as a block of the grid. Pull down to
 * ask the server for a 42 sync and reload. The empty state is one reassuring line; nothing explains itself. Where
 * the sync stands is on the Week tab's status line; what a pull did about it is in the log (`SlotRemind/agenda`).
 */
@Composable
fun UpcomingScreen() {
    val dependencies = LocalDependencies.current
    val sessionState by dependencies.session.state.collectAsStateWithLifecycle()
    val agenda by dependencies.agenda.state.collectAsStateWithLifecycle()
    val user = sessionState.signedInUser

    // The list is remade every minute: what has ended leaves it, and the time left on each row moves on.
    val now by rememberNow()
    val zone = remember(now) { ZoneId.systemDefault() }
    val items = remember(agenda.weeks) { agenda.allItems }
    val sections = remember(items, now, zone) { UpcomingSections.make(items, now, zone) }

    var selectedItem by rememberSaveable(stateSaver = AgendaItemSaver) { mutableStateOf<AgendaItem?>(null) }
    var isRefreshing by remember { mutableStateOf(false) }

    fun refresh() {
        val signedIn = user ?: return
        dependencies.scope.launch {
            isRefreshing = true
            try {
                dependencies.agenda.refresh(signedIn, AgendaStore.Trigger.PULL_TO_REFRESH)
            } finally {
                isRefreshing = false
            }
        }
    }

    UpcomingContent(
        sections = sections,
        now = now,
        zone = zone,
        isFirstLoad = agenda.isLoading && agenda.weeks.isEmpty(),
        isRefreshing = isRefreshing,
        onRefresh = { refresh() },
        onSelect = { selectedItem = it },
    )
    selectedItem?.let { item ->
        ItemDetailSheet(item = item, zone = zone, onDismiss = { selectedItem = null })
    }
}

/**
 * The Upcoming tab as values (design.md §6): `UpcomingScreen` fills it from the stores, previews pass each state.
 *
 * @param isFirstLoad nothing is loaded yet and a load is under way: a spinner stands in for the empty line.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpcomingContent(
    sections: List<UpcomingSection>,
    now: Instant,
    zone: ZoneId,
    isFirstLoad: Boolean,
    modifier: Modifier = Modifier,
    isRefreshing: Boolean = false,
    onRefresh: () -> Unit = {},
    onSelect: (AgendaItem) -> Unit = {},
) {
    val strings = LocalStrings.current
    val formatters = LocalFormatters.current
    Scaffold(
        modifier = modifier,
        topBar = { TopAppBar(title = { Text(stringResource(R.string.upcoming)) }) },
        // The tab bar's inset is the outer scaffold's.
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().testTag("upcoming.list"),
                contentPadding = PaddingValues(bottom = 16.dp),
            ) {
                for (section in sections) {
                    stickyHeader(key = "day:${section.day.epochSecond}", contentType = "day") {
                        UpcomingDayHeader(UpcomingText.dayHeader(section.day, now, zone, strings, formatters))
                    }
                    items(section.items, key = { it.key }, contentType = { "row" }) { item ->
                        UpcomingRow(
                            item = item,
                            subtitle = UpcomingText.subtitle(item, now, zone, strings, formatters),
                            onClick = { onSelect(item) },
                        )
                    }
                }
            }
            if (sections.isEmpty()) {
                if (isFirstLoad) {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center).testTag("upcoming.loading"))
                } else {
                    Text(
                        text = stringResource(R.string.nothing_scheduled_in_the_next_two_weeks),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.align(Alignment.Center).padding(16.dp).testTag("upcoming.empty"),
                    )
                }
            }
        }
    }
}

/**
 * A day of the list: "Today", "Tomorrow", else the weekday and date. It stays at the top while its rows scroll
 * under it, so it is drawn on the screen's own background.
 */
@Composable
private fun UpcomingDayHeader(title: String) {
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
 * The kind's icon (design.md §4.4), the title in `bodyLarge` and the line under it in `bodyMedium`
 * (app-android.md §3.5), and a warning in the conflict colour when the server found a class or event overlapping
 * the item. The whole row is the button. It reads as content: the icon is not in the accent colour.
 */
@Composable
private fun UpcomingRow(item: AgendaItem, subtitle: String, onClick: () -> Unit) {
    val strings = LocalStrings.current
    val conflictBadge = SlotRemindTheme.tokens.conflictBadge
    ListItem(
        leadingContent = {
            Icon(AppIcons.kind(item.kind), contentDescription = null, tint = MaterialTheme.colorScheme.onSurface)
        },
        headlineContent = { Text(item.displayTitle(strings)) },
        supportingContent = { Text(subtitle) },
        trailingContent = if (item.hasConflict) {
            { Icon(AppIcons.conflict, contentDescription = stringResource(R.string.conflict), tint = conflictBadge) }
        } else {
            null
        },
        modifier = Modifier
            .clickable(role = Role.Button, onClick = onClick)
            .testTag("upcoming.row.${item.key}"),
    )
}
