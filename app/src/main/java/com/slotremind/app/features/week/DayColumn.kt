package com.slotremind.app.features.week

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.slotremind.app.R
import com.slotremind.app.model.AgendaItem
import com.slotremind.app.model.ClassOccurrence
import com.slotremind.app.model.Evaluation
import com.slotremind.app.model.PersonalEvent
import com.slotremind.app.model.SlotWindow
import com.slotremind.app.model.displayTitle
import com.slotremind.app.ui.LocalFormatters
import com.slotremind.app.ui.LocalStrings
import com.slotremind.app.ui.theme.AppIcons
import com.slotremind.app.ui.theme.SlotRemindTheme
import com.slotremind.app.ui.theme.classColor
import com.slotremind.app.ui.theme.eventBorderColor
import com.slotremind.app.ui.theme.fixedLines
import com.slotremind.app.ui.theme.fixedScale
import java.time.Instant
import java.time.ZoneId

/*
 * The things of one column (docs/design.md §5), placed by `WeekGridMetrics` and worded by `WeekText`: the blocks
 * of a day, the header cell over it, the chips of its all-day events. Nothing here computes a position or a
 * sentence (app-android.md §7).
 */

/**
 * The blocks of a week in the columns area, each a button whose frame is the touch target — at least 48 dp tall
 * (§4.3) — with the drawn block centred in it. A `Layout` rather than offsets: the frames come from the metrics
 * once, and the children are placed where they say, 42 items over the rest (`zIndex`).
 */
@Composable
fun WeekBlocks(layout: WeekLayout, metrics: WeekGridMetrics, onSelect: (AgendaItem) -> Unit, modifier: Modifier = Modifier) {
    val placed = remember(layout, metrics) {
        layout.days.flatMap { it.blocks }.map { block -> PlacedBlock(block, metrics.frame(block), metrics) }
    }
    Layout(
        content = {
            for (placement in placed) {
                WeekBlockButton(placement, layout.zone, onSelect)
            }
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val placeables = measurables.mapIndexed { index, measurable ->
            val target = placed[index].tapFrame
            measurable.measure(Constraints.fixed(target.width.dp.roundToPx(), target.height.dp.roundToPx()))
        }
        layout(constraints.maxWidth, constraints.maxHeight) {
            placeables.forEachIndexed { index, placeable ->
                val placement = placed[index]
                placeable.placeRelative(
                    x = placement.tapFrame.x.dp.roundToPx(),
                    y = placement.tapFrame.y.dp.roundToPx(),
                    zIndex = WeekGridMetrics.zIndex(placement.block),
                )
            }
        }
    }
}

/** A block with where it is drawn and where it takes touches, from the metrics. */
private class PlacedBlock(val block: WeekLayout.Block, val frame: Frame, metrics: WeekGridMetrics) {
    val tapFrame: Frame = WeekGridMetrics.tapFrame(frame)
    val badgeOverhang: Float = metrics.conflictBadgeOverhang(frame)
}

@Composable
private fun WeekBlockButton(placement: PlacedBlock, zone: ZoneId, onSelect: (AgendaItem) -> Unit) {
    val strings = LocalStrings.current
    val formatters = LocalFormatters.current
    val item = placement.block.item
    val label = remember(item, zone, strings, formatters) { WeekText.accessibilityLabel(item, zone, strings, formatters) }
    Box(
        modifier = Modifier
            .testTag("week.block.${placement.block.id}")
            .clickable { onSelect(item) }
            .clearAndSetSemantics {
                contentDescription = label
                role = Role.Button
            },
        contentAlignment = Alignment.Center,
    ) {
        WeekBlockView(placement.block, placement.frame.width, placement.frame.height, placement.badgeOverhang)
    }
}

/**
 * One block as design.md §5 draws its kind: a class is a fill in its colour, an evaluation an accent fill, a slot
 * window a dashed outline over an 8% tint (open, not booked), a personal event an outline. Text is `labelSmall`
 * at the fixed size, one or two lines by the block's height (§4.2). A block cut at midnight has square corners
 * on the cut side. The badge of a conflict sticks out of the top trailing corner.
 */
@Composable
fun WeekBlockView(block: WeekLayout.Block, width: Float, height: Float, badgeOverhang: Float) {
    val tokens = SlotRemindTheme.tokens
    val surface = MaterialTheme.colorScheme.surface
    val corner = WeekGridMetrics.BLOCK_CORNER_RADIUS.dp
    val top = if (block.isContinuation) 0.dp else corner
    val bottom = if (block.continues) 0.dp else corner
    val shape = RoundedCornerShape(topStart = top, topEnd = top, bottomEnd = bottom, bottomStart = bottom)
    Box(modifier = Modifier.size(width.dp, height.dp)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(shape)
                .drawBehind {
                    when (val item = block.item) {
                        is ClassOccurrence -> drawRect(tokens.classColor(item.color) ?: tokens.blockClassDefault)
                        is Evaluation -> drawRect(tokens.blockEvaluation)
                        is SlotWindow -> {
                            // Opaque under the tint: the text of a class below must not show through next to this block's own.
                            drawRect(surface)
                            drawRect(tokens.blockSlotWindow.copy(alpha = WeekGridMetrics.SLOT_WINDOW_FILL_OPACITY))
                            insideStroke(
                                shape, tokens.blockSlotWindow, WeekGridMetrics.SLOT_WINDOW_BORDER_WIDTH.dp,
                                PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 2.dp.toPx())),
                            )
                        }
                        is PersonalEvent -> {
                            drawRect(surface)
                            insideStroke(shape, tokens.eventBorderColor(item.color) ?: tokens.blockEvent, WeekGridMetrics.EVENT_BORDER_WIDTH.dp)
                        }
                    }
                },
        ) {
            BlockText(block, width, height)
        }
        if (block.hasConflict) {
            ConflictBadge(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = badgeOverhang.dp, y = -WeekGridMetrics.CONFLICT_BADGE_OVERHANG.dp),
            )
        }
    }
}

/** A stroke that stays inside the shape, as iOS's `strokeBorder` does: the outline is drawn inset by half the width. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.insideStroke(
    shape: Shape,
    color: Color,
    width: Dp,
    pathEffect: PathEffect? = null,
) {
    val stroke = width.toPx()
    val inner = Size(size.width - stroke, size.height - stroke)
    val outline = shape.createOutline(inner, layoutDirection, this)
    translate(stroke / 2, stroke / 2) {
        drawOutline(outline, color, style = Stroke(width = stroke, pathEffect = pathEffect))
    }
}

@Composable
private fun BlockText(block: WeekLayout.Block, width: Float, height: Float) {
    val lines = WeekGridMetrics.textLineCount(height)
    if (lines == 0) return
    val strings = LocalStrings.current
    val tokens = SlotRemindTheme.tokens
    val label = remember(block.item, strings) { WeekText.blockLabel(block.item, strings) }
    val clips = WeekGridMetrics.clipsText(width)
    val color = when (block.kind) {
        AgendaItem.Kind.CLASS_OCCURRENCE, AgendaItem.Kind.EVENT -> MaterialTheme.colorScheme.onSurface
        AgendaItem.Kind.EVALUATION -> tokens.onAccent
        AgendaItem.Kind.SLOT_WINDOW -> tokens.blockSlotWindow
    }
    val style = MaterialTheme.typography.labelSmall.fixedLines(WeekGridMetrics.TEXT_LINE_HEIGHT)
    Column(
        modifier = Modifier
            .padding(start = WeekGridMetrics.BLOCK_PADDING.dp, top = WeekGridMetrics.textTopPadding(height, lines).dp)
            .width(maxOf(width - 2 * WeekGridMetrics.BLOCK_PADDING, 0f).dp)
            .clipToBounds(),
    ) {
        // Without a second line of its own the title may use both (fr "Créneau ouvert").
        val titleLines = if (label.subtitle == null) lines else 1
        BlockLine(label.title, style, FontWeight.SemiBold, color, titleLines, clips)
        if (lines == 2 && label.subtitle != null) {
            BlockLine(label.subtitle, style, FontWeight.Normal, color, 1, clips)
        }
    }
}

/**
 * One line of the block's text: cut with an ellipsis, or — in a lane too narrow for a letter and an ellipsis —
 * simply cut off where the block ends.
 */
@Composable
private fun BlockLine(
    text: String,
    style: androidx.compose.ui.text.TextStyle,
    weight: FontWeight,
    color: Color,
    maxLines: Int,
    clips: Boolean,
) {
    Text(
        text = text,
        style = style,
        fontWeight = weight,
        color = color,
        maxLines = if (clips) 1 else maxLines,
        softWrap = !clips,
        overflow = if (clips) TextOverflow.Clip else TextOverflow.Ellipsis,
    )
}

/**
 * The mark on a 42 item that the server found overlapping a class or event (design.md §5.3): a 14 dp circle in
 * the conflict colour with a white exclamation mark. TalkBack hears the conflict in the block's label instead.
 */
@Composable
fun ConflictBadge(modifier: Modifier = Modifier) {
    val tokens = SlotRemindTheme.tokens
    Box(
        modifier = modifier
            .size(WeekGridMetrics.CONFLICT_BADGE_SIZE.dp)
            .clip(CircleShape)
            .drawBehind { drawRect(tokens.conflictBadge) }
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        // White in both modes (design.md §5.3): the badge is the one fill that never changes.
        Icon(AppIcons.conflictMark, contentDescription = null, tint = Color.White, modifier = Modifier.size(10.dp))
    }
}

/**
 * The weekday over a column and the day of the month under it; today's number sits in an 18 dp accent circle
 * (design.md §5.4). Grid text: the fixed size.
 */
@Composable
fun WeekDayHeaderCell(day: Instant, isToday: Boolean, zone: ZoneId, modifier: Modifier = Modifier) {
    val formatters = LocalFormatters.current
    val tokens = SlotRemindTheme.tokens
    val description = remember(day, zone, formatters) { WeekText.dayDescription(day, zone, formatters) }
    val weekday = remember(day, zone, formatters) { WeekText.weekdayLabel(day, zone, formatters) }
    Column(
        modifier = modifier
            .semantics(mergeDescendants = true) {
                contentDescription = description
                heading()
                if (isToday) selected = true
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = weekday,
            style = MaterialTheme.typography.labelSmall.fixedScale(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        Box(
            modifier = Modifier
                .padding(top = 2.dp)
                .size(WeekGridMetrics.TODAY_CIRCLE_SIZE.dp)
                .clip(CircleShape)
                .drawBehind { if (isToday) drawRect(tokens.accent) },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = WeekText.dayNumber(day, zone).toString(),
                style = MaterialTheme.typography.labelMedium.fixedScale(),
                color = if (isToday) tokens.onAccent else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
        }
    }
}

/**
 * One cell of the all-day strip: an event as a chip in its colour, or `+n` for the ones without a row
 * (design.md §5.5). The chip is a fill, like a class. A chip is 20 dp tall and a button: Compose extends the touch
 * area of a small button to the 48 dp minimum by itself, over the header above (which takes no touches) and the
 * gap below — iOS reached up over the header by hand. `+n` is not a button (design.md §10).
 */
@Composable
fun AllDayChip(cell: AllDayCell, zone: ZoneId, onSelect: (AgendaItem) -> Unit, modifier: Modifier = Modifier) {
    val tokens = SlotRemindTheme.tokens
    val strings = LocalStrings.current
    val formatters = LocalFormatters.current
    Box(modifier = modifier.fillMaxWidth().height(WeekGridMetrics.ALL_DAY_ROW_HEIGHT.dp)) {
        when (cell) {
            is AllDayCell.Item -> {
                val item = cell.item
                val label = remember(item, zone, strings, formatters) { WeekText.accessibilityLabel(item, zone, strings, formatters) }
                Box(
                    modifier = Modifier
                        .testTag("week.allDay.${item.key}")
                        .clickable { onSelect(item) }
                        .clearAndSetSemantics {
                            contentDescription = label
                            role = Role.Button
                        },
                ) {
                    ChipLabel(item.displayTitle(strings), tokens.classColor(item.color) ?: tokens.blockClassDefault)
                }
            }
            is AllDayCell.More -> {
                val description = pluralStringResource(R.plurals.more_all_day_events, cell.count, cell.count)
                Box(modifier = Modifier.semantics { contentDescription = description }) {
                    ChipLabel(stringResource(R.string.plus_count, cell.count), tokens.blockClassDefault)
                }
            }
        }
    }
}

@Composable
private fun ChipLabel(text: String, fill: Color) {
    Box(
        modifier = Modifier
            .padding(end = WeekGridMetrics.COLUMN_GAP.dp)
            .fillMaxWidth()
            .height((WeekGridMetrics.ALL_DAY_ROW_HEIGHT - 2).dp)
            .clip(RoundedCornerShape(WeekGridMetrics.BLOCK_CORNER_RADIUS.dp))
            .drawBehind { drawRect(fill) }
            .padding(horizontal = WeekGridMetrics.BLOCK_PADDING.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.fixedScale(),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
