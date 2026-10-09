package com.slotremind.app.features.week

import com.slotremind.app.model.AgendaItem
import com.slotremind.app.model.TimeRules
import java.time.Instant
import java.time.ZoneId

/**
 * The weekly grid's geometry (docs/app-ios.md §7, design.md §5, app-android.md §7): a pure function of the agenda
 * items, the week start and the display zone. Nothing here knows the screen width or the current time; `WeekGrid`
 * (step 4) draws it.
 *
 * Vertical unit: wall-clock minutes after local midnight, 1 minute = 1 dp. On the 25-hour day a DST transition
 * makes (Europe/Paris, Sunday 2026-10-25) the hour 02:00–03:00 passes twice and maps onto the same minutes, so items
 * inside that hour can overlap; every other time of that day is exact.
 *
 * The time axis is always the whole day, 00:00–24:00 (design.md §5.6): a 42 cluster is open around the clock, so
 * there is no daytime range to grow from.
 *
 * @param items any agenda items; those outside the week are ignored, so a cached agenda can be passed whole.
 * @param weekStart a Monday 00:00 in `zone` (`TimeRules.weekStart`).
 * @param now when given, slot windows lose the part that has begun by the quarter hour at or after it
 *   (`AgendaItem.remaining`, docs/app-ios.md §4); the layout then changes only every quarter hour. null draws every
 *   window whole.
 */
class WeekLayout(items: List<AgendaItem>, val weekStart: Instant, val zone: ZoneId, now: Instant? = null) {
    data class Block(
        /** `<item key>#<day index>`: an item cut at midnight gives one block per column. */
        val id: String,
        val item: AgendaItem,
        /** 0 = Monday … 6 = Sunday. */
        val dayIndex: Int,
        /** Wall-clock minutes after local midnight, the start rounded down; 1 minute = 1 dp. */
        val yStart: Int,
        /** Wall-clock minutes after local midnight, the end rounded up; 1440 when the item runs past midnight. */
        val yEnd: Int,
        /** Column split among classes and events that overlap each other; 0 of 1 when nothing overlaps. */
        val lane: Int,
        val laneCount: Int,
        /** Evaluations and slot windows: drawn over the others at full width, never given a lane (design.md §5.3). */
        val isOverlay: Boolean,
        /** The server found overlapping classes or events (`conflicts`): the badge of design.md §5.3. */
        val hasConflict: Boolean,
        /** Ends at midnight and goes on in the next column. */
        val continues: Boolean,
        /** Started in an earlier column; this part begins at 00:00. */
        val isContinuation: Boolean,
    ) {
        val kind: AgendaItem.Kind
            get() = item.kind

        val height: Int
            get() = yEnd - yStart
    }

    data class Day(
        /** 0 = Monday … 6 = Sunday. */
        val index: Int,
        /** Local midnight. */
        val start: Instant,
        /** The next local midnight (exclusive); 25 hours after [start] on a DST-ending Sunday. */
        val end: Instant,
        /** Classes and events first (lanes assigned), then evaluations and slot windows; each group in start order. */
        val blocks: List<Block>,
        /** All-day events touching this day, in input order. */
        val allDay: List<AgendaItem>,
    )

    val days: List<Day>

    val hasAllDayItems: Boolean
        get() = days.any { it.allDay.isNotEmpty() }

    init {
        val shown = if (now != null) AgendaItem.remaining(items, now, zone) else items
        val boundaries = ArrayList<Instant>(8)
        boundaries += weekStart
        repeat(7) { boundaries += TimeRules.day(boundaries.last(), 1, zone) }
        val weekEnd = boundaries[7]

        val segments = List(7) { mutableListOf<Segment>() }
        val allDay = List(7) { mutableListOf<AgendaItem>() }

        for (item in shown) {
            if (!item.endsAt.isAfter(item.startsAt)) continue
            if (!item.startsAt.isBefore(weekEnd) || !item.endsAt.isAfter(weekStart)) continue
            for (day in 0 until 7) {
                val dayStart = boundaries[day]
                val dayEnd = boundaries[day + 1]
                if (!item.startsAt.isBefore(dayEnd) || !item.endsAt.isAfter(dayStart)) continue
                if (item.isAllDay) {
                    allDay[day] += item
                    continue
                }
                val yStart = if (!item.startsAt.isAfter(dayStart)) 0 else TimeRules.wallClockMinutes(item.startsAt, zone)
                val yEnd = if (!item.endsAt.isBefore(dayEnd)) {
                    TimeRules.MINUTES_PER_DAY
                } else {
                    TimeRules.wallClockMinutesRoundedUp(item.endsAt, zone)
                }
                segments[day] += Segment(
                    item = item,
                    yStart = yStart,
                    yEnd = maxOf(yEnd, yStart + 1),
                    continues = item.endsAt.isAfter(dayEnd),
                    isContinuation = item.startsAt.isBefore(dayStart),
                )
            }
        }

        days = (0 until 7).map { day ->
            Day(
                index = day,
                start = boundaries[day],
                end = boundaries[day + 1],
                blocks = blocks(segments[day], day),
                allDay = allDay[day],
            )
        }
    }

    override fun equals(other: Any?): Boolean =
        other is WeekLayout && other.weekStart == weekStart && other.zone == zone && other.days == days

    override fun hashCode(): Int = 31 * (31 * weekStart.hashCode() + zone.hashCode()) + days.hashCode()

    override fun toString(): String = "WeekLayout(weekStart=$weekStart, zone=$zone, days=$days)"

    /** One item's share of one column, before lanes are known. */
    private class Segment(
        val item: AgendaItem,
        val yStart: Int,
        val yEnd: Int,
        val continues: Boolean,
        val isContinuation: Boolean,
    ) {
        fun block(dayIndex: Int, lane: Int, laneCount: Int): Block = Block(
            id = "${item.key}#$dayIndex",
            item = item,
            dayIndex = dayIndex,
            yStart = yStart,
            yEnd = yEnd,
            lane = lane,
            laneCount = laneCount,
            isOverlay = item.isIntraItem,
            hasConflict = item.hasConflict,
            continues = continues,
            isContinuation = isContinuation,
        )
    }

    companion object {
        /** Minutes after midnight the time axis begins at. */
        const val AXIS_START = 0

        /** Minutes after midnight the axis ends at. */
        const val AXIS_END = TimeRules.MINUTES_PER_DAY
        const val AXIS_HEIGHT = AXIS_END - AXIS_START

        private fun ordered(segments: List<Segment>): List<Segment> =
            segments.sortedWith(compareBy<Segment> { it.yStart }.thenByDescending { it.yEnd }.thenBy { it.item.key })

        /**
         * Interval partitioning, greedy (docs/app-ios.md §7): classes and events in start order each take the lowest
         * lane that is free by their start. `laneCount` is the number of lanes a run of overlapping blocks ended up
         * with, so a block that overlaps nothing keeps the full column. Intervals are half-open: 10–11 and 11–12
         * share a lane. 42 items are not part of this; they come after, as overlays at full width.
         */
        private fun blocks(segments: List<Segment>, dayIndex: Int): List<Block> {
            val laid = ordered(segments.filter { !it.item.isIntraItem })
            val overlays = ordered(segments.filter { it.item.isIntraItem })

            val blocks = mutableListOf<Block>()
            var cluster = mutableListOf<Pair<Segment, Int>>()
            var laneEnds = mutableListOf<Int>()
            var clusterEnd = Int.MIN_VALUE

            fun flush() {
                val laneCount = (cluster.maxOfOrNull { it.second } ?: 0) + 1
                blocks += cluster.map { (segment, lane) -> segment.block(dayIndex, lane, laneCount) }
                cluster = mutableListOf()
                laneEnds = mutableListOf()
            }

            for (segment in laid) {
                if (cluster.isNotEmpty() && segment.yStart >= clusterEnd) flush()
                val free = laneEnds.indexOfFirst { it <= segment.yStart }
                val lane = if (free == -1) laneEnds.size else free
                if (lane == laneEnds.size) laneEnds += segment.yEnd else laneEnds[lane] = segment.yEnd
                cluster += segment to lane
                clusterEnd = maxOf(clusterEnd, segment.yEnd)
            }
            flush()

            blocks += overlays.map { it.block(dayIndex, lane = 0, laneCount = 1) }
            return blocks
        }
    }
}
