package com.slotremind.app.features.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.slotremind.app.R
import com.slotremind.app.features.timetable.failureIcon
import com.slotremind.app.model.LogtimeMonth
import com.slotremind.app.services.LoadState
import com.slotremind.app.ui.EmptyState
import com.slotremind.app.ui.LocalDependencies
import com.slotremind.app.ui.LocalFormatters
import com.slotremind.app.ui.LocalStrings
import com.slotremind.app.ui.SectionFootnote
import com.slotremind.app.ui.SectionHeader
import com.slotremind.app.ui.theme.AppIcons
import kotlinx.coroutines.launch

/**
 * The month's logtime day by day (docs/app-ios.md §4 "Home"), latest first: the counted time of each day the server
 * lists, and the logged time under it when the cap cut some of it. Days without a total are not listed. A screen
 * under the Home tab; after a process death the month is not there yet, so the screen reads it (as the tab would)
 * and says so when it cannot.
 */
@Composable
fun LogtimeDaysScreen(onBack: () -> Unit) {
    val dependencies = LocalDependencies.current
    val home by dependencies.home.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) {
        if (dependencies.home.state.value.loadState == LoadState.Idle) dependencies.home.load()
    }
    LogtimeDaysContent(
        month = home.logtime,
        loadState = home.loadState,
        onBack = onBack,
        onRetry = { dependencies.scope.launch { dependencies.home.load() } },
    )
}

/** The daily totals as values (design.md §6): the month's days, or what stands in for them while the month is not on hand. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogtimeDaysContent(
    month: LogtimeMonth?,
    loadState: LoadState,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    onRetry: () -> Unit = {},
) {
    val strings = LocalStrings.current
    val formatters = LocalFormatters.current
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.daily_totals), modifier = Modifier.semantics { heading() }) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("home.days.back")) {
                        Icon(AppIcons.back, contentDescription = stringResource(R.string.back))
                    }
                },
            )
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (month == null) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (loadState is LoadState.Failed) {
                        EmptyState(
                            icon = failureIcon(loadState.failure),
                            title = stringResource(R.string.could_not_load_your_home),
                            description = loadState.failure.message(strings),
                            actionLabel = stringResource(R.string.try_again),
                            onAction = onRetry,
                        )
                    } else {
                        CircularProgressIndicator(modifier = Modifier.testTag("home.days.loading"))
                    }
                }
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize().testTag("home.days.list"), contentPadding = PaddingValues(bottom = 16.dp)) {
                    item(key = "header", contentType = "header") { SectionHeader(HomeText.monthTitle(month.month, month.zone, formatters)) }
                    items(month.days.asReversed(), key = { it.date.toString() }, contentType = { "day" }) { day ->
                        ListItem(
                            headlineContent = { Text(HomeText.dayTitle(day.date, month.zone, formatters)) },
                            supportingContent = if (day.countedSeconds < day.seconds) {
                                { Text(HomeText.logged(day.seconds, strings, formatters)) }
                            } else {
                                null
                            },
                            trailingContent = { Text(HomeText.time(day.countedSeconds, formatters), style = MaterialTheme.typography.bodyLarge) },
                            modifier = Modifier.testTag("home.logtime.day.${day.date}"),
                        )
                    }
                    val cap = month.dailyCapHours
                    if (cap != null) {
                        item(key = "footer", contentType = "footer") {
                            SectionFootnote(HomeText.capNote(cap, strings, formatters), modifier = Modifier.padding(vertical = 4.dp))
                        }
                    }
                }
                if (month.days.isEmpty()) {
                    Text(
                        text = stringResource(R.string.no_logtime_this_month_yet),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.align(Alignment.Center).padding(16.dp).testTag("home.days.empty"),
                    )
                }
            }
        }
    }
}
