package com.slotremind.app.ui

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import com.slotremind.app.AppDependencies
import com.slotremind.app.services.AndroidFormatters
import com.slotremind.app.services.AndroidStrings
import com.slotremind.app.text.Formatters
import com.slotremind.app.text.Strings

/** The stores, for every screen (docs/app-android.md §2): provided once at the root. */
val LocalDependencies = staticCompositionLocalOf<AppDependencies> { error("no AppDependencies provided") }

/** The app's words and formats for the current configuration, for the pure functions the screens call. */
val LocalStrings = staticCompositionLocalOf<Strings> { error("no Strings provided") }
val LocalFormatters = staticCompositionLocalOf<Formatters> { error("no Formatters provided") }

/** Provides the words and formats of the current configuration; they change with the language and the 24-hour switch. */
@Composable
fun ProvideText(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val resources = LocalResources.current
    val strings = remember(resources) { AndroidStrings(resources) }
    val formatters = remember(configuration) {
        AndroidFormatters(configuration.locales[0], DateFormat.is24HourFormat(context))
    }
    CompositionLocalProvider(LocalStrings provides strings, LocalFormatters provides formatters, content = content)
}
