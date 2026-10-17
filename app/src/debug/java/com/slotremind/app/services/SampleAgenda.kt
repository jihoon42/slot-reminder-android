package com.slotremind.app.services

import com.slotremind.app.model.Agenda
import com.slotremind.app.model.AgendaItem
import com.slotremind.app.model.ClassOccurrence
import com.slotremind.app.model.ConflictRef
import com.slotremind.app.model.Evaluation
import com.slotremind.app.model.PersonalEvent
import com.slotremind.app.model.ServerLocale
import com.slotremind.app.model.SlotWindow
import com.slotremind.app.model.TimeRules
import com.slotremind.app.model.Timetable
import com.slotremind.app.model.User
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * A made-up week, the one fixture behind everything that runs without a server (docs/app-ios.md §9): the fake
 * server answers with it, previews draw it and tests read it. It is built from the `model/` types — the
 * serialization types — so what it holds is what the server could send; logins are invented.
 *
 * Every week has the same pattern, so there is always something upcoming and any week the grid moves to has
 * content. The pattern hangs on an origin hour rather than fixed times of day: the server picks the hour after the
 * current one ([originHour]), so whenever the app is started the pattern is about an hour ahead — on the first
 * screen in the daytime, and with its slot windows still whole.
 *
 * The classes are not part of the pattern: they are the occurrences of timetable sets ([SampleTimetables], or the
 * sets the fake server holds after the Timetable tab changed them). The events are the pattern's until the fake
 * server has seeded them into its memory ([FakeEventServer]), where the event editor writes them. The evaluations
 * and slot windows get the classes and events they overlap as conflicts, as the server computes them.
 */
object SampleAgenda {
    /** The pattern's shapes: the full week and the single states of docs/design.md §6. */
    enum class Variant {
        /** Everything at once: what the fake server sends. */
        FULL,

        /** Nothing: the reassuring week. */
        EMPTY,

        /** Open slot windows only. */
        SLOT_WINDOWS_ONLY,

        /** Classes and evaluations that do not touch. */
        EVALUATIONS,

        /** An evaluation over a class and a slot window over an event, both marked by the server. */
        CONFLICTS,

        /** All-day events: one over two days, and a day with three. */
        ALL_DAY,

        /** A class from 06:40 and an event until 23:30: items at the edges of the day. */
        DAY_EDGES,

        /** An event from 23:00 to 00:30: cut in two at midnight. */
        PAST_MIDNIGHT,
    }

    /** The hours the pattern may hang on: its last item ends 4 h 15 min later, by 23:15 at the latest. */
    val ORIGIN_HOURS = 8..19

    /** The logins of the two accounts the fake server knows: the reviewer's demo account and a regular student. */
    const val DEMO_LOGIN = "demo"
    const val STUDENT_LOGIN = "student1"

    /**
     * The hour to hang the pattern on: the hour after the current one, kept within [ORIGIN_HOURS]. An hour ahead
     * because an open slot window loses the part that has begun (docs/app-ios.md §4): the pattern's windows start
     * half an hour or more past the origin, so for half an hour after launch none of them is cut. From 20:00 the
     * origin stays at 19 and today's windows can be cut; the windows of the days before today are gone whatever
     * the hour, which is why the smoke test looks at next week's.
     */
    fun originHour(now: Instant, zone: ZoneId): Int {
        val hour = TimeRules.wallClockMinutes(now, zone) / 60
        return (hour + 1).coerceIn(ORIGIN_HOURS)
    }

    /**
     * `getAgenda` for `[from, to)`: the pattern of every week the range touches, cut to the range, in the server's
     * order (start, then class, event, evaluation, slot window).
     *
     * @param login whose agenda it is: the evaluations name this login as the user.
     * @param lastSyncAt when 42 was last read for this user; null for the demo account, which has no sync.
     * @param timetables the sets whose cells become the classes; the sample sets as of `now` when null.
     * @param events the events touching the range — the fake server's memory; the pattern's when null.
     */
    @Suppress("LongParameterList")
    fun agenda(
        from: Instant,
        to: Instant,
        now: Instant,
        originHour: Int,
        zone: ZoneId,
        variant: Variant = Variant.FULL,
        login: String = DEMO_LOGIN,
        lastSyncAt: Instant?,
        timetables: List<Timetable>? = null,
        events: List<PersonalEvent>? = null,
    ): Agenda {
        val sets = timetables ?: SampleTimetables.sets(now, originHour, zone)
        val items = mutableListOf<AgendaItem>()
        val patternEvents = mutableListOf<PersonalEvent>()
        var weekStart = TimeRules.weekStart(from, zone)
        while (weekStart.isBefore(to)) {
            val pieces = pieces(weekStart, originHour, zone, variant, login, sets)
            items += pieces.items
            patternEvents += pieces.events
            weekStart = TimeRules.weekStart(weekStart, 1, zone)
        }
        items += events ?: patternEvents
        val inRange = ordered(withConflicts(items)).filter { it.startsAt.isBefore(to) && it.endsAt.isAfter(from) }
        return Agenda(from = from, to = to, generatedAt = now, lastSyncAt = lastSyncAt, items = inRange)
    }

    /**
     * The pattern's events of one week, as the fake server seeds them: the all-day ones bounded by midnights of
     * `allDayZone` — the account's zone on the server — as the real server stores them.
     */
    fun events(weekStart: Instant, originHour: Int, zone: ZoneId, allDayZone: ZoneId): List<PersonalEvent> =
        Pattern(weekStart, originHour, zone, allDayZone).events

    /** One week of the pattern as the screens' own type, for previews and tests. */
    fun items(
        variant: Variant = Variant.FULL,
        weekStart: Instant,
        originHour: Int = 9,
        zone: ZoneId,
        login: String = DEMO_LOGIN,
    ): List<AgendaItem> = week(weekStart, originHour, zone, variant, login)

    /** The week's number, which the ids of its evaluations and events hang on, as the server's would change from week to week. */
    fun weekNumber(weekStart: Instant): Long = Math.round(weekStart.epochSecond / 604_800.0)

    /**
     * The id of an evaluation of the week: 1 is Monday's (the user evaluates), 2 Thursday's (the user is
     * evaluated). What a notification of the fake server points at.
     */
    fun evaluationId(weekStart: Instant, ordinal: Long): Long = weekNumber(weekStart) * 10 + ordinal

    /** Tuesday's open slot window of the week, three to four hours past the origin: what the fake server's slot reminder points at. */
    fun tuesdayWindow(weekStart: Instant, originHour: Int, zone: ZoneId): Pair<Instant, Instant> {
        val pattern = Pattern(weekStart, originHour, zone)
        return pattern.at(1, 180) to pattern.at(1, 240)
    }

    /** Friday's 15-minute slot window of the week, an hour past the origin: the slot left open during the week's exam (`SampleExams`). */
    fun fridaySlot(weekStart: Instant, originHour: Int, zone: ZoneId): Pair<Instant, Instant> {
        val pattern = Pattern(weekStart, originHour, zone)
        return pattern.at(4, 60) to pattern.at(4, 75)
    }

    /** The moment previews are drawn at: Wednesday 2026-10-07, 10:20 in `zone` — inside the pattern when it hangs on the default origin of 09:00. */
    fun previewNow(zone: ZoneId): Instant = LocalDateTime.of(2026, 10, 7, 10, 20).atZone(zone).toInstant()

    /** The account the reviewer login of the fake server gives: the demo user, in the device's zone. */
    fun user(zone: ZoneId): User = User(
        id = -1, login = DEMO_LOGIN, displayName = "Demo Student", imageUrl = null, campusId = 78,
        timeZoneId = zone.id, locale = ServerLocale.EN, isDemo = true, createdAt = CREATED_AT,
    )

    /** The account a 42 login gives on the fake server: a regular student, whose 42 data is synced and whose zone on the server may not be the device's. */
    fun student(zoneId: String): User = User(
        id = 4242, login = STUDENT_LOGIN, displayName = "Sample Student", imageUrl = null, campusId = 78,
        timeZoneId = zoneId, locale = ServerLocale.EN, isDemo = false, createdAt = CREATED_AT,
    )

    /** 2026-08-31T00:00:00Z. */
    private val CREATED_AT: Instant = Instant.ofEpochSecond(1_788_220_800)

    // ---------------------------------------------------------------- The pattern

    /**
     * One week of a variant with its conflicts, in the server's order.
     *
     * @param timetables the sets whose cells become the week's classes; the sample sets as of the week itself when
     *   null — what previews and tests of one week mean.
     * @param events the week's events; the pattern's own when null.
     */
    @Suppress("LongParameterList")
    fun week(
        start: Instant,
        originHour: Int,
        zone: ZoneId,
        variant: Variant,
        login: String = DEMO_LOGIN,
        timetables: List<Timetable>? = null,
        events: List<PersonalEvent>? = null,
    ): List<AgendaItem> {
        val pieces = pieces(start, originHour, zone, variant, login, timetables)
        return ordered(withConflicts(pieces.items + (events ?: pieces.events)))
    }

    private class Pieces(val items: List<AgendaItem>, val events: List<PersonalEvent>)

    /** One week of a variant before its conflicts are known: the classes, evaluations and slot windows, and — apart, so that the server's memory can stand in for them — the pattern's events. */
    @Suppress("LongParameterList")
    private fun pieces(
        weekStart: Instant,
        originHour: Int,
        zone: ZoneId,
        variant: Variant,
        login: String,
        timetables: List<Timetable>?,
    ): Pieces {
        val pattern = Pattern(weekStart, originHour, zone, login = login)
        val sets = timetables ?: SampleTimetables.sets(weekStart, originHour, zone)
        val classes = SampleTimetables.occurrences(sets, weekStart, TimeRules.weekStart(weekStart, 1, zone), zone)

        /** The classes on some days of the week, 0 = Monday. */
        fun lessons(days: Set<Int>): List<AgendaItem> = classes.filter { pattern.dayIndex(it.startsAt) in days }
        return when (variant) {
            Variant.FULL -> Pieces(
                lessons((0..6).toSet()) + listOf(
                    pattern.mondayEvaluation, pattern.tuesdayWindow, pattern.wednesdaySlot, pattern.thursdayEvaluation, pattern.fridaySlot,
                ),
                pattern.events,
            )
            Variant.EMPTY -> Pieces(emptyList(), emptyList())
            Variant.SLOT_WINDOWS_ONLY -> Pieces(listOf(pattern.slot(2, 30, 90), pattern.slot(4, 60, 75)), emptyList())
            Variant.EVALUATIONS -> Pieces(lessons(setOf(2, 3)) + listOf(pattern.wednesdaySlot, pattern.thursdayEvaluation), listOf(pattern.studyGroup))
            Variant.CONFLICTS -> Pieces(lessons(setOf(0)) + listOf(pattern.mondayEvaluation, pattern.tuesdayWindow), listOf(pattern.dentist))
            Variant.ALL_DAY -> Pieces(listOf(pattern.fridaySlot, pattern.slot(2, 30, 90)), listOf(pattern.hackathon, pattern.rentDue, pattern.laundry))
            Variant.DAY_EDGES -> Pieces(lessons(setOf(2)) + listOf(pattern.wednesdaySlot, pattern.swimming), listOf(pattern.nightShift(1350, 1410)))
            Variant.PAST_MIDNIGHT -> Pieces(lessons(setOf(2)) + listOf(pattern.wednesdaySlot), listOf(pattern.nightShift(1380, 1470)))
        }
    }

    /**
     * Every evaluation and slot window with the classes and events among `items` that it overlaps, as the server
     * computes them (`schedule.Conflicts`): by start, a class before an event, then by id. Half-open, as there:
     * what ends when the item begins is no conflict. All-day events never are one (`schedule.Collides`,
     * data-model.md §6): they stay in the agenda and out of `conflicts`.
     */
    fun withConflicts(items: List<AgendaItem>): List<AgendaItem> = items.map { item ->
        when (item) {
            is Evaluation -> item.copy(conflicts = conflicts(item.beginAt, item.endAt, items))
            is SlotWindow -> item.copy(conflicts = conflicts(item.beginAt, item.endAt, items))
            is ClassOccurrence, is PersonalEvent -> item
        }
    }

    /** The classes and events among `items` that overlap `[begin, end)`, as the server lists them on a 42 item — an exam's too (`SampleExams`). */
    fun conflicts(begin: Instant, end: Instant, among: List<AgendaItem>): List<ConflictRef> =
        among.mapNotNull { item ->
            when (item) {
                is ClassOccurrence -> ConflictRef(ConflictRef.Kind.CLASS_OCCURRENCE, item.itemId, item.title, item.startsAt, item.endsAt)
                is PersonalEvent -> if (item.isAllDay) null else ConflictRef(ConflictRef.Kind.EVENT, item.id, item.title, item.startsAt, item.endsAt)
                is Evaluation, is SlotWindow -> null
            }
        }
            .filter { it.startsAt.isBefore(end) && begin.isBefore(it.endsAt) }
            .sortedWith(compareBy<ConflictRef> { it.startsAt }.thenBy { it.kind != ConflictRef.Kind.CLASS_OCCURRENCE }.thenBy { it.id ?: 0 })

    /** The server's order: start, then class, event, evaluation, slot window. */
    fun ordered(items: List<AgendaItem>): List<AgendaItem> = items.sortedWith(compareBy<AgendaItem> { it.startsAt }.thenBy { rank(it) })

    private fun rank(item: AgendaItem): Int = when (item) {
        is ClassOccurrence -> 0
        is PersonalEvent -> 1
        is Evaluation -> 2
        is SlotWindow -> 3
    }

    /**
     * The pieces of one week. Days are 0 = Monday … 6 = Sunday; times are minutes after the origin hour.
     *
     * @param allDayZone where the all-day events have their midnights: the account's zone on the server
     *   (data-model.md §3.3), the device's unless said otherwise.
     * @param login the user's own login, where the evaluations name them.
     */
    private class Pattern(
        val weekStart: Instant,
        val originHour: Int,
        val zone: ZoneId,
        allDayZone: ZoneId? = null,
        val login: String = DEMO_LOGIN,
    ) {
        val allDayZone: ZoneId = allDayZone ?: zone

        /** Ids change from week to week, as the server's would. */
        private val weekNumber: Long = weekNumber(weekStart)

        fun midnight(day: Int): Instant = TimeRules.day(weekStart, day, zone)

        /** The midnight that begins the same calendar day in the all-day zone. */
        fun allDayMidnight(day: Int): Instant = midnight(day).atZone(zone).toLocalDate().atStartOfDay(allDayZone).toInstant()

        /** Wall-clock time on a day of the week, as minutes after the origin hour. */
        fun at(day: Int, minutes: Int): Instant = clock(day, originHour * 60 + minutes)

        /** Wall-clock time on a day of the week, as minutes after midnight. */
        fun clock(day: Int, minutes: Int): Instant =
            midnight(day).atZone(zone).toLocalDate().atTime(minutes / 60, minutes % 60).atZone(zone).toInstant()

        /** Which day of the week `instant` is on, 0 = Monday. */
        fun dayIndex(instant: Instant): Int {
            val day = instant.atZone(zone).toLocalDate()
            return ChronoUnit.DAYS.between(weekStart.atZone(zone).toLocalDate(), day).toInt()
        }

        @Suppress("LongParameterList")
        fun event(
            id: Long,
            title: String,
            color: String? = null,
            place: String? = null,
            memo: String? = null,
            starts: Instant,
            ends: Instant,
            allDay: Boolean = false,
        ): PersonalEvent = PersonalEvent(
            id = weekNumber * 10 + id, title = title, startsAt = starts, endsAt = ends, isAllDay = allDay,
            location = place, memo = memo, color = color,
        )

        fun slot(day: Int, from: Int, to: Int): AgendaItem =
            SlotWindow(beginAt = at(day, from), endAt = at(day, to), chunkCount = (to - from) / 15, conflicts = emptyList())

        // ---- 42 items

        /** Monday: the user evaluates Philosophers — in the middle of Operating systems, while the timetable has that class there. */
        val mondayEvaluation: AgendaItem
            get() = Evaluation(
                id = weekNumber * 10 + 1, role = Evaluation.Role.CORRECTOR, status = Evaluation.Status.SCHEDULED,
                beginAt = at(0, 60), endAt = at(0, 90), durationSeconds = 1800,
                project = Evaluation.Project(1334, "Philosophers", "42cursus-philosophers"),
                team = Evaluation.Team(weekNumber * 10 + 1, "student2's group"), correctorLogin = login,
                correctedLogins = listOf("student2"), conflicts = emptyList(),
            )

        /** Tuesday: a slot window left open over the second half of the dentist appointment. */
        val tuesdayWindow: AgendaItem
            get() = slot(1, 180, 240)

        /** Wednesday: an open slot window, before the class without a colour. */
        val wednesdaySlot: AgendaItem
            get() = slot(2, 30, 90)

        /** Thursday: the user's own project is evaluated by someone 42 does not name yet. */
        val thursdayEvaluation: AgendaItem
            get() = Evaluation(
                id = weekNumber * 10 + 2, role = Evaluation.Role.CORRECTED, status = Evaluation.Status.SCHEDULED,
                beginAt = at(3, 210), endAt = at(3, 255), durationSeconds = 2700,
                project = Evaluation.Project(1331, "minishell", "42cursus-minishell"),
                team = Evaluation.Team(weekNumber * 10 + 2, "$login's group"), correctorLogin = null,
                correctedLogins = listOf(login, "student3"), conflicts = emptyList(),
            )

        /** Friday: a 15-minute slot window. */
        val fridaySlot: AgendaItem
            get() = slot(4, 60, 75)

        /** A class from 06:40, whatever the origin: the earliest block of any sample week. */
        val swimming: AgendaItem
            get() = ClassOccurrence(
                itemId = 4, timetableId = SampleTimetables.CURRENT_SET_ID, title = "Swimming", color = "#BFE9E4",
                location = "Pool", startsAt = clock(1, 400), endsAt = clock(1, 450),
            )

        // ---- Events

        /** Tuesday: a dentist appointment, under the second half of which a slot window is left open. */
        val dentist: PersonalEvent
            get() = event(1, "Dentist", color = "#FBD5DC", memo = "Check-up", starts = at(1, 150), ends = at(1, 240))

        /** Thursday: an event beside the morning's class (two lanes). */
        val studyGroup: PersonalEvent
            get() = event(2, "Study group", place = "Cluster 2", starts = at(3, 90), ends = at(3, 180))

        /** Friday has three all-day events; this one runs into Saturday. */
        val hackathon: PersonalEvent
            get() = event(3, "Hackathon", color = "#FBE7A6", starts = allDayMidnight(4), ends = allDayMidnight(6), allDay = true)

        val rentDue: PersonalEvent
            get() = event(4, "Rent due", starts = allDayMidnight(4), ends = allDayMidnight(5), allDay = true)

        val laundry: PersonalEvent
            get() = event(5, "Laundry", color = "#E1EFB5", starts = allDayMidnight(4), ends = allDayMidnight(5), allDay = true)

        /** Saturday morning. */
        val gym: PersonalEvent
            get() = event(6, "Gym", color = "#F4D2EE", starts = at(5, 30), ends = at(5, 90))

        /** Every event of the full week, in the order of their ids. */
        val events: List<PersonalEvent>
            get() = listOf(dentist, studyGroup, hackathon, rentDue, laundry, gym)

        /** Thursday night, in minutes after Thursday's midnight; past 1440 it runs into Friday. Fixed times of day, whatever the origin. */
        fun nightShift(from: Int, to: Int): PersonalEvent {
            val end = if (to > TimeRules.MINUTES_PER_DAY) clock(4, to - TimeRules.MINUTES_PER_DAY) else clock(3, to)
            return event(7, "Night shift", color = "#FFDCC2", starts = clock(3, from), ends = end)
        }
    }
}
