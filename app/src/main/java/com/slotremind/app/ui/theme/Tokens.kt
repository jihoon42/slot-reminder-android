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

// Class and event colours (design.md §4.1, §5.9) — the hex the server stores, read into a fill or an outline.

/** The palette entry stored as `hex`, whatever the case of its digits; null for any other text. */
fun paletteIndex(hex: String): Int? {
    val wanted = hex.uppercase()
    return Palette.indexOfFirst { it.hex == wanted }.takeIf { it >= 0 }
}

/** What the white text on a dark-mode class fill must reach; the palette's dark values are all above it. */
const val FILL_TEXT_CONTRAST = 7.0

/** What an outline must reach against the background (WCAG's figure for non-text marks). */
const val BORDER_CONTRAST = 3.0

/**
 * The fill of a class block or all-day chip for the colour the server stores (design.md §4.1). A palette value is
 * the palette's colour for the mode, so dark mode gets its dark value. Any other `#RRGGBB` (another client wrote it)
 * is used as it is in light mode and darkened in dark mode until the white text on it has 7:1, like the palette's
 * own dark values. null when there is no colour or it is not `#RRGGBB`: the caller uses [Tokens.blockClassDefault].
 */
fun classFill(hex: String?, isDark: Boolean): Rgb? {
    if (hex == null) return null
    paletteIndex(hex)?.let { index -> return Palette[index].let { if (isDark) it.darkRgb else it.lightRgb } }
    val rgb = Rgb.parse(hex) ?: return null
    return if (isDark) rgb.darkened(toLuminance = Rgb.luminanceBelow(Rgb.WHITE, FILL_TEXT_CONTRAST)) else rgb
}

/**
 * The outline of a personal event for the colour the server stores (design.md §5.9). A fill colour is too faint as a
 * 1.5 dp line, so a palette colour is drawn with the value of the opposite mode — the dark value in light mode, the
 * light value in dark mode — and any other `#RRGGBB` is moved until it has 3:1 against the background. null when
 * there is no colour or it is not `#RRGGBB`: the caller uses [Tokens.blockEvent].
 */
fun eventBorder(hex: String?, isDark: Boolean): Rgb? {
    if (hex == null) return null
    paletteIndex(hex)?.let { index -> return Palette[index].let { if (isDark) it.lightRgb else it.darkRgb } }
    val rgb = Rgb.parse(hex) ?: return null
    return if (isDark) {
        rgb.lightened(toLuminance = Rgb.luminanceAbove(Rgb.BLACK, BORDER_CONTRAST))
    } else {
        rgb.darkened(toLuminance = Rgb.luminanceBelow(Rgb.WHITE, BORDER_CONTRAST))
    }
}

/** [classFill] as a colour of this mode. */
fun Tokens.classColor(hex: String?): Color? = classFill(hex, isDark)?.toColor()

/** [eventBorder] as a colour of this mode. */
fun Tokens.eventBorderColor(hex: String?): Color? = eventBorder(hex, isDark)?.toColor()

/** The palette entry's values as numbers, for the arithmetic above. */
val PaletteColor.lightRgb: Rgb
    get() = Rgb(light.red.toDouble(), light.green.toDouble(), light.blue.toDouble())

val PaletteColor.darkRgb: Rgb
    get() = Rgb(dark.red.toDouble(), dark.green.toDouble(), dark.blue.toDouble())

/** An sRGB colour as three components in 0…1, with the WCAG arithmetic the corrections need. */
data class Rgb(val red: Double, val green: Double, val blue: Double) {
    /** WCAG 2 relative luminance: 0 for black, 1 for white. */
    val relativeLuminance: Double
        get() = 0.2126 * linear(red) + 0.7152 * linear(green) + 0.0722 * linear(blue)

    /** WCAG 2 contrast ratio, 1…21. */
    fun contrast(other: Rgb): Double {
        val lighter = maxOf(relativeLuminance, other.relativeLuminance)
        val darker = minOf(relativeLuminance, other.relativeLuminance)
        return (lighter + 0.05) / (darker + 0.05)
    }

    /** The same hue scaled towards black in linear light until its luminance is `toLuminance`; unchanged when it already is that dark. */
    fun darkened(toLuminance: Double): Rgb {
        val luminance = relativeLuminance
        if (luminance <= toLuminance || luminance <= 0) return this
        val scale = maxOf(toLuminance, 0.0) / luminance
        return Rgb(encoded(linear(red) * scale), encoded(linear(green) * scale), encoded(linear(blue) * scale))
    }

    /** The same hue mixed towards white in linear light until its luminance is `toLuminance`; unchanged when it already is that light. */
    fun lightened(toLuminance: Double): Rgb {
        val luminance = relativeLuminance
        if (luminance >= toLuminance || luminance >= 1) return this
        val mix = (minOf(toLuminance, 1.0) - luminance) / (1 - luminance)
        fun lift(component: Double): Double {
            val value = linear(component)
            return encoded(value + mix * (1 - value))
        }
        return Rgb(lift(red), lift(green), lift(blue))
    }

    fun toColor(): Color = Color(red.toFloat(), green.toFloat(), blue.toFloat())

    /** Whether two colours are the same to the eye (within one step of 8-bit). */
    fun isClose(other: Rgb): Boolean =
        kotlin.math.abs(red - other.red) < 0.002 && kotlin.math.abs(green - other.green) < 0.002 &&
            kotlin.math.abs(blue - other.blue) < 0.002

    companion object {
        val WHITE = Rgb(1.0, 1.0, 1.0)
        val BLACK = Rgb(0.0, 0.0, 0.0)

        /** `#RRGGBB` and nothing else — the spec's `^#[0-9A-Fa-f]{6}$`; null otherwise. */
        fun parse(hex: String): Rgb? {
            if (hex.length != 7 || hex[0] != '#') return null
            val digits = hex.substring(1)
            if (!digits.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
            val value = digits.toInt(16)
            return Rgb(((value shr 16) and 0xFF) / 255.0, ((value shr 8) and 0xFF) / 255.0, (value and 0xFF) / 255.0)
        }

        /** The luminance a colour may have at most to stand `ratio`:1 below `lighter`. */
        fun luminanceBelow(lighter: Rgb, ratio: Double): Double = (lighter.relativeLuminance + 0.05) / ratio - 0.05

        /** The luminance a colour must have at least to stand `ratio`:1 above `darker`. */
        fun luminanceAbove(darker: Rgb, ratio: Double): Double = ratio * (darker.relativeLuminance + 0.05) - 0.05

        /** sRGB component → linear light. */
        private fun linear(component: Double): Double =
            if (component <= 0.04045) component / 12.92 else Math.pow((component + 0.055) / 1.055, 2.4)

        /** Linear light → sRGB component. */
        private fun encoded(value: Double): Double {
            val clamped = value.coerceIn(0.0, 1.0)
            return if (clamped <= 0.0031308) clamped * 12.92 else 1.055 * Math.pow(clamped, 1 / 2.4) - 0.055
        }
    }
}
