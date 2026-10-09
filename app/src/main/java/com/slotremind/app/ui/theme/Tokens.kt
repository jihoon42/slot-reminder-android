// design-lint: allow — the one file that spells colours out (docs/design.md §8.1, app-android.md §2).
package com.slotremind.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * The colours of docs/design.md §4.1 for one mode. Everything a screen draws that is not a Material colour role
 * comes from here, through [SlotRemindTheme.tokens]: the hex values never leave this file, so a new theme changes
 * the table in the document and the values below, not the code. Text, backgrounds and dividers use the Material
 * roles (`MaterialTheme.colorScheme`), which `Theme.kt` seeds from [accent], [onAccent] and [conflictBadge].
 */
@Immutable
class Tokens(
    /** Dark mode: the palette is read the other way round for outlines (design.md §4.1). */
    val isDark: Boolean,
    /** Buttons, selection, links, the circle behind today's date. */
    val accent: Color,
    /** Text and icons on an accent fill. */
    val onAccent: Color,
    /** The fill of an evaluation block. */
    val blockEvaluation: Color,
    /** A slot window's dashed outline and text; its fill is this colour at 8%. */
    val blockSlotWindow: Color,
    /** The outline of a personal event that has no colour of its own. */
    val blockEvent: Color,
    /** The fill of a class (or all-day chip) that has no colour of its own; the text on it is the Material `onSurface`. */
    val blockClassDefault: Color,
    /** The conflict badge and the current-time line. */
    val conflictBadge: Color,
)

/** One of the eight colours a class or event can have (design.md §4.1). */
@Immutable
class PaletteColor(
    /** What the server stores for it: the light value, `#RRGGBB`. */
    val hex: String,
    /** The fill in light mode. */
    val light: Color,
    /** The fill in dark mode. */
    val dark: Color,
)

/** `#RRGGBB` from the table in design.md §4.1 as an opaque colour. */
private fun rgb(hex: String): Color = Color(0xFF000000L or hex.removePrefix("#").toLong(16))

val LightTokens = Tokens(
    isDark = false,
    accent = rgb("#5856D6"),
    onAccent = rgb("#FFFFFF"),
    blockEvaluation = rgb("#5856D6"),
    blockSlotWindow = rgb("#5856D6"),
    blockEvent = rgb("#8E8E93"),
    blockClassDefault = rgb("#E5E5EA"),
    conflictBadge = rgb("#FF3B30"),
)

val DarkTokens = Tokens(
    isDark = true,
    accent = rgb("#7D7AFF"),
    onAccent = rgb("#000000"),
    blockEvaluation = rgb("#7D7AFF"),
    blockSlotWindow = rgb("#7D7AFF"),
    blockEvent = rgb("#8E8E93"),
    blockClassDefault = rgb("#2C2C2E"),
    conflictBadge = rgb("#FF453A"),
)

/** The palette in the order of design.md §4.1: rose, orange, amber, lime, green, teal, sky, pink. */
val Palette: List<PaletteColor> = listOf(
    PaletteColor(hex = "#FBD5DC", light = rgb("#FBD5DC"), dark = rgb("#6B2A36")),
    PaletteColor(hex = "#FFDCC2", light = rgb("#FFDCC2"), dark = rgb("#6E3B1C")),
    PaletteColor(hex = "#FBE7A6", light = rgb("#FBE7A6"), dark = rgb("#6A5519")),
    PaletteColor(hex = "#E1EFB5", light = rgb("#E1EFB5"), dark = rgb("#4A5A1F")),
    PaletteColor(hex = "#C6EBD2", light = rgb("#C6EBD2"), dark = rgb("#1F5A37")),
    PaletteColor(hex = "#BFE9E4", light = rgb("#BFE9E4"), dark = rgb("#1C5853")),
    PaletteColor(hex = "#C9E6F8", light = rgb("#C9E6F8"), dark = rgb("#1F4D6B")),
    PaletteColor(hex = "#F4D2EE", light = rgb("#F4D2EE"), dark = rgb("#5E2A57")),
)

/** The tokens of the current mode; [SlotRemindTheme] provides them. */
val LocalTokens = staticCompositionLocalOf<Tokens> { error("No Tokens: wrap the screen in SlotRemindTheme") }
