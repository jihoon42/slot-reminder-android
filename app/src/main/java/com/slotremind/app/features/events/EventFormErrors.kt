package com.slotremind.app.features.events

import com.slotremind.app.features.timetable.FormIssue
import com.slotremind.app.model.ApiFailure

/**
 * What is wrong with the event editor's form, by where it is said (docs/app-ios.md §4): under a field, under the
 * times, or in a line over the form when it belongs to no field. The same shape as the class editor's
 * `ItemFormErrors`, for a form without cells.
 */
data class EventFormErrors(
    /** Lines over the form. */
    val general: List<FormIssue> = emptyList(),
    val title: FormIssue? = null,
    /** Under the start and the end — or the first and last day — in the order the server named them. */
    val time: List<FormIssue> = emptyList(),
    val location: FormIssue? = null,
    val memo: FormIssue? = null,
    val color: FormIssue? = null,
) {
    val isEmpty: Boolean
        get() = general.isEmpty() && title == null && time.isEmpty() && location == null && memo == null && color == null

    /** A part of the form something can be said at, from the top. */
    enum class Place { GENERAL, TITLE, TIME, LOCATION, MEMO, COLOR }

    /** The first place, from the top of the form, where something is said: where the form scrolls to when a save fails. null when nothing is wrong. */
    val firstPlace: Place?
        get() = when {
            general.isNotEmpty() -> Place.GENERAL
            title != null -> Place.TITLE
            time.isNotEmpty() -> Place.TIME
            location != null -> Place.LOCATION
            memo != null -> Place.MEMO
            color != null -> Place.COLOR
            else -> null
        }

    /**
     * What still stands once the form has gone from `old` to `new`: an edit takes away what was said about the field
     * it touched — any change of the times or of the all-day switch clears the times — and every line over the form.
     */
    fun remaining(old: EventDraft, new: EventDraft): EventFormErrors {
        if (old == new) return this
        val timesChanged = old.isAllDay != new.isAllDay || old.start != new.start || old.end != new.end ||
            old.firstDay != new.firstDay || old.lastDay != new.lastDay
        return EventFormErrors(
            general = emptyList(),
            title = if (old.title != new.title) null else title,
            time = if (timesChanged) emptyList() else time,
            location = if (old.location != new.location) null else location,
            memo = if (old.memo != new.memo) null else memo,
            color = if (old.color != new.color) null else color,
        )
    }

    companion object {
        /**
         * Where a save that failed is said. A 400 goes under the fields its `details` name — the keys are the
         * server's (`events.go`): `title`, `starts_at`, `ends_at`, `all_day`, `location`, `memo`, `color`. Whatever
         * names no field is a line over the form, as is everything that is not a 400.
         */
        fun of(failure: ApiFailure): EventFormErrors {
            if (failure !is ApiFailure.Validation || failure.fields.isEmpty()) {
                return EventFormErrors(general = listOf(FormIssue.Failure(failure)))
            }
            var errors = EventFormErrors()
            for (key in failure.fields.keys.sorted()) {
                errors = when (key) {
                    // An empty title is caught before sending, so what the server refuses is its length.
                    "title" -> errors.copy(title = FormIssue.TitleTooLong)
                    "starts_at" -> errors.copy(time = errors.time + FormIssue.StartRejected)
                    "ends_at" -> errors.copy(time = errors.time + FormIssue.EndNotAfterStart)
                    "all_day" -> errors.copy(time = errors.time + FormIssue.AllDayRejected)
                    "location" -> errors.copy(location = FormIssue.LocationTooLong)
                    "memo" -> errors.copy(memo = FormIssue.MemoTooLong)
                    "color" -> errors.copy(color = FormIssue.ColorRejected)
                    else -> if (errors.general.isEmpty()) errors.copy(general = listOf(FormIssue.Failure(failure))) else errors
                }
            }
            return errors
        }
    }
}
