package com.slotremind.app.services

import com.slotremind.app.features.events.EventDraft
import com.slotremind.app.model.PersonalEvent
import com.slotremind.app.model.PersonalEventInput
import com.slotremind.app.model.TimeRules
import com.slotremind.app.ui.theme.Rgb
import java.time.Instant
import java.time.ZoneId

/**
 * The personal events of one account on the fake server (docs/app-ios.md §9), kept in memory with the server's
 * rules (`events.go`): what a write must look like, and that an all-day event is bounded by midnights of the
 * account's zone — not the device's. The sample week's events are seeded week by week as the agenda is first
 * asked for them, so any week the grid moves to has them and a write to one of them sticks.
 *
 * @param originHour the hour the sample week hangs on.
 * @param zone the device's zone, which the sample week is laid out in.
 * @param allDayZone the account's zone on the server when the events were seeded: where the sample's all-day
 *   events have their midnights, as the real server would have stored them.
 */
class FakeEventServer(val originHour: Int, val zone: ZoneId, val allDayZone: ZoneId) {
    /** Why a write was refused, as the server would answer it. */
    sealed class Rejection : Exception() {
        /** 404. */
        data object NotFound : Rejection() {
            private fun readResolve(): Any = NotFound
        }

        /** 400 with these `details`: the field, and the server's words, which the app does not show. */
        data class Validation(val details: Map<String, String>) : Rejection()
    }

    var events: List<PersonalEvent> = emptyList()
        private set

    private val seededWeeks = mutableSetOf<Instant>()

    /** Ids of what is created here, well above the sample's. */
    private var nextId = 5000L

    /** The events touching `[from, to)`, in the server's order; the sample's events of any week in the range are seeded on first sight. */
    fun events(from: Instant, to: Instant): List<PersonalEvent> {
        var weekStart = TimeRules.weekStart(from, zone)
        while (weekStart.isBefore(to)) {
            if (seededWeeks.add(weekStart)) events = events + SampleAgenda.events(weekStart, originHour, zone, allDayZone)
            weekStart = TimeRules.weekStart(weekStart, 1, zone)
        }
        return events.filter { it.startsAt.isBefore(to) && it.endsAt.isAfter(from) }.sortedWith(compareBy({ it.startsAt }, { it.id }))
    }

    /** @param zone the account's zone now, which an all-day event's bounds are checked against. */
    fun create(input: PersonalEventInput, zone: ZoneId): PersonalEvent {
        val event = event(validated(input, zone), nextId)
        nextId += 1
        events = events + event
        return event
    }

    /** The whole event is replaced, as the server's PATCH does. */
    fun update(id: Long, input: PersonalEventInput, zone: ZoneId): PersonalEvent {
        if (events.none { it.id == id }) throw Rejection.NotFound
        val event = event(validated(input, zone), id)
        events = events.map { if (it.id == id) event else it }
        return event
    }

    fun delete(id: Long) {
        if (events.none { it.id == id }) throw Rejection.NotFound
        events = events.filter { it.id != id }
    }

    companion object {
        /**
         * `eventInput` of the server, with its keys: a title of 1 to 200 characters once trimmed, an end after the
         * start, bounds on local midnights of `zone` when all-day, texts trimmed with an empty one null, lengths in
         * characters, a colour that is `#RRGGBB`.
         */
        fun validated(input: PersonalEventInput, zone: ZoneId): PersonalEventInput {
            val details = mutableMapOf<String, String>()
            fun bounded(text: String?, limit: Int, key: String): String? {
                val trimmed = text?.trim()?.takeIf { it.isNotEmpty() } ?: return null
                if (FakeTimetableServer.scalars(trimmed) > limit) {
                    details[key] = "at most $limit characters"
                    return null
                }
                return trimmed
            }

            val title = input.title.trim()
            if (title.isEmpty() || FakeTimetableServer.scalars(title) > EventDraft.MAX_TITLE_LENGTH) details["title"] = "must be 1 to 200 characters"
            if (!input.endsAt.isAfter(input.startsAt)) details["ends_at"] = "must be after starts_at"
            if (input.isAllDay && details.isEmpty() && (!isMidnight(input.startsAt, zone) || !isMidnight(input.endsAt, zone))) {
                details["all_day"] = "an all-day event must start and end at local midnight (${zone.id})"
            }
            val location = bounded(input.location, EventDraft.MAX_LOCATION_LENGTH, "location")
            val memo = bounded(input.memo, EventDraft.MAX_MEMO_LENGTH, "memo")
            var color = input.color?.trim()?.takeIf { it.isNotEmpty() }
            if (color != null && Rgb.parse(color) == null) {
                details["color"] = "must look like #RRGGBB"
                color = null
            }
            if (details.isNotEmpty()) throw Rejection.Validation(details)
            return PersonalEventInput(title = title, startsAt = input.startsAt, endsAt = input.endsAt, isAllDay = input.isAllDay, location = location, memo = memo, color = color)
        }

        /** `localMidnight` of the server: 00:00:00 in `zone`. */
        fun isMidnight(instant: Instant, zone: ZoneId): Boolean {
            val time = instant.atZone(zone)
            return time.hour == 0 && time.minute == 0 && time.second == 0 && time.nano == 0
        }

        private fun event(input: PersonalEventInput, id: Long): PersonalEvent = PersonalEvent(
            id = id, title = input.title, startsAt = input.startsAt, endsAt = input.endsAt, isAllDay = input.isAllDay,
            location = input.location, memo = input.memo, color = input.color,
        )
    }
}
