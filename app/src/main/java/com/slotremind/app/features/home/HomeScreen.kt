package com.slotremind.app.features.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.slotremind.app.R
import com.slotremind.app.features.timetable.failureIcon
import com.slotremind.app.model.Exam
import com.slotremind.app.model.ExamList
import com.slotremind.app.model.LogtimeMonth
import com.slotremind.app.model.signedInUser
import com.slotremind.app.services.AgendaStore
import com.slotremind.app.services.LoadState
import com.slotremind.app.text.Formatters
import com.slotremind.app.text.Strings
import com.slotremind.app.ui.EmptyState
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
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * The Home tab (docs/app-ios.md §4 "Home", app-android.md §4): this month's logtime against the campus's daily cap
 * and monthly baselines, and the exams the user is registered for with what they overlap, in one list of two
 * sections — Material's list rows and a progress bar, nothing drawn by hand. A section the server has switched off
 * for the account is not shown; with both off the tab is one reassuring line. The tab reads itself when it is
 * entered with nothing read; every return to the foreground reads it again (`SyncCoordinator`). Pull down to read
 * both again and ask the server for a 42 sync, which brings the next logtime and exam reads forward.
 *
 * @param onOpenDailyTotals opens the month's logtime day by day, a screen under the tab.
 */
@Composable
fun HomeScreen(onOpenDailyTotals: () -> Unit) {
    val dependencies = LocalDependencies.current
    val sessionState by dependencies.session.state.collectAsStateWithLifecycle()
    val home by dependencies.home.state.collectAsStateWithLifecycle()
    val user = sessionState.signedInUser

    // "Now" moves on every minute: the time left on an exam row, an exam that ends leaves the list, the days left.
    val now by rememberNow()
    val zone = remember(now) { ZoneId.systemDefault() }
    var selectedExam by rememberSaveable(stateSaver = ExamSaver) { mutableStateOf<Exam?>(null) }
    var isRefreshing by remember { mutableStateOf(false) }

    // Entered with nothing read yet: read (iOS `.task`). Once read, the foreground reads it again.
    LaunchedEffect(Unit) {
        if (dependencies.home.state.value.loadState == LoadState.Idle) dependencies.home.load()
    }

    /** Both reads again, and a 42 sync asked for at the same time: the server reads the logtime and the exams again within a quarter of an hour of a request. */
    fun refresh() {
        dependencies.scope.launch {
            isRefreshing = true
            try {
                coroutineScope {
                    launch { dependencies.home.load() }
                    if (user != null) launch { dependencies.agenda.refresh(user, AgendaStore.Trigger.PULL_TO_REFRESH) }
                }
            } finally {
                isRefreshing = false
            }
        }
    }

    HomeContent(
        logtime = home.logtime,
        exams = home.exams,
        loadState = home.loadState,
        now = now,
        zone = zone,
        isRefreshing = isRefreshing,
        onRefresh = { refresh() },
        onRetry = { dependencies.scope.launch { dependencies.home.load() } },
        onSelectExam = { selectedExam = it },
        onOpenDailyTotals = onOpenDailyTotals,
    )
    selectedExam?.let { exam ->
        ExamDetailSheet(exam = exam, zone = zone, onDismiss = { selectedExam = null })
    }
}

/**
 * The Home tab as values (design.md §6): the two sections, what stands in for them while there is nothing to show,
 * and the line over them when a reload failed. `HomeScreen` fills it from the stores, previews pass each state.
 *
 * @param zone the display zone: the exams' times and the day they fall on.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeContent(
    logtime: LogtimeMonth?,
    exams: ExamList?,
    loadState: LoadState,
    now: Instant,
    zone: ZoneId,
    modifier: Modifier = Modifier,
    isRefreshing: Boolean = false,
    onRefresh: () -> Unit = {},
    onRetry: () -> Unit = {},
    onSelectExam: (Exam) -> Unit = {},
    onOpenDailyTotals: () -> Unit = {},
) {
    val strings = LocalStrings.current
    val formatters = LocalFormatters.current
    val showsLogtime = logtime?.isEnabled == true
    val showsExams = exams?.isEnabled == true
    val hasSections = showsLogtime || showsExams
    Scaffold(
        modifier = modifier,
        topBar = { TopAppBar(title = { Text(stringResource(R.string.home)) }) },
        // The tab bar's inset is the outer scaffold's.
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().testTag("home.list"),
                contentPadding = PaddingValues(bottom = 16.dp),
            ) {
                // A reload that failed leaves what it could not replace, and says so above it.
                if (loadState is LoadState.Failed && hasSections) {
                    item(key = "failure") {
                        ListItem(
                            leadingContent = { Icon(failureIcon(loadState.failure), contentDescription = null) },
                            headlineContent = { Text(loadState.failure.message(strings)) },
                            trailingContent = { TextButton(onClick = onRetry) { Text(stringResource(R.string.try_again)) } },
                            modifier = Modifier.testTag("home.failure"),
                        )
                    }
                }
                if (logtime != null && logtime.isEnabled) {
                    logtimeSection(logtime, LogtimeSummary.make(logtime, now), now, strings, formatters, onOpenDailyTotals)
                }
                if (exams != null && exams.isEnabled) {
                    examsSection(ExamSelection.upcoming(exams.items, now), exams.asOf, now, zone, strings, formatters, onSelectExam)
                }
            }
            if (!hasSections) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    when (loadState) {
                        LoadState.Idle, LoadState.Loading -> CircularProgressIndicator(modifier = Modifier.testTag("home.loading"))
                        is LoadState.Failed -> EmptyState(
                            icon = failureIcon(loadState.failure),
                            title = stringResource(R.string.could_not_load_your_home),
                            description = loadState.failure.message(strings),
                            actionLabel = stringResource(R.string.try_again),
                            onAction = onRetry,
                        )
                        LoadState.Loaded -> EmptyState(
                            icon = AppIcons.home,
                            title = stringResource(R.string.nothing_here_yet),
                            description = stringResource(R.string.logtime_and_exams_are_not_available_for),
                            modifier = Modifier.testTag("home.placeholder"),
                        )
                    }
                }
            }
        }
    }
}

/**
 * This month's logtime (design.md §3): the month and the counted time, the logged time when the cap cut some of it,
 * when the server last read the intra; then a progress row per baseline, the daily totals, and a footer with the cap
 * and the pace — or, with every mark reached, the days left in the month.
 */
@Suppress("LongParameterList")
private fun LazyListScope.logtimeSection(
    month: LogtimeMonth,
    summary: LogtimeSummary,
    now: Instant,
    strings: Strings,
    formatters: Formatters,
    onOpenDailyTotals: () -> Unit,
) {
    item(key = "logtime.header", contentType = "header") { SectionHeader(stringResource(R.string.logtime)) }
    item(key = "logtime.summary", contentType = "logtime") {
        LogtimeTotals(month = month, summary = summary, now = now, strings = strings, formatters = formatters)
    }
    if (month.asOf != null) {
        items(summary.baselines, key = { "baseline:${it.hours}" }, contentType = { "baseline" }) { baseline ->
            BaselineRow(baseline, strings, formatters)
        }
        item(key = "logtime.days", contentType = "row") {
            ListItem(
                headlineContent = { Text(stringResource(R.string.daily_totals)) },
                trailingContent = { Icon(AppIcons.disclosure, contentDescription = null) },
                modifier = Modifier
                    .clickable(role = Role.Button, onClick = onOpenDailyTotals)
                    .testTag("home.logtime.days"),
            )
        }
        item(key = "logtime.footer", contentType = "footer") {
            Column(modifier = Modifier.padding(vertical = 4.dp)) {
                val cap = month.dailyCapHours
                if (cap != null) {
                    if (summary.uncountedSeconds > 0) {
                        SectionFootnote(HomeText.overCapNote(summary.uncountedSeconds, summary.daysOverCap, strings, formatters))
                    } else {
                        SectionFootnote(HomeText.capNote(cap, strings, formatters))
                    }
                }
                val next = summary.nextBaseline
                val perDay = summary.secondsPerDayNeeded
                if (next != null && perDay != null) {
                    SectionFootnote(HomeText.paceNote(summary.daysLeft, perDay, next.hours, strings, formatters))
                } else if (summary.isEveryBaselineReached && summary.daysLeft > 0) {
                    SectionFootnote(HomeText.daysLeftNote(summary.daysLeft, strings))
                }
            }
        }
    }
}

/** The first row of the logtime section: the month, the counted time (the logged time under it when the cap cut some), when the intra was read. */
@Composable
private fun LogtimeTotals(month: LogtimeMonth, summary: LogtimeSummary, now: Instant, strings: Strings, formatters: Formatters) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .semantics(mergeDescendants = true) {}
            .testTag("home.logtime"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = HomeText.monthTitle(month.month, month.zone, formatters),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (month.asOf == null) {
            Text(text = HomeText.notReadYet(strings), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Text(text = HomeText.time(summary.countedSeconds, formatters), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            if (summary.uncountedSeconds > 0) {
                Text(
                    text = HomeText.logged(summary.totalSeconds, strings, formatters),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = HomeText.updated(month.asOf, now, strings, formatters),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** A baseline as a progress bar: the mark on the left, what is left to it — or that it is reached — on the right. */
@Composable
private fun BaselineRow(baseline: LogtimeSummary.Baseline, strings: Strings, formatters: Formatters) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .semantics(mergeDescendants = true) {}
            .testTag("home.baseline.${baseline.hours}"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(text = HomeText.hours(baseline.hours, formatters), style = MaterialTheme.typography.bodyLarge)
            Spacer(modifier = Modifier.weight(1f).width(8.dp))
            if (baseline.isReached) {
                Icon(AppIcons.selected, contentDescription = null, tint = SlotRemindTheme.tokens.accent, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(text = HomeText.reached(strings), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Text(
                    text = HomeText.remaining(baseline.remainingSeconds, strings, formatters),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        LinearProgressIndicator(progress = { baseline.fraction }, modifier = Modifier.fillMaxWidth())
    }
}

/**
 * The exams the user is registered for that are not over: a row each, with the badges of what they overlap; one
 * line when there are none, or when the server has not read the intra yet.
 */
@Suppress("LongParameterList")
private fun LazyListScope.examsSection(
    exams: List<Exam>,
    asOf: Instant?,
    now: Instant,
    zone: ZoneId,
    strings: Strings,
    formatters: Formatters,
    onSelect: (Exam) -> Unit,
) {
    item(key = "exams.header", contentType = "header") { SectionHeader(stringResource(R.string.exams)) }
    when {
        asOf == null -> item(key = "exams.notRead", contentType = "line") {
            ListItem(headlineContent = { Text(HomeText.notReadYet(strings), color = MaterialTheme.colorScheme.onSurfaceVariant) })
        }
        exams.isEmpty() -> item(key = "exams.empty", contentType = "line") {
            ListItem(
                headlineContent = { Text(stringResource(R.string.no_exams_registered), color = MaterialTheme.colorScheme.onSurfaceVariant) },
                modifier = Modifier.testTag("home.exams.empty"),
            )
        }
        else -> items(exams, key = { "exam:${it.id}" }, contentType = { "exam" }) { exam ->
            ExamRow(exam = exam, subtitle = HomeText.examSubtitle(exam, now, zone, strings, formatters), onClick = { onSelect(exam) })
        }
    }
    if (asOf != null) {
        item(key = "exams.footer", contentType = "footer") {
            SectionFootnote(HomeText.updated(asOf, now, strings, formatters), modifier = Modifier.padding(vertical = 4.dp))
        }
    }
}

/**
 * Kind icon (design.md §4.4; a 42 item, in the accent colour), name in `bodyLarge`, when and where in `bodyMedium`
 * (app-android.md §3.5), and on the right the badge for a slot left open during the exam and the conflict badge of
 * the grid and the Upcoming list. The whole row is the button.
 */
@Composable
private fun ExamRow(exam: Exam, subtitle: String, onClick: () -> Unit) {
    val tokens = SlotRemindTheme.tokens
    ListItem(
        leadingContent = { Icon(AppIcons.exam, contentDescription = null, tint = tokens.accent) },
        headlineContent = { Text(exam.name) },
        supportingContent = { Text(subtitle) },
        trailingContent = if (exam.hasOpenSlots || exam.hasConflict) {
            {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (exam.hasOpenSlots) {
                        Icon(AppIcons.examOpenSlot, contentDescription = stringResource(R.string.open_slot_during_the_exam), tint = tokens.conflictBadge)
                    }
                    if (exam.hasConflict) {
                        Icon(AppIcons.conflict, contentDescription = stringResource(R.string.conflict), tint = tokens.conflictBadge)
                    }
                }
            }
        } else {
            null
        },
        modifier = Modifier
            .clickable(role = Role.Button, onClick = onClick)
            .testTag("home.exam.${exam.id}"),
    )
}
