package com.slotremind.app.features.week

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.slotremind.app.R
import com.slotremind.app.features.detail.AgendaItemSaver
import com.slotremind.app.features.detail.ItemDetailSheet
import com.slotremind.app.model.AgendaItem
import com.slotremind.app.model.PushRoute
import com.slotremind.app.model.ReloginOutcome
import com.slotremind.app.model.TimeRules
import com.slotremind.app.model.TimeZoneMismatch
import com.slotremind.app.model.signedInUser
import com.slotremind.app.services.AgendaStore
import com.slotremind.app.services.BannerDismissals
import com.slotremind.app.services.CustomTabsBrowser
import com.slotremind.app.services.LoadState
import com.slotremind.app.services.Router
import com.slotremind.app.ui.AfterNewTimetable
import com.slotremind.app.ui.LocalDependencies
import com.slotremind.app.ui.LocalEditors
import com.slotremind.app.ui.LocalFormatters
import com.slotremind.app.ui.LocalStrings
import com.slotremind.app.ui.rememberNow
import com.slotremind.app.ui.theme.AppIcons
import com.slotremind.app.ui.theme.shrinkingAutoSize
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.launch

/**
 * The Week tab (docs/app-ios.md §4, app-android.md §4): the grid of `WeekGrid` for one week, moved between weeks
 * by the toolbar arrows, a sideways swipe or "Today". The four weeks around today are kept loaded by
 * `SyncCoordinator`'s refresh; a week further away is read when the user gets to it, without asking for a 42
 * sync. The title is the week's range. Over the grid sit the status line and, when the sync is paused or the
 * time zones differ, a banner whose buttons act through the stores: signing in to 42 again, or moving the server
 * to the device's zone. A block or an all-day chip opens its detail sheet. A long press on an empty spot puts a
 * placeholder there and offers what can be added: an event, a class in a timetable of that day, or a timetable
 * first. The bell at the end of the toolbar opens the notification history, a screen under the tab. A deep link to
 * this tab — the widget's day (docs/app-ios.md §4.1), a notification's item in step 5 — is taken as soon as the
 * grid is up and resolved through `Router`, the same path as a tapped history row.
 *
 * @param onOpenHistory opens the notification history.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeekScreen(onOpenHistory: () -> Unit) {
    val dependencies = LocalDependencies.current
    val editors = LocalEditors.current
    val strings = LocalStrings.current
    val formatters = LocalFormatters.current
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val sessionState by dependencies.session.state.collectAsStateWithLifecycle()
    val agenda by dependencies.agenda.state.collectAsStateWithLifecycle()
    val kept by dependencies.banners.kept.collectAsStateWithLifecycle()
    val reloginOutcome by dependencies.session.reloginOutcome.collectAsStateWithLifecycle()
    val pendingRoute by dependencies.push.pending.collectAsStateWithLifecycle()
    val user = sessionState.signedInUser

    val now = rememberNow()
    val zone = agenda.zone
    // What changes once a day and once a quarter hour, so that the title, the week and the layout are not remade every minute.
    val today by remember(zone) { derivedStateOf { TimeRules.startOfDay(now.value, zone) } }
    val cut by remember(zone) { derivedStateOf { TimeRules.quarterHourCeiling(now.value, zone) } }

    var selection by rememberSaveable(stateSaver = WeekSelectionSaver) { mutableStateOf(WeekSelection()) }
    var scrollTrigger by remember { mutableIntStateOf(0) }
    var selectedItem by rememberSaveable(stateSaver = AgendaItemSaver) { mutableStateOf<AgendaItem?>(null) }
    var bannerProgress by remember { mutableStateOf(WeekBannerProgress()) }
    var isRefreshing by remember { mutableStateOf(false) }
    // The spot a long press is on, and — once the timetables are known — what its menu offers.
    var pressedSlot by remember { mutableStateOf<GridSlot?>(null) }
    var pressMenu by remember { mutableStateOf<LongPressMenu?>(null) }

    val current = remember(today, zone) { TimeRules.weekStart(today, zone) }
    val weekStart = selection.weekStart(current)
    val week = agenda.weeks[weekStart]
    val layout = remember(week, weekStart, zone, cut) { WeekLayout(week?.items ?: emptyList(), weekStart, zone, cut) }
    val title = remember(weekStart, zone, today, formatters) { WeekText.title(weekStart, zone, today, formatters) }
    val status = remember(agenda.syncState, agenda.isLoading, agenda.timeZoneMismatch, user, kept) {
        WeekStatus.make(
            syncState = agenda.syncState,
            isLoading = agenda.isLoading,
            mismatch = agenda.timeZoneMismatch,
            isDemo = user?.isDemo ?: true,
            isKept = { BannerDismissals.ZonePair(it) in kept },
        )
    }

    // The weeks are keyed in the display zone: a Monday of the old zone is not one of the new.
    var shownZone by rememberSaveable { mutableStateOf(zone.id) }
    LaunchedEffect(zone) {
        if (shownZone != zone.id) {
            shownZone = zone.id
            selection = WeekSelection()
        }
    }
    // What went wrong belongs to the banner it happened on.
    LaunchedEffect(status.banner) {
        bannerProgress = WeekBannerProgress()
    }
    // Signing in to 42 again ended (docs/app-android.md §5.1): a failure stays on the banner, anything else clears it.
    LaunchedEffect(reloginOutcome) {
        val outcome = reloginOutcome ?: return@LaunchedEffect
        bannerProgress = when (outcome) {
            is ReloginOutcome.Failed -> WeekBannerProgress(message = outcome.error.message(strings))
            is ReloginOutcome.Renewed, is ReloginOutcome.SwitchedAccount, ReloginOutcome.Cancelled -> WeekBannerProgress()
        }
        dependencies.session.clearReloginOutcome()
    }
    // Weeks outside the four a refresh keeps loaded are read when the user gets to them: the agenda only, the 42
    // sync is left alone (docs/app-ios.md §4).
    LaunchedEffect(weekStart, user?.id) {
        val signedIn = user ?: return@LaunchedEffect
        val warm = AgendaStore.defaultWeekStarts(now.value, zone)
        if (weekStart !in warm) {
            dependencies.agenda.load(listOf(weekStart), signedIn, AgendaStore.Trigger.NAVIGATION)
        }
    }

    // The menu on a pressed spot names the timetables of that day: read them once, before the first press.
    LaunchedEffect(user?.id) {
        if (user != null && dependencies.timetables.state.value.loadState == LoadState.Idle) dependencies.timetables.load()
    }
    // The widget's link: the week with that day, at the first scroll position (docs/app-ios.md §4.1); the bare link
    // is the tab itself. What a notification leads to — an item's sheet, a time, a login — is wired in step 5.
    LaunchedEffect(pendingRoute) {
        val route = dependencies.push.takePendingRoute(PushRoute.Destination.WEEK) ?: return@LaunchedEffect
        when (val resolution = dependencies.router.resolve(route, now.value)) {
            is Router.Resolution.Week -> {
                selection = selection.showing(resolution.dayStart, current, zone)
                scrollTrigger += 1
            }
            Router.Resolution.WeekTab -> Unit
            is Router.Resolution.Item, is Router.Resolution.Exam, is Router.Resolution.Time, is Router.Resolution.Failed,
            Router.Resolution.NotFound, Router.Resolution.Login,
            -> Unit
        }
    }

    fun move(byWeeks: Int) {
        selection = selection.moved(byWeeks, current, zone)
    }

    /**
     * A long press landed on an empty spot (docs/app-ios.md §4): the placeholder goes up at once, with a haptic,
     * and the menu as soon as the timetables are known — they are read now when they are not yet, or could not be.
     */
    fun press(slot: GridSlot) {
        pressedSlot = slot
        pressMenu = null
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        dependencies.scope.launch {
            if (dependencies.timetables.state.value.loadState != LoadState.Loaded) dependencies.timetables.load()
            if (pressedSlot != slot) return@launch
            val start = slot.start(layout)
            val day = start.atZone(layout.zone).toLocalDate()
            pressMenu = LongPressMenu(slot, start, LongPressMenu.timetables(day, dependencies.timetables.state.value.sets))
        }
    }

    /** What the menu came to: an editor opens, or nothing; the placeholder goes either way. */
    fun choose(choice: LongPressChoice) {
        val menu = pressMenu
        pressMenu = null
        pressedSlot = null
        if (menu == null) return
        when (choice) {
            LongPressChoice.AddEvent -> editors.newEvent(menu.start)
            is LongPressChoice.AddClass -> editors.newWeeklyEvent(choice.timetable.id, menu.slot.classCell)
            LongPressChoice.CreateTimetable -> editors.newTimetable(AfterNewTimetable.AddWeeklyEvent(menu.slot.classCell))
            LongPressChoice.Dismissed -> Unit
        }
    }

    /** From another week: back to this one. On this week: scroll to an hour before now (docs/app-ios.md §4). */
    fun showToday() {
        when (selection.todayAction(current)) {
            WeekSelection.TodayAction.SHOW_CURRENT_WEEK -> selection = selection.showingCurrentWeek()
            WeekSelection.TodayAction.SCROLL_TO_NOW -> scrollTrigger += 1
        }
    }

    /** Pull to refresh: the standard four weeks and, when it is not one of them, the week on screen. */
    fun refresh() {
        val signedIn = user ?: return
        dependencies.scope.launch {
            isRefreshing = true
            try {
                val deviceZone = ZoneId.systemDefault()
                val weekStarts = AgendaStore.defaultWeekStarts(now.value, deviceZone).toMutableList()
                if (deviceZone == zone && weekStart !in weekStarts) weekStarts += weekStart
                dependencies.agenda.load(weekStarts, signedIn, AgendaStore.Trigger.PULL_TO_REFRESH)
            } finally {
                isRefreshing = false
            }
        }
    }

    /**
     * "Sign in" on the paused banner: the 42 round trip again (docs/app-android.md §5.1). What it comes to arrives
     * as `reloginOutcome`; a renewed session is refreshed by `SyncCoordinator`.
     */
    fun signInAgain() {
        if (dependencies.session.logInAgainWith42(CustomTabsBrowser(context))) {
            bannerProgress = WeekBannerProgress(isBusy = true)
        }
    }

    /** "Switch" in the time zone dialog: `updateMe` with the device's zone, then every loaded week again from the server. */
    fun switchTimeZone(mismatch: TimeZoneMismatch) {
        dependencies.scope.launch {
            bannerProgress = WeekBannerProgress(isBusy = true)
            val failure = TimeZoneSwitch.perform(mismatch.device.id, dependencies.session, dependencies.agenda)
            bannerProgress = WeekBannerProgress(message = failure?.let { WeekStatusText.timeZoneFailure(it, strings) })
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        autoSize = MaterialTheme.typography.titleLarge.shrinkingAutoSize(),
                        modifier = Modifier.testTag("week.title").semantics { heading() },
                    )
                },
                navigationIcon = {
                    Row {
                        IconButton(onClick = { move(-1) }, modifier = Modifier.testTag("week.previous")) {
                            Icon(AppIcons.previousWeek, contentDescription = stringResource(R.string.previous_week))
                        }
                        IconButton(onClick = { move(1) }, modifier = Modifier.testTag("week.next")) {
                            Icon(AppIcons.nextWeek, contentDescription = stringResource(R.string.next_week))
                        }
                    }
                },
                actions = {
                    IconButton(onClick = onOpenHistory, modifier = Modifier.testTag("week.notifications")) {
                        Icon(AppIcons.history, contentDescription = stringResource(R.string.notifications))
                    }
                    TextButton(onClick = { showToday() }, modifier = Modifier.testTag("week.today")) {
                        Text(stringResource(R.string.today))
                    }
                },
            )
        },
        // The tab bar's inset is the outer scaffold's.
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        WeekContent(
            layout = layout,
            now = now,
            isLoaded = week != null,
            placeholder = WeekPlaceholder.make(isLoaded = week != null, isLoading = agenda.isLoading, layout = layout),
            status = status,
            bannerProgress = bannerProgress,
            scrollTrigger = scrollTrigger,
            scrollMinute = null,
            isRefreshing = isRefreshing,
            onSelect = { selectedItem = it },
            // Lambdas, not `::refresh` and the like: two references to a local function are equal whatever they
            // captured, so a callback kept as "the latest one" (`rememberUpdatedState`, a `pointerInput` key)
            // would stay the first one — with the first week's layout in it.
            onRefresh = { refresh() },
            onSignIn = { signInAgain() },
            onSwitchTimeZone = { switchTimeZone(it) },
            onKeepTimeZone = { dependencies.banners.keepTimeZones(it) },
            onSwipeWeeks = { move(it) },
            pressedSlot = pressedSlot,
            onLongPress = { press(it) },
            modifier = Modifier.fillMaxSize().padding(padding),
        )
    }
    selectedItem?.let { item ->
        ItemDetailSheet(item = item, zone = zone, onDismiss = { selectedItem = null })
    }
    pressMenu?.let { menu ->
        LongPressMenuSheet(menu = menu, zone = zone, onChoice = { choose(it) })
    }
}

/**
 * The Week tab under its toolbar, as values (design.md §6): `WeekScreen` fills it from the stores, previews pass
 * each state. The status line and the banner sit over the grid and take their height from it; a sideways swipe
 * anywhere on it moves the week.
 */
@Composable
fun WeekContent(
    layout: WeekLayout,
    now: State<Instant>,
    isLoaded: Boolean,
    placeholder: WeekPlaceholder?,
    status: WeekStatus,
    modifier: Modifier = Modifier,
    bannerProgress: WeekBannerProgress = WeekBannerProgress(),
    scrollTrigger: Int = 0,
    scrollMinute: Int? = null,
    isRefreshing: Boolean = false,
    onSelect: (AgendaItem) -> Unit = {},
    onRefresh: (() -> Unit)? = null,
    onSignIn: () -> Unit = {},
    onSwitchTimeZone: (TimeZoneMismatch) -> Unit = {},
    onKeepTimeZone: (TimeZoneMismatch) -> Unit = {},
    onSwipeWeeks: (Int) -> Unit = {},
    pressedSlot: GridSlot? = null,
    onLongPress: (GridSlot) -> Unit = {},
) {
    Column(modifier = modifier.weekSwipes(onSwipeWeeks)) {
        WeekStatusBar(
            status = status,
            now = now,
            progress = bannerProgress,
            onSignIn = onSignIn,
            onSwitchTimeZone = onSwitchTimeZone,
            onKeepTimeZone = onKeepTimeZone,
        )
        WeekGrid(
            layout = layout,
            now = now,
            isLoaded = isLoaded,
            placeholder = placeholder,
            scrollTrigger = scrollTrigger,
            scrollMinute = scrollMinute,
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            onSelect = onSelect,
            pressedSlot = pressedSlot,
            onLongPress = onLongPress,
        )
    }
}

/**
 * Reads a finished drag as a move between weeks (docs/app-ios.md §4, `WeekSwipe`): the first pointer is watched
 * from down to up in the initial pass, so the grid's vertical scroll and the blocks' taps go on as they are, and
 * only the whole drag is judged at its end — long enough sideways, and at least twice as wide as it was tall.
 */
private fun Modifier.weekSwipes(onSwipeWeeks: (Int) -> Unit): Modifier = pointerInput(onSwipeWeeks) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            if (change.changedToUpIgnoreConsumed()) {
                val translation = change.position - down.position
                WeekSwipe.weekDelta(translation.x.toDp().value, translation.y.toDp().value)?.let(onSwipeWeeks)
                break
            }
            if (event.changes.none { it.pressed }) break
        }
    }
}

/** The week on screen across a process death: the pinned Monday, or nothing while today is followed. */
private val WeekSelectionSaver = Saver<WeekSelection, Long>(
    save = { it.pinned?.epochSecond ?: -1L },
    restore = { WeekSelection(pinned = if (it < 0) null else Instant.ofEpochSecond(it)) },
)
