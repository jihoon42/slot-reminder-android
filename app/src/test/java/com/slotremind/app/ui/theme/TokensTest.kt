package com.slotremind.app.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * iOS `DesignTokensTests`: the colours of docs/design.md §4.1 as tables: the tokens hold the document's values, the
 * palette maps the hex the server stores to its entry, and every rendering rule reaches the contrast it promises
 * (§4.1, §5).
 */
class TokensTest {
    /** The palette's rows of design.md §4.1: light (what the server stores) and dark. */
    private val paletteTable = listOf(
        "#FBD5DC" to "#6B2A36", "#FFDCC2" to "#6E3B1C", "#FBE7A6" to "#6A5519", "#E1EFB5" to "#4A5A1F",
        "#C6EBD2" to "#1F5A37", "#BFE9E4" to "#1C5853", "#C9E6F8" to "#1F4D6B", "#F4D2EE" to "#5E2A57",
    )

    /** Colours no palette entry has: extremes, saturated primaries and a mid grey. */
    private val foreignHexes = listOf("#FFFFFF", "#000000", "#FF0000", "#00FF00", "#0000FF", "#FFFF00", "#808080", "#123456")

    private fun rgb(color: Color) = Rgb(color.red.toDouble(), color.green.toDouble(), color.blue.toDouble())

    private fun hex(text: String): Rgb = checkNotNull(Rgb.parse(text)) { text }

    private fun assertClose(message: String, expected: Rgb, actual: Rgb) {
        assertTrue("$message: expected $expected, was $actual", expected.isClose(actual))
    }

    // The tokens

    @Test
    fun everyNamedTokenHasTheValueOfDesignMd41InLightAndDark() {
        data class Case(val name: String, val light: Color, val dark: Color, val lightHex: String, val darkHex: String)
        val cases = listOf(
            Case("accent", LightTokens.accent, DarkTokens.accent, "#5856D6", "#7D7AFF"),
            Case("onAccent", LightTokens.onAccent, DarkTokens.onAccent, "#FFFFFF", "#000000"),
            Case("blockEvaluation", LightTokens.blockEvaluation, DarkTokens.blockEvaluation, "#5856D6", "#7D7AFF"),
            Case("blockSlotWindow", LightTokens.blockSlotWindow, DarkTokens.blockSlotWindow, "#5856D6", "#7D7AFF"),
            Case("blockEvent", LightTokens.blockEvent, DarkTokens.blockEvent, "#8E8E93", "#8E8E93"),
            Case("blockClassDefault", LightTokens.blockClassDefault, DarkTokens.blockClassDefault, "#E5E5EA", "#2C2C2E"),
            Case("conflictBadge", LightTokens.conflictBadge, DarkTokens.conflictBadge, "#FF3B30", "#FF453A"),
        )
        for (case in cases) {
            assertClose("${case.name}, light", hex(case.lightHex), rgb(case.light))
            assertClose("${case.name}, dark", hex(case.darkHex), rgb(case.dark))
        }
        assertTrue(!LightTokens.isDark && DarkTokens.isDark)
    }

    @Test
    fun thePaletteHasTheEightColoursOf41InOrderEachWithItsDarkValue() {
        assertEquals(paletteTable.map { it.first }, Palette.map { it.hex })
        for ((entry, row) in Palette.zip(paletteTable)) {
            assertClose(row.first, hex(row.first), rgb(entry.light))
            assertClose(row.second, hex(row.second), rgb(entry.dark))
        }
    }

    // Stored colours

    @Test
    fun aStoredPaletteHexIsFoundWhateverItsCaseAnythingElseIsNot() {
        assertEquals(6, paletteIndex("#C9E6F8"))
        assertEquals(6, paletteIndex("#c9e6f8"))
        assertEquals(0, paletteIndex("#FBD5DC"))
        assertEquals(7, paletteIndex("#F4D2EE"))
        assertNull(paletteIndex("#C9E6F9"))
        assertNull("the dark value is never stored", paletteIndex("#1F4D6B"))
        assertNull(paletteIndex("C9E6F8"))
    }

    @Test
    fun onlyRrggbbParses() {
        val cases: List<Pair<String, Rgb?>> = listOf(
            "#000000" to Rgb(0.0, 0.0, 0.0),
            "#FFFFFF" to Rgb(1.0, 1.0, 1.0),
            "#ff8000" to Rgb(1.0, 128.0 / 255, 0.0),
            "#12345" to null, "#1234567" to null, "123456" to null, "#12345G" to null, "#+12345" to null,
            "#-12345" to null, "# 12345" to null, "" to null, "#" to null, "#ＦＦＦＦＦＦ" to null,
        )
        for ((text, expected) in cases) {
            assertEquals(text, expected, Rgb.parse(text))
        }
    }

    @Test
    fun noColourAndAnUnreadableColourGiveNullSoTheCallerUsesItsDefaultToken() {
        assertNull(classFill(null, isDark = false))
        assertNull(classFill("blue", isDark = true))
        assertNull(eventBorder(null, isDark = false))
        assertNull(eventBorder("#12", isDark = true))
        assertNull(LightTokens.classColor(null))
        assertNull(DarkTokens.eventBorderColor("red"))
    }

    // Class fills

    @Test
    fun aPaletteHexFillsWithItsEntryTheStoredValueInLightThePalettesDarkValueInDark() {
        for ((light, dark) in paletteTable) {
            val lightValue = checkNotNull(classFill(light.lowercase(), isDark = false))
            val darkValue = checkNotNull(classFill(light.lowercase(), isDark = true))
            assertClose(light, hex(light), lightValue)
            assertClose(dark, hex(dark), darkValue)
            // §4.1: black text on the pastel, white text on the dark value.
            assertTrue(light, lightValue.contrast(Rgb.BLACK) >= 15)
            assertTrue(dark, darkValue.contrast(Rgb.WHITE) >= FILL_TEXT_CONTRAST)
        }
    }

    @Test
    fun aHexOutsideThePaletteFillsAsItIsInLightAndIsDarkenedInDarkUntilWhiteTextHas7To1() {
        for (text in foreignHexes) {
            val stored = hex(text)
            assertClose("$text light", stored, checkNotNull(classFill(text, isDark = false)))
            val darkValue = checkNotNull(classFill(text, isDark = true))
            assertTrue("$text dark: ${darkValue.contrast(Rgb.WHITE)}", darkValue.contrast(Rgb.WHITE) >= FILL_TEXT_CONTRAST - 0.001)
            if (stored.contrast(Rgb.WHITE) >= FILL_TEXT_CONTRAST) {
                assertClose("already dark enough: left alone", stored, darkValue)
            }
        }
    }

    // Event outlines

    @Test
    fun aPaletteHexOutlinesAnEventWithTheValueOfTheOppositeModeAt3To1OrMoreOnTheBackground() {
        for ((light, dark) in paletteTable) {
            val onLight = checkNotNull(eventBorder(light, isDark = false))
            val onDark = checkNotNull(eventBorder(light, isDark = true))
            assertClose("light mode draws the dark value", hex(dark), onLight)
            assertClose("dark mode draws the light value", hex(light), onDark)
            assertTrue("$light on a light background", onLight.contrast(Rgb.WHITE) >= BORDER_CONTRAST)
            assertTrue("$light on a dark background", onDark.contrast(Rgb.BLACK) >= BORDER_CONTRAST)
        }
    }

    @Test
    fun aHexOutsideThePaletteOutlinesAnEventAt3To1OrMoreOnEitherBackground() {
        for (text in foreignHexes) {
            val stored = hex(text)
            val onLight = checkNotNull(eventBorder(text, isDark = false))
            val onDark = checkNotNull(eventBorder(text, isDark = true))
            assertTrue("$text on white", onLight.contrast(Rgb.WHITE) >= BORDER_CONTRAST - 0.001)
            assertTrue("$text on black", onDark.contrast(Rgb.BLACK) >= BORDER_CONTRAST - 0.001)
            if (stored.contrast(Rgb.WHITE) >= BORDER_CONTRAST) assertClose("already visible on white: left alone", stored, onLight)
            if (stored.contrast(Rgb.BLACK) >= BORDER_CONTRAST) assertClose("already visible on black: left alone", stored, onDark)
        }
    }

    @Test
    fun theDefaultEventOutlineAndTheOtherSingleValueTokensKeepTheContrast41States() {
        assertTrue(rgb(LightTokens.blockEvent).contrast(Rgb.WHITE) >= BORDER_CONTRAST)
        assertTrue(rgb(DarkTokens.blockEvent).contrast(Rgb.BLACK) >= BORDER_CONTRAST)
        for (tokens in listOf(LightTokens, DarkTokens)) {
            // Small text needs 4.5:1: the accent as text on the background, and the text on an accent fill.
            val background = if (tokens.isDark) Rgb.BLACK else Rgb.WHITE
            assertTrue("accent on the background", rgb(tokens.accent).contrast(background) >= 4.5)
            assertTrue("text on the accent", rgb(tokens.accent).contrast(rgb(tokens.onAccent)) >= 4.5)
        }
        assertTrue(rgb(LightTokens.blockClassDefault).contrast(Rgb.BLACK) >= 4.5)
        assertTrue(rgb(DarkTokens.blockClassDefault).contrast(Rgb.WHITE) >= 4.5)
    }

    // Arithmetic

    @Test
    fun luminanceAndContrastFollowWcag2() {
        assertEquals(1.0, Rgb.WHITE.relativeLuminance, 0.0)
        assertEquals(0.0, Rgb.BLACK.relativeLuminance, 0.0)
        assertEquals(21.0, Rgb.WHITE.contrast(Rgb.BLACK), 0.0001)
        assertEquals("the lightest grey that passes AA on white", 4.54, hex("#767676").contrast(Rgb.WHITE), 0.01)
        assertEquals(0.1, Rgb.luminanceBelow(Rgb.WHITE, 7.0), 0.0001)
        assertEquals(0.1, Rgb.luminanceAbove(Rgb.BLACK, 3.0), 0.0001)
    }

    @Test
    fun darkeningAndLighteningLandOnTheRequestedLuminanceAndLeaveAColourThatIsAlreadyThereAlone() {
        val yellow = hex("#FFFF00")
        assertEquals(0.1, yellow.darkened(toLuminance = 0.1).relativeLuminance, 0.0001)
        assertEquals(yellow, yellow.darkened(toLuminance = 0.95))
        val blue = hex("#0000FF")
        assertEquals(0.1, blue.lightened(toLuminance = 0.1).relativeLuminance, 0.0001)
        assertEquals(blue, blue.lightened(toLuminance = 0.05))
        assertEquals(0.1, Rgb.BLACK.lightened(toLuminance = 0.1).relativeLuminance, 0.0001)
        assertEquals(Rgb.BLACK, Rgb.BLACK.darkened(toLuminance = 0.1))
    }
}
