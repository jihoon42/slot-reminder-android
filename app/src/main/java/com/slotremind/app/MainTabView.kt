package com.slotremind.app

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.navigation.FloatingWindow
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.navigation
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.slotremind.app.features.feeds.FeedDetailScreen
import com.slotremind.app.features.feeds.FeedsScreen
import com.slotremind.app.features.home.HomeScreen
import com.slotremind.app.features.home.LogtimeDaysScreen
import com.slotremind.app.features.notifications.NotificationHistoryScreen
import com.slotremind.app.features.settings.LeadsKind
import com.slotremind.app.features.settings.LeadsPickerScreen
import com.slotremind.app.features.settings.SettingsScreen
import com.slotremind.app.features.timetable.TimetableListScreen
import com.slotremind.app.features.timetable.TimetableSetScreen
import com.slotremind.app.features.upcoming.UpcomingScreen
import com.slotremind.app.features.week.WeekScreen
import com.slotremind.app.model.PushRoute
import com.slotremind.app.ui.LocalDependencies
import com.slotremind.app.ui.LocalEditors
import com.slotremind.app.ui.theme.AppIcons
import kotlinx.serialization.Serializable

/** The top-level destinations: the five tabs of docs/app-ios.md §4, as type-safe routes (app-android.md §2). */
sealed interface Tab {
    /** A graph (1.1): the home ([HomeRoute]) and, under it, the daily totals ([LogtimeDaysRoute]). */
    @Serializable
    data object Home : Tab

    /** A graph: the grid ([WeekRoute]) and, under it, the notification history ([NotificationHistoryRoute]). */
    @Serializable
    data object Week : Tab

    @Serializable
    data object Upcoming : Tab

    /** A graph: the list of sets ([TimetableListRoute]) and, under it, a set's screen ([TimetableSetRoute]). */
    @Serializable
    data object Timetable : Tab

    /** A graph: the list ([SettingsRoute]) and, under it, the reminder picker ([LeadsPickerRoute]) and the feeds ([FeedsRoute], [FeedDetailRoute]). */
    @Serializable
    data object Settings : Tab
}

/**
 * Back from a screen under a tab, only when that screen is the one in front: a second tap on its arrow, arriving
 * while it is already on its way out, must not take the screen under it too.
 */
private fun NavController.leave(entry: NavBackStackEntry) {
    if (currentBackStackEntry?.id == entry.id) popBackStack()
}

/** A tap on the bar: `tab` to the front, with its own back stack kept while another tab is in front. */
private fun NavController.selectTab(tab: Tab) {
    navigate(tab) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/**
 * A deep link's tab (docs/app-ios.md §4.1, §5.3): to the front as a tap would bring it, and then anything over its
 * first screen — the history over the grid, an editor — popped, so that the screen that takes the route is up.
 */
private fun NavController.showTab(tab: Tab, start: Any) {
    selectTab(tab)
    popBackStack(start, inclusive = false)
}

/** What the bar shows for each tab, in the order of app-ios.md §4 (icons: app-android.md §3.4). */
private enum class TabItem(val route: Tab, @param:StringRes val label: Int, val icon: ImageVector) {
    HOME(Tab.Home, R.string.home, AppIcons.home),
    WEEK(Tab.Week, R.string.week, AppIcons.week),
    UPCOMING(Tab.Upcoming, R.string.upcoming, AppIcons.upcoming),
    TIMETABLE(Tab.Timetable, R.string.timetable, AppIcons.timetable),
    SETTINGS(Tab.Settings, R.string.settings, AppIcons.settings),
    ;

    fun holds(destination: NavDestination?): Boolean = destination?.hierarchy?.any { it.hasRoute(route::class) } == true
}

/**
 * The five tabs — Home · Week · Upcoming · Timetable · Settings — in a bottom `NavigationBar` with the labels
 * always shown (docs/app-android.md §3.2), each a top-level destination of one `NavHost`; the Home tab has the daily
 * totals under it, the Week tab the notification history, the Timetable tab a set's screen under its list, and the
 * Settings tab the reminder picker and the feed screens. The editors and the feed sheet are full-screen dialog
 * destinations of the same `NavHost`, over whichever tab asked for one (`LocalEditors`).
 */
@Composable
fun MainTabView() {
    val dependencies = LocalDependencies.current
    val navController = rememberNavController()
    val editors = remember(navController) { NavEditors(navController) }
    val backStackEntry by navController.currentBackStackEntryAsState()

    // The screen under any dialog: an editor over a tab does not change which tab this is.
    var screen by remember { mutableStateOf<NavDestination?>(null) }
    val destination = backStackEntry?.destination
    LaunchedEffect(destination) {
        if (destination != null && destination !is FloatingWindow) screen = destination
    }
    // The sets are read whenever the Timetable tab is entered (docs/app-ios.md §4), whichever of its screens is up.
    val isOnTimetable = TabItem.TIMETABLE.holds(screen)
    LaunchedEffect(isOnTimetable) {
        if (isOnTimetable) dependencies.timetables.load()
    }
    // The widget's link, a tapped notification (step 5): the tab the route is for comes to the front, and its first
    // screen takes the route (docs/app-ios.md §4.1). A route opened before the login is taken here once the tabs are up.
    val requestedTab by dependencies.push.requestedTab.collectAsStateWithLifecycle()
    LaunchedEffect(requestedTab) {
        when (dependencies.push.takeTabRequest()) {
            PushRoute.Destination.WEEK -> navController.showTab(Tab.Week, WeekRoute)
            PushRoute.Destination.HOME -> navController.showTab(Tab.Home, HomeRoute)
            null -> Unit
        }
    }

    CompositionLocalProvider(LocalEditors provides editors) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            bottomBar = {
                NavigationBar {
                    TabItem.entries.forEach { tab ->
                        NavigationBarItem(
                            selected = tab.holds(screen),
                            onClick = { navController.selectTab(tab.route) },
                            icon = { Icon(tab.icon, contentDescription = null) },
                            label = { Text(stringResource(tab.label)) },
                            alwaysShowLabel = true,
                        )
                    }
                }
            },
        ) { innerPadding ->
            NavHost(
                navController = navController,
                startDestination = Tab.Home,
                // The bar's inset is spent here: a screen's own scaffold does not pad for it again.
                modifier = Modifier.padding(innerPadding).consumeWindowInsets(innerPadding),
            ) {
                navigation<Tab.Home>(startDestination = HomeRoute) {
                    composable<HomeRoute> { HomeScreen(onOpenDailyTotals = { navController.navigate(LogtimeDaysRoute) }) }
                    composable<LogtimeDaysRoute> { entry -> LogtimeDaysScreen(onBack = { navController.leave(entry) }) }
                }
                navigation<Tab.Week>(startDestination = WeekRoute) {
                    composable<WeekRoute> { WeekScreen(onOpenHistory = { navController.navigate(NotificationHistoryRoute) }) }
                    composable<NotificationHistoryRoute> { entry ->
                        NotificationHistoryScreen(onBack = { navController.leave(entry) })
                    }
                }
                composable<Tab.Upcoming> { UpcomingScreen() }
                navigation<Tab.Timetable>(startDestination = TimetableListRoute) {
                    composable<TimetableListRoute> {
                        TimetableListScreen(onOpenSet = { navController.navigate(TimetableSetRoute(it)) })
                    }
                    composable<TimetableSetRoute> { entry ->
                        TimetableSetScreen(
                            timetableId = entry.toRoute<TimetableSetRoute>().timetableId,
                            onBack = { navController.leave(entry) },
                            // With the editor that deleted it, when that is what is in front.
                            onGone = { navController.popBackStack<TimetableSetRoute>(inclusive = true) },
                        )
                    }
                }
                navigation<Tab.Settings>(startDestination = SettingsRoute) {
                    composable<SettingsRoute> {
                        SettingsScreen(
                            onOpenLeads = { navController.navigate(LeadsPickerRoute(it.name)) },
                            onOpenFeeds = { navController.navigate(FeedsRoute) },
                        )
                    }
                    composable<LeadsPickerRoute> { entry ->
                        LeadsPickerScreen(
                            kind = LeadsKind.valueOf(entry.toRoute<LeadsPickerRoute>().kind),
                            onBack = { navController.leave(entry) },
                        )
                    }
                    composable<FeedsRoute> { entry ->
                        FeedsScreen(
                            onBack = { navController.leave(entry) },
                            onCreate = { navController.navigate(FeedCreateRoute) },
                            onOpenFeed = { navController.navigate(FeedDetailRoute(it)) },
                        )
                    }
                    composable<FeedDetailRoute> { entry ->
                        FeedDetailScreen(
                            feedId = entry.toRoute<FeedDetailRoute>().feedId,
                            onBack = { navController.leave(entry) },
                            // Revoked here, or found gone by a reload: the screen leaves.
                            onGone = { navController.popBackStack<FeedDetailRoute>(inclusive = true) },
                        )
                    }
                }
                editorDestinations(navController, editors)
            }
        }
    }
}
