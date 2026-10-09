package com.slotremind.app.features.timetable

import com.slotremind.app.ui.theme.Palette
import com.slotremind.app.ui.theme.paletteIndex

/**
 * The colour row's choice in the class and event editors (docs/app-ios.md §4, design.md §4.1): no colour — the kind's
 * default look — one of the palette's eight, or a `#RRGGBB` from elsewhere.
 */
sealed interface ColorChoice {
    /** No colour: the default fill of a class, the default outline of an event. */
    data object Standard : ColorChoice

    /** `Palette[index]`. */
    data class PaletteEntry(val index: Int) : ColorChoice

    /** A `#RRGGBB` that is not in the palette — another client stored it. Sent back as it came unless the user picks something else. */
    data class Other(val value: String) : ColorChoice

    /** What the server stores: the palette's light value (docs/design.md §4.1). */
    val hex: String?
        get() = when (this) {
            Standard -> null
            is PaletteEntry -> Palette.getOrNull(index)?.hex
            is Other -> value
        }

    companion object {
        fun of(hex: String?): ColorChoice {
            if (hex == null) return Standard
            return paletteIndex(hex)?.let(::PaletteEntry) ?: Other(hex)
        }
    }
}
