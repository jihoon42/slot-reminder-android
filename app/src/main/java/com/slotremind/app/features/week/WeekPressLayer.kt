package com.slotremind.app.features.week

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.slotremind.app.R
import com.slotremind.app.ui.LocalFormatters
import com.slotremind.app.ui.theme.AppIcons
import com.slotremind.app.ui.theme.SlotRemindTheme
import java.time.ZoneId

/**
 * The layer under the grid's blocks that takes a long press on an empty spot (docs/app-ios.md §4, app-android.md
 * §7): over the seven columns, as tall as the scrolling content. The platform's long press waits its half second
 * and gives up once the finger has moved past the touch slop, so a scroll or a swipe that starts here stays one;
 * a block over this layer takes its own touches, so nothing happens on one.
 *
 * @param onLongPress the quarter hour that was pressed; not called in the margins above and below the axis.
 */
@Composable
fun WeekPressLayer(metrics: WeekGridMetrics, onLongPress: (GridSlot) -> Unit, modifier: Modifier = Modifier) {
    val pressed by rememberUpdatedState(onLongPress)
    Box(
        modifier = modifier
            .padding(start = WeekGridMetrics.GUTTER_WIDTH.dp)
            .size(width = metrics.columnsWidth.dp, height = metrics.contentHeight.dp)
            .testTag("week.pressLayer")
            .pointerInput(metrics) {
                detectTapGestures(
                    onLongPress = { offset ->
                        metrics.slot(GridPoint(offset.x.toDp().value, offset.y.toDp().value))?.let { pressed(it) }
                    },
                )
            },
    )
}

/**
 * The hour-long placeholder on a pressed spot (design.md §5.10): a solid 2 dp outline in the accent colour over a
 * 20% fill of it, with a plus in the middle — not a slot window, which is dashed, lighter and named. TalkBack hears
 * where it is.
 */
@Composable
fun LongPressPlaceholder(slot: GridSlot, layout: WeekLayout, metrics: WeekGridMetrics, modifier: Modifier = Modifier) {
    val formatters = LocalFormatters.current
    val accent = SlotRemindTheme.tokens.accent
    val frame = metrics.placeholderFrame(slot)
    val shape = RoundedCornerShape(WeekGridMetrics.BLOCK_CORNER_RADIUS.dp)
    val description = WeekText.slotDescription(slot.start(layout), layout.zone, formatters)
    Box(
        modifier = modifier
            .offset(x = (WeekGridMetrics.GUTTER_WIDTH + frame.x).dp, y = frame.y.dp)
            .size(width = frame.width.dp, height = frame.height.dp)
            .background(accent.copy(alpha = WeekGridMetrics.PLACEHOLDER_FILL_OPACITY), shape)
            .border(WeekGridMetrics.PLACEHOLDER_BORDER_WIDTH.dp, accent, shape)
            .testTag("week.placeholder")
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(AppIcons.add, contentDescription = null, tint = accent, modifier = Modifier.size(PLUS_SIZE.dp))
    }
}

private const val PLUS_SIZE = 14

/**
 * What a pressed spot offers (docs/app-ios.md §4, app-android.md §3.2), as a bottom sheet headed by where the spot
 * is: an event there, a class in each timetable that applies on that day — or, when none does, a timetable to
 * make first. Closing it any other way is `Dismissed`.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LongPressMenuSheet(menu: LongPressMenu, zone: ZoneId, onChoice: (LongPressChoice) -> Unit) {
    ModalBottomSheet(
        onDismissRequest = { onChoice(LongPressChoice.Dismissed) },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        modifier = Modifier.testTag("week.menu"),
    ) {
        LongPressMenuContent(menu, zone, onChoice)
    }
}

/** The menu's content as values (design.md §6). */
@Composable
fun LongPressMenuContent(menu: LongPressMenu, zone: ZoneId, onChoice: (LongPressChoice) -> Unit, modifier: Modifier = Modifier) {
    val formatters = LocalFormatters.current
    Column(modifier = modifier.fillMaxWidth().padding(bottom = 16.dp)) {
        Text(
            text = WeekText.slotDescription(menu.start, zone, formatters),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).semantics { heading() },
        )
        MenuRow(AppIcons.event, stringResource(R.string.add_event), "week.menu.addEvent") { onChoice(LongPressChoice.AddEvent) }
        if (menu.timetables.isEmpty()) {
            MenuRow(AppIcons.timetable, stringResource(R.string.create_timetable), "week.menu.createTimetable") {
                onChoice(LongPressChoice.CreateTimetable)
            }
        } else {
            for (timetable in menu.timetables) {
                MenuRow(AppIcons.classOccurrence, stringResource(R.string.add_to, timetable.name), "week.menu.addTo.${timetable.id}") {
                    onChoice(LongPressChoice.AddClass(timetable))
                }
            }
        }
    }
}

@Composable
private fun MenuRow(icon: ImageVector, title: String, tag: String, onClick: () -> Unit) {
    ListItem(
        leadingContent = { Icon(icon, contentDescription = null) },
        headlineContent = { Text(title) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(role = Role.Button, onClick = onClick).testTag(tag),
    )
}
