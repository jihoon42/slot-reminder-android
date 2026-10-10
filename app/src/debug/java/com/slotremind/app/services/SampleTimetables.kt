package com.slotremind.app.services

import com.slotremind.app.features.timetable.TimetableItemDraft
import com.slotremind.app.features.timetable.TimetableSetDraft
import com.slotremind.app.model.ClassOccurrence
import com.slotremind.app.model.TimeRules
import com.slotremind.app.model.Timetable
import com.slotremind.app.model.TimetableCell
import com.slotremind.app.model.TimetableCellInput
import com.slotremind.app.model.TimetableInput
import com.slotremind.app.model.TimetableItem
import com.slotremind.app.model.TimetableItemInput
import com.slotremind.app.ui.theme.Rgb
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * The timetable sets behind everything that runs without a server (docs/app-ios.md §9): the fake server starts
 * with them and expands its agenda's classes from them, so the Timetable tab and the grid show the same classes
 * and an edit in one is seen in the other.
 *
 * Three sets, one for each section of the list: last term's, which is over; this term's, whose classes are the
 * sample week's; and the next one's. This term's cells hang on the origin hour like the rest of the sample week
 * ([SampleAgenda]), always on a half hour.
 */
object SampleTimetables {
    /** The set in use: its classes are the ones in the sample week. */
    const val CURRENT_SET_ID = 1L

    /** The sets as `listTimetables` orders them: by first day. */
    fun sets(now: Instant, originHour: Int, zone: ZoneId): List<Timetable> {
        val today = now.atZone(zone).toLocalDate()
        val month = LocalDate.of(today.year, today.month, 1)
        val origin = originHour * 60
        // Created a week before the term began; nothing reads these but they are part of the type.
        val stamp = month.minusMonths(1).minusDays(7).atStartOfDay(zone).toInstant()

        fun set(id: Long, name: String, months: IntRange, items: List<TimetableItem>) = Timetable(
            id = id, name = name,
            validFrom = month.plusMonths(months.first.toLong()),
            validTo = month.plusMonths(months.last.toLong() + 1).minusDays(1),
            items = items, createdAt = stamp, updatedAt = stamp,
        )

        @Suppress("LongParameterList")
        fun item(id: Long, timetable: Long, title: String, color: String?, room: String? = null, memo: String? = null, cells: List<Cell>) =
            TimetableItem(
                id = id, timetableId = timetable, title = title, color = color, location = room, memo = memo,
                cells = cells.mapIndexed { index, cell -> TimetableCell(id * 10 + index, cell.weekday, cell.from, cell.to, cell.room) },
            )

        return listOf(
            set(
                3, "Spring semester", -7..-4,
                listOf(
                    item(31, 3, "Calculus", "#FBE7A6", room = "C301", cells = listOf(Cell(1, 540, 630), Cell(3, 540, 630))),
                    // A class whose cells are in different rooms: each cell carries its own.
                    item(32, 3, "Physics", "#BFE9E4", cells = listOf(Cell(2, 780, 900, "Lab 2"), Cell(4, 780, 840, "C105"))),
                ),
            ),
            set(
                CURRENT_SET_ID, "Fall semester", -1..2,
                listOf(
                    item(
                        1, CURRENT_SET_ID, "Operating systems", "#C9E6F8", room = "B101", memo = "Bring the lab sheet.",
                        cells = listOf(Cell(1, origin + 30, origin + 120), Cell(5, origin + 120, origin + 210)),
                    ),
                    item(2, CURRENT_SET_ID, "Algorithms", null, room = "A204", cells = listOf(Cell(3, origin + 120, origin + 210))),
                    item(3, CURRENT_SET_ID, "Networks", "#C6EBD2", room = "B102", cells = listOf(Cell(4, origin + 30, origin + 150))),
                ),
            ),
            set(
                2, "Winter session", 3..4,
                listOf(item(21, 2, "Statistics", "#F4D2EE", room = "A101", cells = listOf(Cell(2, 600, 690), Cell(4, 600, 690)))),
            ),
        )
    }

    private class Cell(val weekday: Int, val from: Int, val to: Int, val room: String? = null)

    /**
     * The class occurrences of `sets` in `[from, to)`, as the server expands weekly cells (data-model.md §4): on
     * every day of a set's period that is the cell's day of the week, at the cell's wall-clock minutes in `zone`,
     * with the cell's location or else the class's.
     */
    fun occurrences(sets: List<Timetable>, from: Instant, to: Instant, zone: ZoneId): List<ClassOccurrence> {
        val occurrences = mutableListOf<ClassOccurrence>()
        var day = TimeRules.startOfDay(from, zone)
        while (day.isBefore(to)) {
            val date = day.atZone(zone).toLocalDate()
            val weekday = date.dayOfWeek.value
            val nextDay = TimeRules.day(day, 1, zone)
            fun clock(minute: Int): Instant =
                if (minute >= TimeRules.MINUTES_PER_DAY) nextDay else date.atTime(minute / 60, minute % 60).atZone(zone).toInstant()
            for (set in sets) {
                if (date.isBefore(set.validFrom) || date.isAfter(set.validTo)) continue
                for (item in set.items) {
                    for (cell in item.cells) {
                        if (cell.weekday != weekday) continue
                        val start = clock(cell.startMinute)
                        val end = clock(cell.endMinute)
                        if (!start.isBefore(to) || !end.isAfter(from)) continue
                        occurrences += ClassOccurrence(
                            itemId = item.id, timetableId = set.id, title = item.title, color = item.color,
                            location = cell.location ?: item.location, startsAt = start, endsAt = end,
                        )
                    }
                }
            }
            day = nextDay
        }
        return occurrences
    }
}

/**
 * The timetables of one account on the fake server, kept in memory, with the server's rules (`timetables.go`,
 * data-model.md §3.3): what a write must look like, and that two cells of one set never overlap on a day —
 * half-open, so 09:00–10:30 and 10:30–12:00 stand side by side — while sets may overlap one another.
 */
class FakeTimetableServer(sets: List<Timetable>) {
    /** Why a write was refused, as the server would answer it. */
    sealed class Rejection : Exception() {
        /** 404. */
        data object NotFound : Rejection() {
            private fun readResolve(): Any = NotFound
        }

        /** 400 with these `details`: the field, and the server's words, which the app does not show. */
        data class Validation(val details: Map<String, String>) : Rejection()

        /** 409 with the cell that could not be placed. */
        data class Overlap(val weekday: Int, val startMinute: Int, val endMinute: Int) : Rejection()
    }

    /** In the server's order: by first day, then by id. */
    var sets: List<Timetable> = sets
        private set

    /** Ids of what is created here, well above the sample's. */
    private var nextId = 1000L

    // ---------------------------------------------------------------- Sets

    fun create(input: TimetableInput, now: Instant): Timetable {
        val valid = validated(input)
        val set = Timetable(id = takeId(), name = valid.name, validFrom = valid.validFrom, validTo = valid.validTo, items = emptyList(), createdAt = now, updatedAt = now)
        sets = sorted(sets + set)
        return set
    }

    fun update(id: Long, input: TimetableInput, now: Instant): Timetable {
        val valid = validated(input)
        val set = find(id).copy(name = valid.name, validFrom = valid.validFrom, validTo = valid.validTo, updatedAt = now)
        sets = sorted(sets.map { if (it.id == id) set else it })
        return set
    }

    fun delete(id: Long) {
        find(id)
        sets = sets.filter { it.id != id }
    }

    // ---------------------------------------------------------------- Classes

    fun createItem(timetableId: Long, input: TimetableItemInput): TimetableItem {
        val valid = validated(input)
        val set = find(timetableId)
        val item = place(valid, nextId, nextId + 1, set, replacing = null)
        nextId += 1 + item.cells.size
        sets = sets.map { if (it.id == timetableId) it.copy(items = it.items + item) else it }
        return item
    }

    fun replaceItem(id: Long, timetableId: Long, input: TimetableItemInput): TimetableItem {
        val valid = validated(input)
        val set = find(timetableId)
        if (set.items.none { it.id == id }) throw Rejection.NotFound
        // The cells are replaced wholesale: a moved cell never collides with where it was.
        val item = place(valid, id, nextId, set, replacing = id)
        nextId += item.cells.size
        sets = sets.map { if (it.id == timetableId) it.copy(items = it.items.map { existing -> if (existing.id == id) item else existing }) else it }
        return item
    }

    fun deleteItem(id: Long, timetableId: Long) {
        val set = find(timetableId)
        if (set.items.none { it.id == id }) throw Rejection.NotFound
        sets = sets.map { if (it.id == timetableId) it.copy(items = it.items.filter { item -> item.id != id }) else it }
    }

    /**
     * The class with its cells in the server's order — by day, then by start — each checked, as it is put in,
     * against every cell already in the set: the other classes' and the ones of this class before it. The first
     * that overlaps one is the cell the 409 names.
     */
    private fun place(input: TimetableItemInput, id: Long, firstCellId: Long, set: Timetable, replacing: Long?): TimetableItem {
        val taken = set.items.filter { it.id != replacing }.flatMap { it.cells }.map { it.time }.toMutableList()
        val cells = mutableListOf<TimetableCell>()
        val sorted = input.cells.withIndex().sortedWith(compareBy({ it.value.weekday }, { it.value.startMinute }, { it.index })).map { it.value }
        for ((offset, cell) in sorted.withIndex()) {
            val overlaps = taken.any { other -> other.weekday == cell.weekday && other.startMinute < cell.endMinute && cell.startMinute < other.endMinute }
            if (overlaps) throw Rejection.Overlap(cell.weekday, cell.startMinute, cell.endMinute)
            taken += cell.time
            cells += TimetableCell(firstCellId + offset, cell.weekday, cell.startMinute, cell.endMinute, cell.location)
        }
        return TimetableItem(id = id, timetableId = set.id, title = input.title, color = input.color, location = input.location, memo = input.memo, cells = cells)
    }

    // ---------------------------------------------------------------- Helpers

    private fun find(id: Long): Timetable = sets.firstOrNull { it.id == id } ?: throw Rejection.NotFound

    private fun takeId(): Long = nextId++

    private fun sorted(sets: List<Timetable>): List<Timetable> = sets.sortedWith(compareBy({ it.validFrom }, { it.id }))

    companion object {
        /** `timetableInput` of the server: a name of 1 to 100 characters once trimmed, the last day not before the first. */
        fun validated(input: TimetableInput): TimetableInput {
            val details = mutableMapOf<String, String>()
            val name = input.name.trim()
            if (name.isEmpty() || scalars(name) > TimetableSetDraft.MAX_NAME_LENGTH) details["name"] = "must be 1 to 100 characters"
            if (input.validTo.isBefore(input.validFrom)) details["valid_to"] = "must not be before valid_from"
            if (details.isNotEmpty()) throw Rejection.Validation(details)
            return TimetableInput(name, input.validFrom, input.validTo)
        }

        /** `itemInput` of the server, with its keys: texts are trimmed and an empty one is null; lengths are the spec's, in characters. */
        fun validated(input: TimetableItemInput): TimetableItemInput {
            val details = mutableMapOf<String, String>()
            fun bounded(text: String?, limit: Int, key: String): String? {
                val trimmed = text?.trim()?.takeIf { it.isNotEmpty() } ?: return null
                if (scalars(trimmed) > limit) {
                    details[key] = "at most $limit characters"
                    return null
                }
                return trimmed
            }

            val title = input.title.trim()
            if (title.isEmpty() || scalars(title) > TimetableItemDraft.MAX_TITLE_LENGTH) details["title"] = "must be 1 to 200 characters"
            var color = input.color?.trim()?.takeIf { it.isNotEmpty() }
            if (color != null && Rgb.parse(color) == null) {
                details["color"] = "must look like #RRGGBB"
                color = null
            }
            val location = bounded(input.location, TimetableItemDraft.MAX_LOCATION_LENGTH, "location")
            val memo = bounded(input.memo, TimetableItemDraft.MAX_MEMO_LENGTH, "memo")
            if (input.cells.isEmpty() || input.cells.size > TimetableItemDraft.MAX_CELLS) details["times"] = "must have 1 to 14 cells"
            val cells = input.cells.mapIndexed { index, cell ->
                when {
                    cell.weekday !in 1..7 -> details["times[$index].weekday"] = "must be 1 (Monday) to 7 (Sunday)"
                    cell.startMinute !in 0..1439 || cell.endMinute !in 1..1440 -> details["times[$index]"] = "start_minute must be 0..1439 and end_minute 1..1440"
                    cell.startMinute >= cell.endMinute -> details["times[$index]"] = "end_minute must be greater than start_minute"
                }
                TimetableCellInput(cell.weekday, cell.startMinute, cell.endMinute, bounded(cell.location, TimetableItemDraft.MAX_LOCATION_LENGTH, "times[$index].location"))
            }
            if (details.isNotEmpty()) throw Rejection.Validation(details)
            return TimetableItemInput(title = title, color = color, location = location, memo = memo, cells = cells)
        }

        /** Unicode scalars, as the server counts (`utf8.RuneCountInString`). */
        fun scalars(text: String): Int = text.codePointCount(0, text.length)
    }
}
