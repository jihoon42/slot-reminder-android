@file:UseSerializers(LocalDateSerializer::class)

package com.slotremind.app.features.timetable

import com.slotremind.app.api.LocalDateSerializer
import com.slotremind.app.model.CellTime
import com.slotremind.app.model.TimeRules
import com.slotremind.app.model.Timetable
import com.slotremind.app.model.TimetableCellInput
import com.slotremind.app.model.TimetableInput
import com.slotremind.app.model.TimetableItem
import com.slotremind.app.model.TimetableItemInput
import com.slotremind.app.ui.theme.Palette
import com.slotremind.app.ui.theme.paletteIndex
import java.time.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers

/** The quarter hours a cell's times move in, and what a stored minute becomes in the picker. */
object QuarterHour {
    const val STEP = 15

    /**
     * The minute a picked time stands for, on the quarter hour at or before it; any number of minutes, before
     * midnight or past it, lands in the day. An end at 00:00 is the midnight that ends the day, 24:00.
     */
    fun snap(minute: Int, isEnd: Boolean): Int {
        val ofDay = ((minute % TimeRules.MINUTES_PER_DAY) + TimeRules.MINUTES_PER_DAY) % TimeRules.MINUTES_PER_DAY
        val snapped = ofDay - ofDay % STEP
        return if (isEnd && snapped == 0) TimeRules.MINUTES_PER_DAY else snapped
    }

    /** What the picker shows for a stored minute: its hour and minute of the day, 24:00 as 00:00. */
    fun shown(minute: Int): Pair<Int, Int> {
        val ofDay = minute % TimeRules.MINUTES_PER_DAY
        return ofDay / 60 to ofDay % 60
    }
}

/**
 * A class while the editor has it (docs/app-ios.md §4): what the fields hold as they are typed, the cells with a
 * location each, and what all of it comes to when it is sent. A value: each edit gives a new draft (`copy`, [addCell],
 * [removeCell]), for a `MutableState`; serializable, so that `rememberSaveable` keeps it across a process death
 * (app-android.md §3.3).
 */
@Serializable
data class TimetableItemDraft(
    val title: String,
    val memo: String,
    val color: ColorChoice,
    val cells: List<Cell>,
    private val nextCellId: Int,
) {
    @Serializable
    data class Cell(
        /** The cell's identity while the editor is open; not the server's id. */
        val id: Int,
        val time: CellTime,
        /** What the field holds; empty for no location. */
        val location: String,
    )

    // Cells

    val canAddCell: Boolean
        get() = cells.size < MAX_CELLS

    /** A class keeps at least one cell. */
    val canRemoveCell: Boolean
        get() = cells.size > 1

    /** "Add time": the last cell a day later in the week, with its location. */
    fun addCell(): TimetableItemDraft {
        if (!canAddCell) return this
        val last = cells.lastOrNull()
        return copy(
            cells = cells + Cell(id = nextCellId, time = cellAfter(last?.time), location = last?.location ?: ""),
            nextCellId = nextCellId + 1,
        )
    }

    fun removeCell(id: Int): TimetableItemDraft {
        if (!canRemoveCell) return this
        return copy(cells = cells.filter { it.id != id })
    }

    /** The draft with one cell changed. */
    fun updateCell(id: Int, change: (Cell) -> Cell): TimetableItemDraft =
        copy(cells = cells.map { if (it.id == id) change(it) else it })

    // What is sent

    /** Whether the fields hold something else than `other`'s: what "Cancel" would throw away. */
    fun differs(other: TimetableItemDraft): Boolean =
        title != other.title || memo != other.memo || color != other.color ||
            cells.map { it.time } != other.cells.map { it.time } ||
            cells.map { it.location } != other.cells.map { it.location }

    /**
     * The class as the server takes it: texts trimmed as the server trims them, an empty one left out. A location
     * every cell has is the class's and the cells carry none; otherwise each cell carries its own. The cells go in
     * the order of the form, which is how the server numbers them in a 400.
     */
    val input: TimetableItemInput
        get() {
            val locations = cells.map { trimmed(it.location) }
            val isShared = locations.toSet().size <= 1
            return TimetableItemInput(
                title = trimmed(title) ?: "",
                color = color.hex,
                location = if (isShared) locations.firstOrNull() else null,
                memo = trimmed(memo),
                cells = cells.zip(locations) { cell, location ->
                    TimetableCellInput(cell.time, if (isShared) null else location)
                },
            )
        }

    /**
     * What can be told is wrong before the server is asked: no title, a text longer than the spec allows, no cell or
     * too many, a cell that does not end after it starts. Overlaps are not looked for here — the rule is the
     * database's constraint (data-model.md §3.3) and it is not kept in two places.
     */
    val localErrors: ItemFormErrors
        get() {
            val title = trimmed(title) ?: ""
            val titleIssue = when {
                title.isEmpty() -> FormIssue.TitleMissing
                scalarCount(title) > MAX_TITLE_LENGTH -> FormIssue.TitleTooLong
                else -> null
            }
            val memoIssue = trimmed(memo)?.takeIf { scalarCount(it) > MAX_MEMO_LENGTH }?.let { FormIssue.MemoTooLong }
            val timesIssue = if (cells.isEmpty() || cells.size > MAX_CELLS) FormIssue.CellCount else null
            val cellIssues = cells.mapNotNull { cell ->
                val issues = buildList {
                    if (cell.time.endMinute <= cell.time.startMinute) add(FormIssue.EndNotAfterStart)
                    val location = trimmed(cell.location)
                    if (location != null && scalarCount(location) > MAX_LOCATION_LENGTH) add(FormIssue.LocationTooLong)
                }
                if (issues.isEmpty()) null else cell.id to issues
            }.toMap()
            return ItemFormErrors(title = titleIssue, memo = memoIssue, times = timesIssue, cells = cellIssues)
        }

    companion object {
        const val MAX_CELLS = 14

        /** The spec's `maxLength` values: counted in Unicode scalars, as JSON Schema counts, on the trimmed text. */
        const val MAX_TITLE_LENGTH = 200
        const val MAX_LOCATION_LENGTH = 200
        const val MAX_MEMO_LENGTH = 2000

        /** Monday 09:00–10:30: the cell a new class starts with. */
        val FIRST_CELL = CellTime(weekday = 1, startMinute = 540, endMinute = 630)

        /**
         * A new class in `set`: one cell — Monday morning, or the one the grid's long press chose — and the first
         * palette colour the set does not use yet.
         */
        fun newIn(set: Timetable, firstCell: CellTime = FIRST_CELL): TimetableItemDraft = TimetableItemDraft(
            title = "",
            memo = "",
            color = ColorChoice.PaletteEntry(nextPaletteIndex(set.items.map { it.color })),
            cells = listOf(Cell(id = 0, time = firstCell, location = "")),
            nextCellId = 1,
        )

        /** A class as the server has it. A cell without a location of its own shows the class's. */
        fun of(item: TimetableItem): TimetableItemDraft = TimetableItemDraft(
            title = item.title,
            memo = item.memo ?: "",
            color = ColorChoice.of(item.color),
            cells = item.cells.mapIndexed { index, cell ->
                Cell(id = index, time = cell.time, location = cell.location ?: item.location ?: "")
            },
            nextCellId = item.cells.size,
        )

        /** The first palette colour none of `used` is, whatever the case of their digits; the first one when the palette is used up. */
        fun nextPaletteIndex(used: List<String?>): Int {
            val taken = used.mapNotNull { hex -> hex?.let(::paletteIndex) }.toSet()
            return Palette.indices.firstOrNull { it !in taken } ?: 0
        }

        /**
         * The cell "Add time" appends: the last one, a day later in the week — a class is often at the same hour on
         * several days. After Sunday comes Monday.
         */
        fun cellAfter(last: CellTime?): CellTime {
            if (last == null) return FIRST_CELL
            return CellTime(weekday = last.weekday % 7 + 1, startMinute = last.startMinute, endMinute = last.endMinute)
        }

        /** Without the white space around it, as the server's `strings.TrimSpace` leaves it; null when nothing is left. */
        fun trimmed(text: String): String? = text.trim().ifEmpty { null }

        /** Unicode scalars — code points — as JSON Schema's `maxLength` and the server count. */
        fun scalarCount(text: String): Int = text.codePointCount(0, text.length)
    }
}

/** A timetable set while its sheet has it: the name as typed and the two days of its period. */
@Serializable
data class TimetableSetDraft(
    val name: String,
    val validFrom: LocalDate,
    val validTo: LocalDate,
) {
    val input: TimetableInput
        get() = TimetableInput(name = TimetableItemDraft.trimmed(name) ?: "", validFrom = validFrom, validTo = validTo)

    /** Moves the first day, taking the last day along when it would be left behind: a period ends on or after the day it starts. */
    fun movingFirstDay(to: LocalDate): TimetableSetDraft = copy(validFrom = to, validTo = if (validTo < to) to else validTo)

    /**
     * What can be told is wrong before the server is asked: no name, a name too long, a period that ends before it
     * starts (it may end on the day it starts).
     */
    val localErrors: SetFormErrors
        get() {
            val name = TimetableItemDraft.trimmed(name) ?: ""
            return SetFormErrors(
                name = when {
                    name.isEmpty() -> FormIssue.NameMissing
                    TimetableItemDraft.scalarCount(name) > MAX_NAME_LENGTH -> FormIssue.NameTooLong
                    else -> null
                },
                period = if (validTo < validFrom) FormIssue.PeriodReversed else null,
            )
        }

    companion object {
        /** The spec's `maxLength`, in Unicode scalars of the trimmed name. */
        const val MAX_NAME_LENGTH = 100

        /** How long a new set runs: from today to the same day four months on. */
        const val DEFAULT_MONTHS = 4L

        /** A new set, from `today`. */
        fun newFrom(today: LocalDate): TimetableSetDraft =
            TimetableSetDraft(name = "", validFrom = today, validTo = today.plusMonths(DEFAULT_MONTHS))

        fun of(set: Timetable): TimetableSetDraft =
            TimetableSetDraft(name = set.name, validFrom = set.validFrom, validTo = set.validTo)
    }
}
