package com.slotremind.app.features.timetable

import com.slotremind.app.R
import com.slotremind.app.model.ApiFailure
import com.slotremind.app.text.Strings

/**
 * One thing wrong with a timetable or event form, said in the app's own words (docs/app-ios.md §5.5): a 400's
 * `details` only tell which field it is about, and the server's text never reaches the screen.
 */
sealed interface FormIssue {
    data object NameMissing : FormIssue

    data object NameTooLong : FormIssue

    /** The period's last day is before its first; an all-day event's too. */
    data object PeriodReversed : FormIssue

    data object TitleMissing : FormIssue

    data object TitleTooLong : FormIssue

    data object MemoTooLong : FormIssue

    data object LocationTooLong : FormIssue

    data object ColorRejected : FormIssue

    /** Not one to fourteen cells. */
    data object CellCount : FormIssue

    data object EndNotAfterStart : FormIssue

    /** The server refused the cell's day or times. */
    data object TimeRejected : FormIssue

    /** The server refused an event's start. */
    data object StartRejected : FormIssue

    /** The server refused an all-day event's bounds: they were not midnights in the zone it keeps for the user. */
    data object AllDayRejected : FormIssue

    /** 409: the cell overlaps another cell of the same timetable. */
    data object Overlap : FormIssue

    /**
     * Anything that is not about one field: what was edited is gone (404), no network, a 5xx, a 400 that names a
     * field the form does not have.
     */
    data class Failure(val failure: ApiFailure) : FormIssue

    fun message(strings: Strings): String = when (this) {
        NameMissing -> strings.get(R.string.enter_a_name)
        NameTooLong -> strings.get(R.string.the_name_is_too_long)
        PeriodReversed -> strings.get(R.string.the_last_day_cannot_be_before_the_first)
        TitleMissing -> strings.get(R.string.enter_a_title)
        TitleTooLong -> strings.get(R.string.the_title_is_too_long)
        MemoTooLong -> strings.get(R.string.the_notes_are_too_long)
        LocationTooLong -> strings.get(R.string.the_location_is_too_long)
        ColorRejected -> strings.get(R.string.this_color_could_not_be_saved)
        CellCount -> strings.get(R.string.a_weekly_event_has_1_to_14_times)
        EndNotAfterStart -> strings.get(R.string.the_end_time_must_be_after_the_start_tim)
        TimeRejected -> strings.get(R.string.this_time_is_not_valid)
        StartRejected -> strings.get(R.string.this_start_time_is_not_valid)
        AllDayRejected -> strings.get(R.string.the_all_day_dates_could_not_be_saved)
        Overlap -> ApiFailure.Overlap(null).message(strings)
        is Failure -> failure.message(strings)
    }
}

/**
 * What is wrong with the class editor's form, by where it is said (docs/app-ios.md §4): under a field, under a cell,
 * or in a line over the form when it belongs to no field.
 */
data class ItemFormErrors(
    /** Lines over the form. */
    val general: List<FormIssue> = emptyList(),
    val title: FormIssue? = null,
    val memo: FormIssue? = null,
    val color: FormIssue? = null,
    /** About the cells as a whole: how many there are. */
    val times: FormIssue? = null,
    /** Under a cell, by the id of the draft's cell. */
    val cells: Map<Int, List<FormIssue>> = emptyMap(),
) {
    val isEmpty: Boolean
        get() = general.isEmpty() && title == null && memo == null && color == null && times == null && cells.isEmpty()

    /** A part of the form something can be said at. */
    sealed interface Place {
        /** The lines over the form. */
        data object General : Place

        data object Title : Place

        data object Memo : Place

        data object Color : Place

        /** The cell with this id in the draft. */
        data class Cell(val id: Int) : Place

        /** Under the cells. */
        data object Times : Place
    }

    /**
     * The first place, from the top of the form, where something is said: where the form scrolls to when a save
     * fails, since the line may be off the screen. null when nothing is wrong.
     */
    fun firstPlace(draft: TimetableItemDraft): Place? {
        if (general.isNotEmpty()) return Place.General
        if (title != null) return Place.Title
        if (memo != null) return Place.Memo
        if (color != null) return Place.Color
        draft.cells.firstOrNull { cells.containsKey(it.id) }?.let { return Place.Cell(it.id) }
        if (times != null) return Place.Times
        return null
    }

    /**
     * What still stands once the form has gone from `old` to `new`: an edit takes away what was said about the field
     * it touched, and every line over the form. A cell's overlap goes when any cell's time changes or a cell is
     * removed — the cell it overlapped may be the one that moved or went — but not when a cell is added.
     */
    fun remaining(old: TimetableItemDraft, new: TimetableItemDraft): ItemFormErrors {
        if (old == new) return this
        val before = old.cells.associateBy { it.id }
        val after = new.cells.associateBy { it.id }
        val timesMoved = old.cells.any { cell -> after[cell.id]?.time != cell.time }
        val leftCells = new.cells.mapNotNull { cell ->
            val was = before[cell.id] ?: return@mapNotNull null
            var issues = cells[cell.id] ?: return@mapNotNull null
            if (was.time != cell.time) issues = issues.filter { it != FormIssue.EndNotAfterStart && it != FormIssue.TimeRejected }
            if (was.location != cell.location) issues = issues.filter { it != FormIssue.LocationTooLong }
            if (timesMoved) issues = issues.filter { it != FormIssue.Overlap }
            if (issues.isEmpty()) null else cell.id to issues
        }.toMap()
        return ItemFormErrors(
            general = emptyList(),
            title = if (old.title != new.title) null else title,
            memo = if (old.memo != new.memo) null else memo,
            color = if (old.color != new.color) null else color,
            times = if (old.cells.size != new.cells.size) null else times,
            cells = leftCells,
        )
    }

    companion object {
        /**
         * Where a save that failed is said, for the draft that was sent.
         *
         * A 409 goes under every cell that has the day and the times the server names — the cell it could not place;
         * two cells of this class that overlap each other are the same 409. A 400 goes under the fields its `details`
         * name: the keys are the server's (`timetables.go`), and `times[i]` counts the cells in the order they were
         * sent, which is the form's. Whatever names no place in the form is a line over it.
         */
        fun of(failure: ApiFailure, sent: TimetableItemDraft): ItemFormErrors = when (failure) {
            is ApiFailure.Overlap -> {
                val matching = sent.cells.filter { it.time == failure.cell }
                if (matching.isEmpty()) {
                    ItemFormErrors(general = listOf(FormIssue.Overlap))
                } else {
                    ItemFormErrors(cells = matching.associate { it.id to listOf(FormIssue.Overlap) })
                }
            }
            is ApiFailure.Validation -> {
                var errors = ItemFormErrors()
                var isPlaced = failure.fields.isNotEmpty()
                for (key in failure.fields.keys.sorted()) {
                    val placed = errors.placing(key, sent)
                    isPlaced = isPlaced && placed != null
                    if (placed != null) errors = placed
                }
                if (isPlaced) errors else errors.copy(general = listOf(FormIssue.Failure(failure)))
            }
            else -> ItemFormErrors(general = listOf(FormIssue.Failure(failure)))
        }

        /** `times[3]` is cell 3; `times[3].location` is its location. null for any other key. */
        fun cellKey(key: String): CellKey? {
            val prefix = "times["
            if (!key.startsWith(prefix)) return null
            val close = key.indexOf(']')
            if (close == -1) return null
            val digits = key.substring(prefix.length, close)
            if (digits.isEmpty() || !digits.all { it in '0'..'9' }) return null
            val index = digits.toIntOrNull() ?: return null
            val rest = key.substring(close + 1)
            if (rest.isEmpty()) return CellKey(index, null)
            if (!rest.startsWith(".") || rest.length < 2) return null
            return CellKey(index, rest.substring(1))
        }
    }

    /** `times[i]` (field null) or `times[i].field`. */
    data class CellKey(val index: Int, val field: String?)

    /** These errors with the issue of one `details` key where it belongs; null when the form has no place for the key. */
    private fun placing(key: String, draft: TimetableItemDraft): ItemFormErrors? {
        fun ItemFormErrors.under(id: Int, issue: FormIssue) = copy(cells = cells + (id to (cells[id].orEmpty() + issue)))
        return when (key) {
            // An empty title is caught before sending, so what the server refuses is its length.
            "title" -> copy(title = FormIssue.TitleTooLong)
            "memo" -> copy(memo = FormIssue.MemoTooLong)
            "color" -> copy(color = FormIssue.ColorRejected)
            // The class's own location is the one every cell has.
            "location" -> draft.cells.fold(this) { errors, cell -> errors.under(cell.id, FormIssue.LocationTooLong) }
            "times" -> copy(times = FormIssue.CellCount)
            else -> {
                val (index, field) = cellKey(key) ?: return null
                val cell = draft.cells.getOrNull(index) ?: return null
                when (field) {
                    null, "weekday" -> under(cell.id, FormIssue.TimeRejected)
                    "location" -> under(cell.id, FormIssue.LocationTooLong)
                    else -> null
                }
            }
        }
    }
}

/** What is wrong with the timetable sheet's form: under the name, under the dates, or in a line over the form. */
data class SetFormErrors(
    val general: List<FormIssue> = emptyList(),
    val name: FormIssue? = null,
    val period: FormIssue? = null,
) {
    val isEmpty: Boolean
        get() = general.isEmpty() && name == null && period == null

    /** What still stands once the form has gone from `old` to `new`, as for the class editor's. */
    fun remaining(old: TimetableSetDraft, new: TimetableSetDraft): SetFormErrors {
        if (old == new) return this
        return SetFormErrors(
            general = emptyList(),
            name = if (old.name != new.name) null else name,
            period = if (old.validFrom != new.validFrom || old.validTo != new.validTo) null else period,
        )
    }

    companion object {
        /**
         * Where a save that failed is said. The server names `name` (empty is caught before sending, so: too long) and
         * `valid_to` (before `valid_from`); `valid_from` means a date it could not read, which is no field's fault.
         */
        fun of(failure: ApiFailure): SetFormErrors {
            if (failure !is ApiFailure.Validation || failure.fields.isEmpty()) {
                return SetFormErrors(general = listOf(FormIssue.Failure(failure)))
            }
            var errors = SetFormErrors()
            for (key in failure.fields.keys.sorted()) {
                errors = when (key) {
                    "name" -> errors.copy(name = FormIssue.NameTooLong)
                    "valid_to" -> errors.copy(period = FormIssue.PeriodReversed)
                    else -> errors.copy(general = listOf(FormIssue.Failure(failure)))
                }
            }
            return errors
        }
    }
}
