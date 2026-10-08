package com.slotremind.app

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.slotremind.app.ui.theme.AppIcons
import com.slotremind.app.ui.theme.SlotRemindTheme
import kotlinx.serialization.Serializable

/** The top-level destinations: the four tabs of docs/app-ios.md §4, as type-safe routes (app-android.md §2). */
sealed interface Tab {
    @Serializable
    data object Week : Tab

    @Serializable
    data object Upcoming : Tab

    @Serializable
    data object Timetable : Tab

    @Serializable
    data object Settings : Tab
}

/** What the bar shows for each tab, in the order of app-ios.md §4 (icons: app-android.md §3.4). */
private enum class TabItem(val route: Tab, @param:StringRes val label: Int, val icon: ImageVector) {
    WEEK(Tab.Week, R.string.week, AppIcons.week),
    UPCOMING(Tab.Upcoming, R.string.upcoming, AppIcons.upcoming),
    TIMETABLE(Tab.Timetable, R.string.timetable, AppIcons.timetable),
    SETTINGS(Tab.Settings, R.string.settings, AppIcons.settings),
}

/**
 * The four tabs — Week · Upcoming · Timetable · Settings — in a bottom `NavigationBar` with the labels always
 * shown (docs/app-android.md §3.2), each a top-level destination of one `NavHost`. The screens arrive in step 4;
 * until then each tab shows its name.
 */
@Composable
fun MainTabView() {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val destination = backStackEntry?.destination

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        bottomBar = {
            NavigationBar {
                TabItem.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = destination?.hierarchy?.any { it.hasRoute(tab.route::class) } == true,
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
            startDestination = Tab.Week,
            modifier = Modifier.padding(innerPadding),
        ) {
            composable<Tab.Week> { TabPlaceholder(R.string.week) }
            composable<Tab.Upcoming> { TabPlaceholder(R.string.upcoming) }
            composable<Tab.Timetable> { TabPlaceholder(R.string.timetable) }
            composable<Tab.Settings> { TabPlaceholder(R.string.settings) }
        }
    }
}

/** The tab's name, until its screen exists. */
@Composable
private fun TabPlaceholder(@StringRes label: Int) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text = stringResource(label), style = MaterialTheme.typography.titleLarge)
    }
}

@Preview(name = "Light")
@Preview(name = "Dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MainTabViewPreview() {
    SlotRemindTheme {
        MainTabView()
    }
}
