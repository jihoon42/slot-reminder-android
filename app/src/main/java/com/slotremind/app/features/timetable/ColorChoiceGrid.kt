package com.slotremind.app.features.timetable

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.slotremind.app.ui.LocalStrings
import com.slotremind.app.ui.theme.AppIcons
import com.slotremind.app.ui.theme.Palette
import com.slotremind.app.ui.theme.SlotRemindTheme

/**
 * The colours a class or an event can have, in two rows (docs/app-ios.md §4): no colour — the kind's default look —
 * and the palette's first four, then its other four under them. A circle is 28 dp in a touch target of 48 dp
 * (design.md §4.3, app-android.md §3.2); the chosen one carries a check mark, and TalkBack hears each by its
 * colour's name. A colour that is in neither row (another client stored it) leaves every circle unchecked.
 *
 * @param standardFill what the "no colour" circle shows: a class's default fill, or the outline colour of an event.
 */
@Composable
fun ColorChoiceGrid(
    selection: ColorChoice,
    onSelect: (ColorChoice) -> Unit,
    standardFill: Color,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Column(modifier = modifier.padding(horizontal = 8.dp).selectableGroup()) {
        Row {
            Swatch(ColorChoice.Standard, selection, standardFill, enabled, onSelect)
            for (index in 0 until PER_ROW) {
                Swatch(ColorChoice.PaletteEntry(index), selection, standardFill, enabled, onSelect)
            }
        }
        Row {
            // Under "no colour" there is nothing: the palette's eight stand together.
            Spacer(modifier = Modifier.size(TARGET_SIZE.dp))
            for (index in PER_ROW until Palette.size) {
                Swatch(ColorChoice.PaletteEntry(index), selection, standardFill, enabled, onSelect)
            }
        }
    }
}

@Composable
private fun Swatch(
    choice: ColorChoice,
    selection: ColorChoice,
    standardFill: Color,
    enabled: Boolean,
    onSelect: (ColorChoice) -> Unit,
) {
    val tokens = SlotRemindTheme.tokens
    val paletteIndex = (choice as? ColorChoice.PaletteEntry)?.index
    val fill = paletteIndex?.let { Palette[it] }?.let { if (tokens.isDark) it.dark else it.light } ?: standardFill
    val name = TimetableText.colorName(paletteIndex, LocalStrings.current)
    val isSelected = selection == choice
    Box(
        modifier = Modifier
            .size(TARGET_SIZE.dp)
            .selectable(selected = isSelected, enabled = enabled, role = Role.RadioButton, onClick = { onSelect(choice) })
            .semantics { contentDescription = name }
            .testTag("color.${paletteIndex ?: "standard"}"),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(CIRCLE_SIZE.dp)
                .background(fill, CircleShape)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (isSelected) {
                Icon(
                    AppIcons.selected,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(CHECK_SIZE.dp),
                )
            }
        }
    }
}

private const val PER_ROW = 4
private const val CIRCLE_SIZE = 28
private const val TARGET_SIZE = 48
private const val CHECK_SIZE = 18
