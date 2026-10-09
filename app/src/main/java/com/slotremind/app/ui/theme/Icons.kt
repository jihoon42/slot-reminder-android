package com.slotremind.app.ui.theme

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * The icons of docs/app-android.md §3.4 (design.md §4.4 → Material Symbols, outlined). A screen names a slot
 * here, never a symbol; the tabs are here now, the rest arrive with their screens (§11).
 */
object AppIcons {
    /** Tab: the weekly grid. */
    val week: ImageVector = Icons.Outlined.CalendarMonth

    /** Tab: the next days as a list. */
    val upcoming: ImageVector = Icons.AutoMirrored.Outlined.FormatListBulleted

    /** Tab: weekly class timetables. */
    val timetable: ImageVector = Icons.Outlined.GridOn

    /** Tab: notification and account settings. */
    val settings: ImageVector = Icons.Outlined.Settings
}
