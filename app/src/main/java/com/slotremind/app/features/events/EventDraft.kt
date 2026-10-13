@file:UseSerializers(InstantSerializer::class, LocalDateSerializer::class)

package com.slotremind.app.features.events

import com.slotremind.app.api.InstantSerializer
import com.slotremind.app.api.LocalDateSerializer
import com.slotremind.app.features.timetable.ColorChoice
import com.slotremind.app.features.timetable.FormIssue
import com.slotremind.app.features.timetable.TimetableItemDraft
import com.slotremind.app.model.PersonalEvent
import com.slotremind.app.model.PersonalEventInput
import com.slotremind.app.model.TimeRules
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers

/**
 * A personal event while the editor has it (docs/app-ios.md §4, §5.4): what the fields hold as they are typed, both
 * ways of saying when it is, and what all of it comes to when it is sent. A value: each edit gives a new draft.
 *
 * A timed event is two instants, picked in the device's zone. An all-day event is two days, the first and the last,
 * and goes to the server as the midnights that bound them in the zone the server keeps for the user — not the
 * device's: the server accepts nothing but its own zone's midnights. Both are kept while the switch is turned, so
 * turning all-day on and off again loses neither the days nor the times. Serializable, so that `rememberSaveable`
 * keeps the draft across a process death (app-android.md §3.3).
 */
@Serializable
data class EventDraft(
    val title: String,
    val isAllDay: Boolean,
    /** The timed bounds: instants, shown in the device's zone. Kept while all-day is on. */
    val start: Instant,
    val end: Instant,
    /** The all-day bounds: days, both included. Kept while all-day is off. */
    val firstDay: LocalDate,
    val lastDay: LocalDate,
    val location: String,
    val memo: String,
    val color: ColorChoice,
) {
    // The two ways of saying when

    /**
     * Turns the all-day switch, keeping the dates: on, the days become the ones the times fall on; off, the times
     * move onto the days, at the hours they had. An end that would not come after the start — the days were brought
     * together — is put an hour after it.
     */
    fun settingAllDay(on: Boolean, zone: ZoneId): EventDraft {
        if (on == isAllDay) return this
        if (on) {
            val first = start.atZone(zone).toLocalDate()
            return copy(isAllDay = true, firstDay = first, lastDay = lastDay(end, first, zone))
        }
        val newStart = TimeRules.instantAt(firstDay, TimeRules.wallClockMinutes(start, zone), zone)
        var newEnd = TimeRules.instantAt(lastDay, TimeRules.wallClockMinutes(end, zone), zone)
        if (!newEnd.isAfter(newStart)) newEnd = newStart.plus(DEFAULT_DURATION)
        return copy(isAllDay = false, start = newStart, end = newEnd)
    }

    /** Moves the start, taking the end along so that the event stays as long as it was. */
    fun movingStart(to: Instant): EventDraft {
        val duration = Duration.between(start, end)
        return copy(start = to, end = to.plus(if (duration.isNegative) Duration.ZERO else duration))
    }

    /** Moves the first day, taking the last day along when it would be left behind. */
    fun movingFirstDay(to: LocalDate): EventDraft = copy(firstDay = to, lastDay = if (lastDay < to) to else lastDay)

    /** Moves the last day; it is never before the first. */
    fun movingLastDay(to: LocalDate): EventDraft = copy(lastDay = maxOf(to, firstDay))

    /**
     * Moves the end; it comes at least a minute after the start — the lower bound iOS gives its picker, applied to
     * what was picked since the Material pickers take a day and a time apart and cannot be bounded together.
     */
    fun movingEnd(to: Instant): EventDraft = copy(end = maxOf(to, start.plus(MINIMUM_DURATION)))

    // What the pickers hold: a day and a time of day, one at a time (app-android.md §3.2)

    /** The start on another day at the time of day it has, in `zone` — the device's; the end follows ([movingStart]). */
    fun settingStartDay(day: LocalDate, zone: ZoneId): EventDraft =
        movingStart(TimeRules.instantAt(day, TimeRules.wallClockMinutes(start, zone), zone))

    /** The start at another time of the day it is on. */
    fun settingStartMinute(minute: Int, zone: ZoneId): EventDraft =
        movingStart(TimeRules.instantAt(start.atZone(zone).toLocalDate(), minute, zone))

    /** The end on another day at the time of day it has ([movingEnd]). */
    fun settingEndDay(day: LocalDate, zone: ZoneId): EventDraft =
        movingEnd(TimeRules.instantAt(day, TimeRules.wallClockMinutes(end, zone), zone))

    /** The end at another time of the day it is on ([movingEnd]). */
    fun settingEndMinute(minute: Int, zone: ZoneId): EventDraft =
        movingEnd(TimeRules.instantAt(end.atZone(zone).toLocalDate(), minute, zone))

    // What is sent

    /**
     * Whether the fields hold something else than `other`'s: what "Cancel" would throw away. Only the bounds in use
     * count — the ones the switch hides are a convenience, not a change.
     */
    fun differs(other: EventDraft): Boolean {
        if (title != other.title || isAllDay != other.isAllDay || location != other.location || memo != other.memo ||
            color != other.color
        ) {
            return true
        }
        if (isAllDay) return firstDay != other.firstDay || lastDay != other.lastDay
        return start != other.start || end != other.end
    }

    /**
     * The event as the server takes it: texts trimmed as the server trims them, an empty one left out; a timed
     * event's instants to the minute; an all-day event's days as the midnights that bound them in `allDayZone`, the
     * zone the server keeps for the user.
     */
    fun input(allDayZone: ZoneId): PersonalEventInput {
        val (startsAt, endsAt) = if (isAllDay) {
            firstDay.atStartOfDay(allDayZone).toInstant() to lastDay.plusDays(1).atStartOfDay(allDayZone).toInstant()
        } else {
            toTheMinute(start) to toTheMinute(end)
        }
        return PersonalEventInput(
            title = TimetableItemDraft.trimmed(title) ?: "",
            startsAt = startsAt,
            endsAt = endsAt,
            isAllDay = isAllDay,
            location = TimetableItemDraft.trimmed(location),
            memo = TimetableItemDraft.trimmed(memo),
            color = color.hex,
        )
    }

    /**
     * What can be told is wrong before the server is asked: no title, a text longer than the spec allows, an end
     * that is not after the start, a last day before the first.
     */
    val localErrors: EventFormErrors
        get() {
            val title = TimetableItemDraft.trimmed(title) ?: ""
            val time = when {
                isAllDay && lastDay < firstDay -> listOf(FormIssue.PeriodReversed)
                !isAllDay && !toTheMinute(end).isAfter(toTheMinute(start)) -> listOf(FormIssue.EndNotAfterStart)
                else -> emptyList()
            }
            return EventFormErrors(
                title = when {
                    title.isEmpty() -> FormIssue.TitleMissing
                    TimetableItemDraft.scalarCount(title) > MAX_TITLE_LENGTH -> FormIssue.TitleTooLong
                    else -> null
                },
                time = time,
                location = TimetableItemDraft.trimmed(location)
                    ?.takeIf { TimetableItemDraft.scalarCount(it) > MAX_LOCATION_LENGTH }?.let { FormIssue.LocationTooLong },
                memo = TimetableItemDraft.trimmed(memo)
                    ?.takeIf { TimetableItemDraft.scalarCount(it) > MAX_MEMO_LENGTH }?.let { FormIssue.MemoTooLong },
            )
        }

    companion object {
        /** The spec's `maxLength` values: counted in Unicode scalars, as JSON Schema counts, on the trimmed text. */
        const val MAX_TITLE_LENGTH = 200
        const val MAX_LOCATION_LENGTH = 200
        const val MAX_MEMO_LENGTH = 2000

        /** How long a new event is. */
        val DEFAULT_DURATION: Duration = Duration.ofHours(1)

        /** The least an end comes after the start in the pickers. */
        val MINIMUM_DURATION: Duration = Duration.ofMinutes(1)

        /** The times an all-day event gets when it is turned into a timed one: 09:00 on its first day to 10:00 on its last. */
        const val DEFAULT_START_MINUTE = 9 * 60
        const val DEFAULT_END_MINUTE = 10 * 60

        /** A new timed event from `start` for an hour, in `zone` — the device's. */
        fun newFrom(start: Instant, zone: ZoneId): EventDraft {
            val end = start.plus(DEFAULT_DURATION)
            val firstDay = start.atZone(zone).toLocalDate()
            return EventDraft(
                title = "",
                isAllDay = false,
                start = start,
                end = end,
                firstDay = firstDay,
                lastDay = lastDay(end, firstDay, zone),
                location = "",
                memo = "",
                color = ColorChoice.Standard,
            )
        }

        /**
         * An event as the server has it. The days of an all-day event are read in `allDayZone`, the server's zone,
         * where its bounds are midnights; its times, should it become a timed event, are the defaults on those days
         * in `zone`, the device's.
         */
        fun of(event: PersonalEvent, zone: ZoneId, allDayZone: ZoneId): EventDraft {
            val color = ColorChoice.of(event.color)
            if (event.isAllDay) {
                val firstDay = event.startsAt.atZone(allDayZone).toLocalDate()
                val lastDay = lastDay(event.endsAt, firstDay, allDayZone)
                return EventDraft(
                    title = event.title,
                    isAllDay = true,
                    start = TimeRules.instantAt(firstDay, DEFAULT_START_MINUTE, zone),
                    end = TimeRules.instantAt(lastDay, DEFAULT_END_MINUTE, zone),
                    firstDay = firstDay,
                    lastDay = lastDay,
                    location = event.location ?: "",
                    memo = event.memo ?: "",
                    color = color,
                )
            }
            val firstDay = event.startsAt.atZone(zone).toLocalDate()
            return EventDraft(
                title = event.title,
                isAllDay = false,
                start = event.startsAt,
                end = event.endsAt,
                firstDay = firstDay,
                lastDay = lastDay(event.endsAt, firstDay, zone),
                location = event.location ?: "",
                memo = event.memo ?: "",
                color = color,
            )
        }

        /**
         * The day a timed event's last moment falls on — its end less a second, so that an end at midnight is still
         * the day before — and never before `first`.
         */
        fun lastDay(end: Instant, first: LocalDate, zone: ZoneId): LocalDate =
            maxOf(first, end.minusSeconds(1).atZone(zone).toLocalDate())

        /** A time picker may keep seconds; the server is told whole minutes. */
        fun toTheMinute(instant: Instant): Instant = instant.truncatedTo(ChronoUnit.MINUTES)
    }
}
