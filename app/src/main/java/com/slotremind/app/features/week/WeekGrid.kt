package com.slotremind.app.features.week

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.slotremind.app.R
import com.slotremind.app.model.AgendaItem
import com.slotremind.app.ui.theme.SlotRemindTheme
import com.slotremind.app.ui.theme.fixedScale
import java.time.Instant

/**
 * The weekly grid (docs/design.md §4.3, §5; app-ios.md §7; app-android.md §7): seven columns from Monday, a header
 * with the weekday and date, the all-day strip when the week has all-day events, and a scrolling time axis at one
 * dp a minute with the blocks of `WeekLayout` on it. The view only draws: where things go is `WeekGridMetrics`,
 * what they say is `WeekText`, and both are tested without it.
 *
 * Text here stays at the default size whatever the font scale says (app-ios.md §8): a block is as tall as its
 * minutes, and two `labelSmall` lines are what 30 of them hold.
 *
 * @param now the current minute, as a `State` so that only today's circle and the current-time line are redrawn
 *   when it turns, not the blocks.
 * @param isLoaded whether the week of `layout` has been read, from the cache or the server: the first scroll
 *   position is applied again when it has (`WeekFirstScroll`).
 * @param scrollTrigger changes when the grid should scroll again: to `scrollMinute` when it is set, else to its
 *   first position (the Today button).
 * @param scrollMinute where `scrollTrigger` scrolls to when it is not the first position: the time a notification
 *   named (docs/app-ios.md §5.3), in minutes after midnight.
 * @param onRefresh pull to refresh, when the caller has something to reload.
 * @param pressedSlot the spot a long press is on: its placeholder is drawn there (design.md §5.10).
 * @param onLongPress a long press on an empty spot of the columns (docs/app-ios.md §4).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeekGrid(
    layout: WeekLayout,
    now: State<Instant>,
    isLoaded: Boolean,
    placeholder: WeekPlaceholder?,
    scrollTrigger: Int,
    scrollMinute: Int?,
    isRefreshing: Boolean,
    onRefresh: (() -> Unit)?,
    onSelect: (AgendaItem) -> Unit,
    modifier: Modifier = Modifier,
    pressedSlot: GridSlot? = null,
    onLongPress: (GridSlot) -> Unit = {},
) {
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val width = maxWidth
        val metrics = remember(width) { WeekGridMetrics(width = width.value) }
        Column(modifier = Modifier.fillMaxSize()) {
            // The header and the strip slide with the week, inside the columns area: the gutter stays put.
            WeekSlider(layout = layout, modifier = Modifier.gridColumns(metrics)) { week ->
                Column {
                    WeekHeader(week, metrics, now)
                    if (week.hasAllDayItems) {
                        AllDayStrip(week, metrics, onSelect)
                    }
                }
            }
            HorizontalDivider()
            Timeline(
                layout = layout,
                metrics = metrics,
                now = now,
                isLoaded = isLoaded,
                placeholder = placeholder,
                scrollTrigger = scrollTrigger,
                scrollMinute = scrollMinute,
                isRefreshing = isRefreshing,
                onRefresh = onRefresh,
                onSelect = onSelect,
                pressedSlot = pressedSlot,
                onLongPress = onLongPress,
                modifier = Modifier.fillMaxWidth().weight(1f),
            )
        }
    }
}

/** The columns area: past the gutter, as wide as the seven columns, cut there so a sliding week never crosses the axis. */
private fun Modifier.gridColumns(metrics: WeekGridMetrics): Modifier =
    padding(start = WeekGridMetrics.GUTTER_WIDTH.dp).width(metrics.columnsWidth.dp).clipToBounds()

/**
 * The part of the grid that belongs to one week, slid in from the side it was reached from when the week changes
 * (docs/app-ios.md §7): a later Monday comes in from the end, an earlier one from the start. A change inside the
 * same week — a quarter hour passing, the week arriving — is not a transition.
 */
@Composable
private fun WeekSlider(
    layout: WeekLayout,
    modifier: Modifier = Modifier,
    content: @Composable (WeekLayout) -> Unit,
) {
    AnimatedContent(
        targetState = layout,
        modifier = modifier,
        contentKey = { it.weekStart },
        transitionSpec = {
            val fromEnd = targetState.weekStart > initialState.weekStart
            (slideInHorizontally { if (fromEnd) it else -it } togetherWith slideOutHorizontally { if (fromEnd) -it else it })
                .using(SizeTransform(clip = true))
        },
        label = "week",
    ) { week ->
        content(week)
    }
}

// ---------------------------------------------------------------- Header and all-day strip

@Composable
private fun WeekHeader(layout: WeekLayout, metrics: WeekGridMetrics, now: State<Instant>) {
    // Today's column changes once a day: the header is redrawn then, not every minute.
    val today = remember(layout) { androidx.compose.runtime.derivedStateOf { WeekGridMetrics.todayIndex(layout, now.value) } }
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        for (day in layout.days) {
            WeekDayHeaderCell(
                day = day.start,
                isToday = day.index == today.value,
                zone = layout.zone,
                modifier = Modifier.width(metrics.columnWidth.dp),
            )
        }
    }
}

/** One row of 20 dp per all-day event of the busiest day, two at most (design.md §5.5). */
@Composable
private fun AllDayStrip(layout: WeekLayout, metrics: WeekGridMetrics, onSelect: (AgendaItem) -> Unit) {
    val height = (WeekGridMetrics.allDayRowCount(layout) * WeekGridMetrics.ALL_DAY_ROW_HEIGHT).dp
    Row(modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
        for (day in layout.days) {
            Column(modifier = Modifier.width(metrics.columnWidth.dp).height(height)) {
                val cells = remember(day.allDay) { WeekGridMetrics.allDayCells(day.allDay) }
                for (cell in cells) {
                    AllDayChip(cell = cell, zone = layout.zone, onSelect = onSelect)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Time axis

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Timeline(
    layout: WeekLayout,
    metrics: WeekGridMetrics,
    now: State<Instant>,
    isLoaded: Boolean,
    placeholder: WeekPlaceholder?,
    scrollTrigger: Int,
    scrollMinute: Int?,
    isRefreshing: Boolean,
    onRefresh: (() -> Unit)?,
    onSelect: (AgendaItem) -> Unit,
    pressedSlot: GridSlot?,
    onLongPress: (GridSlot) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val scrollState = rememberScrollState()
    // The first scroll position is for the first time the grid shows and for the first week that loads into it,
    // not for every return to its tab — nor after a process death, when the scroll position itself is restored.
    val firstScroll = rememberSaveable(saver = WeekFirstScrollSaver) { WeekFirstScroll() }

    /** Where `minute` has to be scrolled to, in pixels. */
    fun offsetOf(minute: Int): Int = with(density) { metrics.scrollOffset(minute).dp.roundToPx() }

    /** The first position as of now (design.md §5.6). */
    fun firstOffset(): Int = offsetOf(metrics.firstScrollMinute(WeekGridMetrics.nowMinute(layout, now.value)))

    LaunchedEffect(Unit) {
        if (firstScroll.appeared(isLoaded)) scrollState.scrollTo(firstOffset())
    }
    // The week arrived after the grid: its all-day strip has just taken its height from this area.
    LaunchedEffect(isLoaded) {
        if (firstScroll.loadedChanged(isLoaded)) scrollState.scrollTo(firstOffset())
    }
    LaunchedEffect(scrollTrigger) {
        if (scrollTrigger > 0) scrollState.animateScrollTo(scrollMinute?.let(::offsetOf) ?: firstOffset())
    }

    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = { onRefresh?.invoke() },
        modifier = modifier,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(scrollState)
                .testTag("week.grid"),
        ) {
            Box(modifier = Modifier.fillMaxWidth().height(metrics.contentHeight.dp)) {
                WeekGridLines(metrics, Modifier.fillMaxSize())
                // Under the blocks: a block takes its own touches, an empty spot's long press lands here.
                WeekPressLayer(metrics, onLongPress)
                WeekSlider(layout = layout, modifier = Modifier.gridColumns(metrics).height(metrics.contentHeight.dp)) { week ->
                    WeekBlocks(week, metrics, onSelect, Modifier.fillMaxSize())
                }
                if (pressedSlot != null) {
                    LongPressPlaceholder(pressedSlot, layout, metrics)
                }
                NowLine(layout, metrics, now)
            }
        }
        when (placeholder) {
            WeekPlaceholder.LOADING -> CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center).testTag("week.loading"),
            )
            WeekPlaceholder.EMPTY -> Text(
                text = stringResource(R.string.nothing_scheduled_this_week),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.Center).padding(16.dp).testTag("week.empty"),
            )
            null -> Unit
        }
    }
}

private val WeekFirstScrollSaver = listSaver<WeekFirstScroll, Boolean>(
    save = { listOf(it.hasAppeared, it.hasShownLoadedWeek) },
    restore = { WeekFirstScroll(hasAppeared = it[0], hasShownLoadedWeek = it[1]) },
)

/**
 * What does not move with the week: an hour line across the columns for every full hour with its label on the
 * time axis, short marks for the quarters at the edge of the axis, and the lines between the columns. Hairlines in
 * the outline colour; labels in `labelSmall` at the fixed size, as the locale counts hours (`HourCycle`).
 */
@Composable
private fun WeekGridLines(metrics: WeekGridMetrics, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val cycle = remember(configuration) { HourCycle.of(configuration.locales[0], DateFormat.is24HourFormat(context)) }
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelSmall.fixedScale()
    val labels = remember(cycle, style, measurer, metrics.axisStart, metrics.axisEnd) {
        (metrics.axisStart / 60..metrics.axisEnd / 60).map { hour -> measurer.measure(WeekText.hourLabel(hour, cycle), style) }
    }
    val lineColor = MaterialTheme.colorScheme.outlineVariant
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(modifier = modifier.clearAndSetSemantics {}) {
        val gutter = WeekGridMetrics.GUTTER_WIDTH.dp.toPx()
        val tick = WeekGridMetrics.TICK_LENGTH.dp.toPx()
        val labelGap = (2 * WeekGridMetrics.BLOCK_PADDING).dp.toPx()
        for (minute in metrics.axisStart..metrics.axisEnd step 15) {
            val y = metrics.y(minute).dp.toPx()
            if (minute % 60 == 0) {
                drawLine(lineColor, Offset(gutter, y), Offset(size.width, y), strokeWidth = Stroke.HairlineWidth)
                val label = labels[minute / 60 - metrics.axisStart / 60]
                drawText(
                    textLayoutResult = label,
                    color = labelColor,
                    topLeft = Offset(gutter - labelGap - label.size.width, y - label.size.height / 2),
                )
            } else {
                drawLine(lineColor, Offset(gutter - tick, y), Offset(gutter, y), strokeWidth = Stroke.HairlineWidth)
            }
        }
        for (day in 0 until 7) {
            val x = gutter + metrics.columnX(day).dp.toPx()
            drawLine(lineColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = Stroke.HairlineWidth)
        }
    }
}

/**
 * Today's column only: a 1 dp line in the conflict colour with a 6 dp dot on the column's leading edge
 * (design.md §5.4). The one thing of the time axis that reads the minute.
 */
@Composable
private fun NowLine(layout: WeekLayout, metrics: WeekGridMetrics, now: State<Instant>) {
    val instant = now.value
    val today = WeekGridMetrics.todayIndex(layout, instant) ?: return
    val minute = WeekGridMetrics.nowMinute(layout, instant) ?: return
    if (!metrics.showsNowLine(minute)) return
    val tokens = SlotRemindTheme.tokens
    val dot = WeekGridMetrics.NOW_DOT_SIZE
    Box(
        modifier = Modifier
            .offset(
                x = (WeekGridMetrics.GUTTER_WIDTH + metrics.columnX(today) - dot / 2).dp,
                y = (metrics.y(minute) - dot / 2).dp,
            )
            .size(width = (metrics.columnWidth + dot / 2).dp, height = dot.dp)
            .drawBehind {
                val middle = size.height / 2
                drawLine(
                    tokens.conflictBadge,
                    Offset(middle, middle),
                    Offset(size.width, middle),
                    strokeWidth = WeekGridMetrics.NOW_LINE_WIDTH.dp.toPx(),
                )
                drawCircle(tokens.conflictBadge, radius = middle, center = Offset(middle, middle))
            }
            .clearAndSetSemantics {},
    )
}
