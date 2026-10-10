// design-lint: allow — the one file that may set a font size (docs/app-android.md §3.5).
package com.slotremind.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp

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

/**
 * This style fixed against the font scale and set on lines `lineHeightDp` tall, the glyphs centred on them with
 * no padding above the first or below the last: what the grid's blocks need to hold two lines of `labelSmall` in
 * 30 dp (design.md §4.2, `WeekGridMetrics.TEXT_LINE_HEIGHT`).
 */
@Composable
@ReadOnlyComposable
fun TextStyle.fixedLines(lineHeightDp: Float): TextStyle {
    val density = LocalDensity.current
    return fixedScale().copy(
        lineHeight = with(density) { lineHeightDp.dp.toSp() },
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
        platformStyle = PlatformTextStyle(includeFontPadding = false),
    )
}

/**
 * Lets a one-line text shrink to `minimumScale` of this style's size when it does not fit — the week title beside
 * "Aujourd'hui" on a 360 dp bar (app-android.md §3.2; iOS `minimumScaleFactor(0.7)`). Never larger than the style.
 */
fun TextStyle.shrinkingAutoSize(minimumScale: Float = 0.7f): TextAutoSize =
    TextAutoSize.StepBased(minFontSize = (fontSize.value * minimumScale).sp, maxFontSize = fontSize, stepSize = 0.5.sp)

/** The same number of dp as the unit's sp, so the font scale has no say. */
private fun Density.fixed(unit: TextUnit): TextUnit = if (unit.isSpecified) unit.value.dp.toSp() else unit
