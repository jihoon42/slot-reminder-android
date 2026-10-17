package com.slotremind.app.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Test
import org.w3c.dom.Element

/**
 * The widget's colour resources (`res/values/tokens.xml`, `res/values-night/tokens.xml`; app-android.md §3.3 "위젯")
 * say what the Kotlin says: the accent and the conflict badge of [LightTokens] and [DarkTokens], and the background
 * of the Material 3 scheme `SlotRemindTheme` draws behind every screen. A RemoteViews layout cannot read the Kotlin,
 * so the values are spelled twice; this keeps the second copy honest.
 */
class WidgetTokensTest {
    private fun colors(folder: String): Map<String, Color> {
        val file = listOf("src/main/res", "app/src/main/res").map { File(it, "$folder/tokens.xml") }.first { it.isFile }
        val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement
        return (0 until root.childNodes.length).mapNotNull { root.childNodes.item(it) as? Element }
            .filter { it.tagName == "color" }
            .associate { element ->
                val hex = element.textContent.trim()
                check(hex.length == 9 && hex[0] == '#') { "$file: ${element.getAttribute("name")} is not #AARRGGBB" }
                element.getAttribute("name") to Color(hex.substring(1).toLong(16))
            }
    }

    @Test
    fun theWidgetsColourResourcesAreTheTokensAndTheThemeBackgroundOfTheirMode() {
        val light = colors("values")
        val dark = colors("values-night")
        assertEquals(setOf("widget_background", "widget_accent", "widget_conflict_badge"), light.keys)
        assertEquals(light.keys, dark.keys)

        assertEquals(LightTokens.accent, light["widget_accent"])
        assertEquals(LightTokens.conflictBadge, light["widget_conflict_badge"])
        assertEquals(lightColorScheme().background, light["widget_background"])

        assertEquals(DarkTokens.accent, dark["widget_accent"])
        assertEquals(DarkTokens.conflictBadge, dark["widget_conflict_badge"])
        assertEquals(darkColorScheme().background, dark["widget_background"])
    }
}
