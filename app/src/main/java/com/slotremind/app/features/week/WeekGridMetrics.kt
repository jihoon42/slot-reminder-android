package com.slotremind.app.features.week

import com.slotremind.app.model.AgendaItem
import com.slotremind.app.model.TimeRules
import java.time.Instant

/** A point of the grid, in dp: x from Monday's leading edge, y from the top of the scrolling content. */
data class GridPoint(val x: Float, val y: Float)

/** Where something is drawn, in dp. */
data class Frame(val x: Float, val y: Float, val width: Float, val height: Float) {
    val maxX: Float
        get() = x + width

    val maxY: Float
        get() = y + height

    val midX: Float
        get() = x + width / 2

    val midY: Float
        get() = y + height / 2
}

/** One cell of a day in the all-day strip. */
sealed interface AllDayCell {
    data class Item(val item: AgendaItem) : AllDayCell

    /** `+n`: that many all-day events have no row of their own. */
    data class More(val count: Int) : AllDayCell

    val id: String
        get() = when (this) {
            is Item -> item.key
            is More -> "more"
        }
}

/**
 * The weekly grid's measurements (docs/design.md §4.3, §5; app-android.md §7) and the arithmetic that places things
 * with them. Pure, so the drawing rules are tested without a screen. The vertical unit is `WeekLayout`'s: one minute,
 * one dp. Every length is a dp value as a `Float`; the view puts `.dp` on it.
 */
data class WeekGridMetrics(
    /** The whole grid's width, time axis included. */
    val width: Float,
    /** Minutes after midnight at the top and bottom of the time axis (`WeekLayout.AXIS_START`, `AXIS_END`). */
    val axisStart: Int = WeekLayout.AXIS_START,
    val axisEnd: Int = WeekLayout.AXIS_END,
) {
    // Columns and the axis

    /** `(width − 34) / 7`: about 46.6 dp on a 360 dp screen, 48.7 on 375. */
    val columnWidth: Float
        get() = maxOf((width - GUTTER_WIDTH) / 7, 0f)

    /** The seven columns together: the area blocks are placed in. */
    val columnsWidth: Float
        get() = columnWidth * 7

    /** The scrolling content's height: the axis with a margin at each end. */
    val contentHeight: Float
        get() = (axisEnd - axisStart) + 2 * VERTICAL_MARGIN

    /** Where a minute of the day is, from the top of the scrolling content. */
    fun y(minute: Int): Float = VERTICAL_MARGIN + (minute - axisStart)

    /** The leading edge of a day's column, from the leading edge of Monday's. */
    fun columnX(dayIndex: Int): Float = dayIndex * columnWidth

    // A pressed spot

    /**
     * The slot under a point of the columns area: the column it is in, and the quarter hour at or before its
     * minute. null in the margins above and below the axis, where there is no time.
     */
    fun slot(at: GridPoint): GridSlot? {
        if (columnWidth <= 0f) return null
        val dayIndex = kotlin.math.floor(at.x / columnWidth).toInt().coerceIn(0, 6)
        val minute = axisStart + kotlin.math.floor(at.y - VERTICAL_MARGIN).toInt()
        if (minute < axisStart || minute >= axisEnd) return null
        return GridSlot(dayIndex = dayIndex, minute = minute - minute % QuarterHourStep)
    }

    /** Where the placeholder of a pressed slot is drawn: its column, from the slot for an hour, cut where the axis ends. */
    fun placeholderFrame(slot: GridSlot): Frame = Frame(
        x = columnX(slot.dayIndex),
        y = y(slot.minute),
        width = maxOf(columnWidth - COLUMN_GAP, 0f),
        height = maxOf(minOf(GridSlot.EVENT_MINUTES, axisEnd - slot.minute), 0).toFloat(),
    )

    // Blocks

    /** Whether `laneCount` lanes fit side by side in one column at the minimum width or more. */
    fun splitsLanes(laneCount: Int): Boolean =
        laneCount > 1 && (columnWidth - COLUMN_GAP) / laneCount >= MINIMUM_LANE_WIDTH

    /**
     * Where a block is drawn, in the columns area (x from Monday's leading edge, y from the top of the content).
     *
     * A 42 item sits 2 dp inside its column on both sides, over whatever is there (§5.3). Classes and events that
     * overlap share the column in lanes while a lane keeps 20 dp; below that they are drawn over each other, each
     * lane 2 dp further in than the one before. The height is the time, never adjusted.
     */
    fun frame(block: WeekLayout.Block): Frame {
        val usable = maxOf(columnWidth - COLUMN_GAP, 0f)
        var x = 0f
        var blockWidth = usable
        if (block.isOverlay) {
            x = OVERLAY_INSET
            blockWidth = usable - 2 * OVERLAY_INSET
        } else if (block.laneCount > 1) {
            if (splitsLanes(block.laneCount)) {
                val laneWidth = usable / block.laneCount
                x = block.lane * laneWidth
                blockWidth = laneWidth - (if (block.lane < block.laneCount - 1) COLUMN_GAP else 0f)
            } else {
                val deepest = maxOf((usable - MINIMUM_LANE_WIDTH) / 2, 0f)
                x = minOf(block.lane * OVERLAY_INSET, deepest)
                blockWidth = usable - 2 * x
            }
        }
        return Frame(
            x = columnX(block.dayIndex) + x,
            y = y(block.yStart),
            width = maxOf(blockWidth, 0f),
            height = block.height.toFloat(),
        )
    }

    /**
     * How far the conflict badge sticks out past a block's trailing edge: 4 dp, less in Sunday's column so that it
     * stays on the screen.
     */
    fun conflictBadgeOverhang(frame: Frame): Float = maxOf(minOf(CONFLICT_BADGE_OVERHANG, columnsWidth - frame.maxX), 0f)

    // Now

    /** Whether the current-time line is drawn for this minute: only while it is on the axis (§5.4). */
    fun showsNowLine(minute: Int): Boolean = minute in axisStart..axisEnd

    /**
     * The minute the grid first shows at its top (§5.6): an hour before now when today is in the week (00:00 at the
     * earliest), 08:00 in any other week. `nowMinute` is null for a week without today.
     */
    fun firstScrollMinute(nowMinute: Int?): Int {
        val minute = if (nowMinute != null) nowMinute - 60 else OTHER_WEEK_FIRST_MINUTE
        return minute.coerceIn(axisStart, axisEnd)
    }

    /** How far down the content `minute` is when it should sit at the top of the viewport, the margin above it still showing. */
    fun scrollOffset(minute: Int): Float = maxOf(minute - axisStart, 0).toFloat()

    companion object {
        // design.md §4.3 and §5

        /** The time axis on the leading side. */
        const val GUTTER_WIDTH = 34f
        const val BLOCK_CORNER_RADIUS = 4f
        const val BLOCK_PADDING = 3f

        /** How far a 42 item sits inside its column on each side, and the step of a cascade (§5.3). */
        const val OVERLAY_INSET = 2f

        /** A lane narrower than this holds no text: the lanes are then drawn over each other instead (§5.3). */
        const val MINIMUM_LANE_WIDTH = 20f

        /** A block is at least this tall to the finger, whatever its drawn height (Material's 48 dp, app-android.md §3.2). */
        const val MINIMUM_TAP_HEIGHT = 48f
        const val ALL_DAY_ROW_HEIGHT = 20f
        const val MAXIMUM_ALL_DAY_ROWS = 2
        const val CONFLICT_BADGE_SIZE = 14f

        /** The badge sticks out of the block's top trailing corner by this much. */
        const val CONFLICT_BADGE_OVERHANG = 4f
        const val NOW_LINE_WIDTH = 1f
        const val NOW_DOT_SIZE = 6f
        const val TODAY_CIRCLE_SIZE = 18f
        const val EVENT_BORDER_WIDTH = 1.5f
        const val SLOT_WINDOW_BORDER_WIDTH = 1f
        const val SLOT_WINDOW_FILL_OPACITY = 0.08f

        /** A block this tall shows one line of text, and two from [TWO_LINE_HEIGHT] (§4.2). */
        const val ONE_LINE_HEIGHT = 15f
        const val TWO_LINE_HEIGHT = 30f

        /** The placeholder a long press puts on an empty spot (§5.10): a solid accent outline over a light accent fill. */
        const val PLACEHOLDER_BORDER_WIDTH = 2f
        const val PLACEHOLDER_FILL_OPACITY = 0.2f

        // What drawing needed beyond the document

        /** `labelSmall` at the fixed size is 11 dp on a 13 dp line; the grid stays at that size (app-android.md §3.5). */
        const val TEXT_LINE_HEIGHT = 13f

        /** Keeps the blocks of neighbouring columns and lanes apart. */
        const val COLUMN_GAP = 1f

        /** Room above the first hour line and below the last, for the hour label and a conflict badge. */
        const val VERTICAL_MARGIN = 8f

        /** The quarter-hour marks at the edge of the time axis. */
        const val TICK_LENGTH = 4f

        /**
         * Text narrower than this is cut off at the edge instead of ending in an ellipsis: in the 17 dp a 24 dp lane
         * leaves, "N…" does not fit and a lone "…" says nothing.
         */
        const val MINIMUM_ELLIPSIS_WIDTH = 28f

        /** Where a week without today opens: 08:00. */
        const val OTHER_WEEK_FIRST_MINUTE = 8 * 60

        private const val QuarterHourStep = 15

        /** What is drawn above what in a column: a later lane of a cascade over an earlier one, 42 items over all. */
        fun zIndex(block: WeekLayout.Block): Float = if (block.isOverlay) 1000f else block.lane.toFloat()

        /** The touch target of a block drawn in `frame`: as wide, at least 48 dp tall, centred on the block (§4.3). */
        fun tapFrame(frame: Frame): Frame {
            val missing = maxOf(MINIMUM_TAP_HEIGHT - frame.height, 0f)
            return Frame(frame.x, frame.y - missing / 2, frame.width, frame.height + missing)
        }

        /** How many lines of text a block of this height shows (§4.2): none under 15 dp, one under 30 dp, else two. */
        fun textLineCount(height: Float): Int = when {
            height >= TWO_LINE_HEIGHT -> 2
            height >= ONE_LINE_HEIGHT -> 1
            else -> 0
        }

        /**
         * The space above a block's text: the 3 dp padding, or what is left when the lines only just fit — a 30 dp
         * block holds two 13 dp lines with 2 dp above and below.
         */
        fun textTopPadding(height: Float, lines: Int): Float =
            maxOf(minOf(BLOCK_PADDING, (height - lines * TEXT_LINE_HEIGHT) / 2), 0f)

        /** Whether a block this wide cuts its text off at the edge rather than with an ellipsis. */
        fun clipsText(width: Float): Boolean = width - 2 * BLOCK_PADDING < MINIMUM_ELLIPSIS_WIDTH

        /**
         * A day's all-day events as the strip shows them (§5.5): all of them up to two, otherwise the first and `+n`
         * for the rest, so the strip never grows past two rows.
         */
        fun allDayCells(items: List<AgendaItem>): List<AllDayCell> {
            if (items.size <= MAXIMUM_ALL_DAY_ROWS) return items.map { AllDayCell.Item(it) }
            val shown = items.take(MAXIMUM_ALL_DAY_ROWS - 1)
            return shown.map { AllDayCell.Item(it) } + AllDayCell.More(items.size - shown.size)
        }

        /** The rows the strip needs this week: none without all-day events (the strip is hidden), at most two. */
        fun allDayRowCount(layout: WeekLayout): Int =
            minOf(layout.days.maxOfOrNull { it.allDay.size } ?: 0, MAXIMUM_ALL_DAY_ROWS)

        /** The column of the day `now` falls on; null when that day is in another week. */
        fun todayIndex(layout: WeekLayout, now: Instant): Int? =
            layout.days.firstOrNull { !now.isBefore(it.start) && now.isBefore(it.end) }?.index

        /** Now as wall-clock minutes of today; null when today is in another week. */
        fun nowMinute(layout: WeekLayout, now: Instant): Int? {
            todayIndex(layout, now) ?: return null
            return TimeRules.wallClockMinutes(now, layout.zone)
        }
    }
}
