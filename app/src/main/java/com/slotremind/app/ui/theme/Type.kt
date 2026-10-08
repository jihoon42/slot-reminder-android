// design-lint: allow — the one file that may set a font size (docs/app-android.md §3.5).
package com.slotremind.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified

/**
 * Material 3's type scale as it is; docs/app-android.md §3.5 maps design.md §4.2 onto it (grid text `labelSmall`,
 * upcoming rows `bodyLarge` / `bodyMedium`, detail sheet `titleLarge` / `titleMedium`). Nothing is overridden:
 * a screen names a style, never a size.
 */
val SlotRemindTypography = Typography()

/**
 * This style with its size fixed against the system font scale: the grid does not follow it (app-ios.md §8,
 * app-android.md §3.5), so the style's sp becomes the same number of dp.
 */
@Composable
@ReadOnlyComposable
fun TextStyle.fixedScale(): TextStyle {
    val density = LocalDensity.current
    return copy(fontSize = density.fixed(fontSize), lineHeight = density.fixed(lineHeight))
}

/** The same number of dp as the unit's sp, so the font scale has no say. */
private fun Density.fixed(unit: TextUnit): TextUnit = if (unit.isSpecified) unit.value.dp.toSp() else unit
