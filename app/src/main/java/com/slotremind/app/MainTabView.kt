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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.navigation.FloatingWindow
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
import com.slotremind.app.features.home.HomeScreen
import com.slotremind.app.features.home.LogtimeDaysScreen
import com.slotremind.app.features.settings.SettingsScreen
import com.slotremind.app.features.timetable.TimetableListScreen
import com.slotremind.app.features.timetable.TimetableSetScreen
import com.slotremind.app.features.upcoming.UpcomingScreen
import com.slotremind.app.features.week.WeekScreen
import com.slotremind.app.ui.LocalDependencies
import com.slotremind.app.ui.LocalEditors
import com.slotremind.app.ui.theme.AppIcons
import kotlinx.serialization.Serializable

/** The top-level destinations: the five tabs of docs/app-ios.md §4, as type-safe routes (app-android.md §2). */
sealed interface Tab {
    /** A graph (1.1): the home ([HomeRoute]) and, under it, the daily totals ([LogtimeDaysRoute]). */
    @Serializable
    data object Home : Tab

    @Serializable
    data object Week : Tab

    @Serializable
    data object Upcoming : Tab

    /** A graph: the list of sets ([TimetableListRoute]) and, under it, a set's screen ([TimetableSetRoute]). */
    @Serializable
    data object Timetable : Tab

    @Serializable
    data object Settings : Tab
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
 * totals under it and the Timetable tab a set's screen under its list. The editors are full-screen dialog
 * destinations of the same `NavHost`, over whichever tab asked for one (`LocalEditors`). The Settings tab has its
 * step-3 sections; the rest of it arrives with 4d.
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

    CompositionLocalProvider(LocalEditors provides editors) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            bottomBar = {
                NavigationBar {
                    TabItem.entries.forEach { tab ->
                        NavigationBarItem(
                            selected = tab.holds(screen),
                            onClick = {
                                navController.navigate(tab.route) {
                                    // One back stack per tab, kept while another tab is in front.
                                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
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
                    composable<LogtimeDaysRoute> { entry ->
                        LogtimeDaysScreen(
                            // Only from the screen itself: a second tap must not take the home too.
                            onBack = { if (navController.currentBackStackEntry?.id == entry.id) navController.popBackStack() },
                        )
                    }
                }
                composable<Tab.Week> { WeekScreen() }
                composable<Tab.Upcoming> { UpcomingScreen() }
                navigation<Tab.Timetable>(startDestination = TimetableListRoute) {
                    composable<TimetableListRoute> {
                        TimetableListScreen(onOpenSet = { navController.navigate(TimetableSetRoute(it)) })
                    }
                    composable<TimetableSetRoute> { entry ->
                        TimetableSetScreen(
                            timetableId = entry.toRoute<TimetableSetRoute>().timetableId,
                            onBack = {
                                // Only from the set's own screen: a second tap must not take the list too.
                                if (navController.currentBackStackEntry?.id == entry.id) navController.popBackStack()
                            },
                            // With the editor that deleted it, when that is what is in front.
                            onGone = { navController.popBackStack<TimetableSetRoute>(inclusive = true) },
                        )
                    }
                }
                composable<Tab.Settings> { SettingsScreen() }
                editorDestinations(navController, editors)
            }
        }
    }
}
