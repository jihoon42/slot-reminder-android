package com.slotremind.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable

/**
 * Material 3 with the colours of docs/design.md §4.1 (app-android.md §2): `primary` is the accent, `onPrimary`
 * what goes on it, `error` the conflict colour, the rest Material's defaults. Dynamic colour (Material You) is
 * off — "only 42 items are indigo" does not survive a wallpaper-picked scheme. The [Tokens] of the mode are
 * provided alongside for the screens that draw (the grid, the detail summary).
 */
@Composable
fun SlotRemindTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val tokens = if (darkTheme) DarkTokens else LightTokens
    val colorScheme = if (darkTheme) {
        darkColorScheme(primary = tokens.accent, onPrimary = tokens.onAccent, error = tokens.conflictBadge)
    } else {
        lightColorScheme(primary = tokens.accent, onPrimary = tokens.onAccent, error = tokens.conflictBadge)
    }

    CompositionLocalProvider(LocalTokens provides tokens) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = SlotRemindTypography,
            content = content,
        )
    }
}

/** What [SlotRemindTheme] provides beyond `MaterialTheme`. */
object SlotRemindTheme {
    /** The colours of the current mode (design.md §4.1). */
    val tokens: Tokens
        @Composable
        @ReadOnlyComposable
        get() = LocalTokens.current
}
