package com.slotremind.app.services

import com.slotremind.app.api.ApiResult
import com.slotremind.app.api.apiCall
import com.slotremind.app.api.apiCallNoBody
import com.slotremind.app.api.getOrThrow
import com.slotremind.app.model.AgendaItem
import com.slotremind.app.model.ApiFailure
import com.slotremind.app.model.ConflictRef
import com.slotremind.app.model.Evaluation
import com.slotremind.app.model.PersonalEvent
import com.slotremind.app.model.PersonalEventInput
import com.slotremind.app.model.TimeRules
import com.slotremind.app.model.displayTitle
import com.slotremind.app.support.XmlStrings
import com.slotremind.app.support.Zones
import com.slotremind.app.support.fakeServerApi
import com.slotremind.app.support.october
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * iOS `SampleEventsTests`: the events behind the fake server (docs/app-ios.md §9) — the sample week's events seeded
 * into memory, the server's rules it keeps for writes, the conflicts the 42 items get from events, and the way the
 * agenda follows what the event editor writes.
 */
class SampleEventsTest {
    /** Wednesday 2026-10-07 12:00 KST. */
    private val now: Instant = october(7, 12)
    private val weekStart: Instant = october(5)
    private val weekEnd: Instant = TimeRules.weekStart(weekStart, 1, Zones.seoul)
    private val strings = XmlStrings.en

    private fun server(allDayZone: ZoneId = Zones.seoul) = FakeEventServer(originHour = 9, zone = Zones.seoul, allDayZone = allDayZone)

    @Suppress("LongParameterList")
    private fun input(title: String, from: Instant, to: Instant, allDay: Boolean = false, location: String? = null, memo: String? = null, color: String? = null) =
        PersonalEventInput(title, from, to, allDay, location, memo, color)

    // ---------------------------------------------------------------- Seeding

    @Test
    fun aWeeksEventsAreTheSamplesSeededOnceInTheServersOrder() {
        val server = server()
        val events = server.events(weekStart, weekEnd)
        assertEquals(listOf("Dentist", "Study group", "Hackathon", "Rent due", "Laundry", "Gym"), events.map { it.title })
        val pattern = SampleAgenda.items(weekStart = weekStart, zone = Zones.seoul).filterIsInstance<PersonalEvent>().map { it.id }
        assertEquals("the same ids as the pattern", pattern.sorted(), events.map { it.id }.sorted())
        assertEquals("seeded once", 6, server.events(weekStart, weekEnd).size)
        assertEquals(12, server.events(weekStart, TimeRules.weekStart(weekStart, 2, Zones.seoul)).size)
        assertEquals(12, server.events.toSet().size)

        // Tuesday noon to Wednesday noon: what touches those 24 hours.
        assertEquals(listOf("Dentist"), server.events(october(6, 12), october(7, 12)).map { it.title })
        assertTrue("half-open", server.events(october(6, 13), october(7, 12)).isEmpty())
    }

    @Test
    fun anAllDayEventNeverConflictsAsOnTheServerATimedOneOverTheSameHoursDoes() {
        // Monday's evaluation hangs an hour after the origin; an all-day event over Monday covers it.
        val items = SampleAgenda.items(SampleAgenda.Variant.CONFLICTS, weekStart, zone = Zones.seoul)
        val evaluation = items.first { it.kind == AgendaItem.Kind.EVALUATION }
        val monday = PersonalEvent(id = 77, title = "Retreat", startsAt = weekStart, endsAt = TimeRules.day(weekStart, 1, Zones.seoul), isAllDay = true)
        val withAllDay = SampleAgenda.week(weekStart, 9, Zones.seoul, SampleAgenda.Variant.CONFLICTS, events = listOf(monday))
        val marked = withAllDay.first { it.key == evaluation.key }
        assertEquals("the class stays, the all-day event is left out", listOf("Operating systems"), marked.conflicts.map { it.title })
        // Timed over the same day, it does conflict — listed by start: the retreat begins at midnight.
        val withTimed = SampleAgenda.week(weekStart, 9, Zones.seoul, SampleAgenda.Variant.CONFLICTS, events = listOf(monday.copy(isAllDay = false)))
        assertEquals(listOf("Retreat", "Operating systems"), withTimed.first { it.key == evaluation.key }.conflicts.map { it.title })
    }

    @Test
    fun theAllDayEventsAreSeededOnTheAccountsMidnightsNotTheDevices() {
        val inSeoul = server().events(weekStart, weekEnd).first { it.title == "Hackathon" }
        val inParis = server(allDayZone = Zones.paris).events(weekStart, weekEnd).first { it.title == "Hackathon" }
        assertEquals(october(9), inSeoul.startsAt)
        assertEquals(october(11), inSeoul.endsAt)
        assertEquals(october(9, zone = Zones.paris), inParis.startsAt)
        assertEquals(october(11, zone = Zones.paris), inParis.endsAt)
    }

    // ---------------------------------------------------------------- Writes

    @Test
    fun anEventIsCreatedChangedWholeAndDeletedWhatIsNotThereIsA404() {
        val server = server()
        server.events(weekStart, weekEnd)
        val created = server.create(input(" Board games ", october(11, 13), october(11, 14), location = "Cluster 1", color = "#F4D2EE"), Zones.seoul)
        assertEquals(5000L, created.id)
        assertEquals("Board games", created.title)
        assertFalse(created.isAllDay)
        assertEquals("Board games", server.events(weekStart, weekEnd).map { it.title }.last())

        val changed = server.update(created.id, input("Chess", october(11, 15), october(11, 16)), Zones.seoul)
        assertEquals(created.id, changed.id)
        assertEquals("Chess", changed.title)
        assertNull("the whole event is replaced", changed.location)
        assertNull(changed.color)
        assertEquals(1, server.events(weekStart, weekEnd).count { it.id == created.id })

        server.delete(created.id)
        assertFalse(server.events(weekStart, weekEnd).any { it.id == created.id })
        assertThrows(FakeEventServer.Rejection.NotFound::class.java) { server.delete(created.id) }
        assertThrows(FakeEventServer.Rejection.NotFound::class.java) { server.update(99, input("x", october(11, 15), october(11, 16)), Zones.seoul) }
        val next = server.create(input("Again", october(11, 13), october(11, 14)), Zones.seoul)
        assertEquals("ids are never reused", 5001L, next.id)
    }

    @Test
    fun anEventInputIsCheckedAsTheServerChecksItWithTheServersKeys() {
        val longTitle = "t".repeat(201)
        val longLocation = "l".repeat(201)
        val longMemo = "m".repeat(2001)
        val cases = listOf(
            input("", october(7, 10), october(7, 11)) to setOf("title"),
            input("  ", october(7, 10), october(7, 11)) to setOf("title"),
            input(longTitle, october(7, 10), october(7, 11)) to setOf("title"),
            input("x", october(7, 10), october(7, 10)) to setOf("ends_at"),
            input("x", october(7, 11), october(7, 10)) to setOf("ends_at"),
            input("x", october(7, 10), october(8), allDay = true) to setOf("all_day"),
            // Midnights of Paris are not midnights of Seoul.
            input("x", october(7, zone = Zones.paris), october(8, zone = Zones.paris), allDay = true) to setOf("all_day"),
            // The bounds are not looked at while something else is wrong, as on the server.
            input("", october(7, 10), october(8), allDay = true) to setOf("title"),
            input("x", october(7, 10), october(7, 11), location = longLocation) to setOf("location"),
            input("x", october(7, 10), october(7, 11), memo = longMemo) to setOf("memo"),
            input("x", october(7, 10), october(7, 11), color = "red") to setOf("color"),
            input("", october(7, 11), october(7, 10), location = longLocation, memo = longMemo, color = "#12345") to setOf("title", "ends_at", "location", "memo", "color"),
        )
        for ((input, keys) in cases) {
            val rejection = assertThrows(FakeEventServer.Rejection.Validation::class.java) { FakeEventServer.validated(input, Zones.seoul) }
            assertEquals("$input", keys, rejection.details.keys)
        }
    }

    @Test
    fun textsAreTrimmedAndBlanksBecomeNullAnAllDayEventOnTheAccountsMidnightsPasses() {
        val timed = FakeEventServer.validated(input(" Dentist ", october(7, 10), october(7, 11), location = "  ", memo = " m ", color = " #fbd5dc "), Zones.seoul)
        assertEquals("Dentist", timed.title)
        assertNull(timed.location)
        assertEquals("m", timed.memo)
        assertEquals("#fbd5dc", timed.color)
        assertFalse(timed.isAllDay)

        assertTrue(FakeEventServer.validated(input("x", october(7), october(9), allDay = true), Zones.seoul).isAllDay)
        assertTrue(FakeEventServer.validated(input("x", october(7, zone = Zones.paris), october(8, zone = Zones.paris), allDay = true), Zones.paris).isAllDay)
    }

    @Test
    fun midnightIs000000OfTheZone() {
        assertTrue(FakeEventServer.isMidnight(october(7), Zones.seoul))
        assertFalse(FakeEventServer.isMidnight(october(7), Zones.paris))
        assertFalse(FakeEventServer.isMidnight(october(7).plusSeconds(30), Zones.seoul))
        assertFalse(FakeEventServer.isMidnight(october(7, 0, 0, 1), Zones.seoul))
    }

    // ---------------------------------------------------------------- Conflicts

    @Test
    fun the42ItemsConflictsComeFromTheClassesAndTheEventsAClassFirstWhenTheyStartTogether() {
        val items = SampleAgenda.items(weekStart = weekStart, zone = Zones.seoul)
        val window = items.first { it.kind == AgendaItem.Kind.SLOT_WINDOW && it.hasConflict }
        assertEquals(listOf("Dentist"), window.conflicts.map { it.title })
        assertEquals(ConflictRef.Kind.EVENT, window.conflicts[0].kind)
        val evaluation = items.first { it.kind == AgendaItem.Kind.EVALUATION && it.hasConflict }
        assertEquals(listOf(ConflictRef.Kind.CLASS_OCCURRENCE), evaluation.conflicts.map { it.kind })

        // An evaluation over a class and an event that begin together, and an event that ends as it begins.
        val week = SampleAgenda.week(weekStart, 9, Zones.seoul, SampleAgenda.Variant.CONFLICTS)
        val philosophers = week.filterIsInstance<Evaluation>().first()
        val together = PersonalEvent(900, "Together", philosophers.beginAt.minusSeconds(1800), philosophers.endAt, false)
        val before = PersonalEvent(901, "Before", philosophers.beginAt.minusSeconds(3600), philosophers.beginAt, false)
        val marked = SampleAgenda.withConflicts(week + listOf(together, before)).filterIsInstance<Evaluation>().first()
        assertEquals(listOf("Operating systems", "Together"), marked.conflicts.map { it.title })
        assertEquals(listOf(ConflictRef.Kind.CLASS_OCCURRENCE, ConflictRef.Kind.EVENT), marked.conflicts.map { it.kind })
    }

    // ---------------------------------------------------------------- Over HTTP

    @Test
    fun theEventOperationsAnswerOverHttpTheAgendaFollowsThemAndASlotWindowGetsItsConflict() = runTest {
        val server = FakeServerInterceptor(now = now, zone = Zones.seoul)
        val api = fakeServerApi(server, FakeServerInterceptor.SESSION_TOKEN)
        suspend fun agenda(): List<AgendaItem> = apiCall { api.getAgenda(weekStart, weekEnd) }.getOrThrow().items
        val before = agenda()
        assertEquals(
            listOf("Dentist", "Gym", "Hackathon", "Laundry", "Rent due", "Study group"),
            before.filterIsInstance<PersonalEvent>().map { it.displayTitle(strings) }.sorted(),
        )
        // Wednesday's slot window hangs half an hour after the origin hour, which the server took from `now`.
        val origin = server.originHour
        val windowStart = october(7, origin, 30).epochSecond
        val window = before.first { it.key == "slot_window:$windowStart" }
        assertFalse("Wednesday's window is open over nothing", window.hasConflict)

        // Coffee during Wednesday's slot window.
        val created = apiCall { api.createEvent(input("Coffee", october(7, origin, 45), october(7, origin + 1, 15), location = "Café")) }.getOrThrow()
        assertEquals("Coffee", created.title)
        assertTrue(created.id >= 5000)
        val with = agenda()
        assertTrue(with.any { it.key == "event:${created.id}" })
        assertEquals("the window has its conflict now", listOf("Coffee"), with.first { it.key == window.key }.conflicts.map { it.title })

        // Moved to Sunday: the window is clear again, and the whole event was replaced.
        val moved = apiCall { api.updateEvent(created.id, input("Coffee", october(11, 9), october(11, 10))) }.getOrThrow()
        assertNull(moved.location)
        assertTrue(agenda().first { it.key == window.key }.conflicts.isEmpty())

        assertEquals(ApiResult.Success(Unit, 204), apiCallNoBody { api.deleteEvent(created.id) })
        assertFalse(agenda().any { it.key == "event:${created.id}" })
        assertEquals(ApiResult.Failure(ApiFailure.NotFound), apiCall { api.updateEvent(created.id, input("x", october(11, 9), october(11, 10))) })

        // A 400 as the app reads it: an all-day event on another zone's midnights.
        val refused = apiCall { api.createEvent(input("x", october(7, zone = Zones.paris), october(8, zone = Zones.paris), allDay = true)) }
        assertEquals(setOf("all_day"), ((refused as ApiResult.Failure).failure as ApiFailure.Validation).fields.keys)

        // On the account's midnights it passes and reaches the all-day strip.
        val allDay = apiCall { api.createEvent(input("Retreat", october(11), october(12), allDay = true)) }.getOrThrow()
        assertTrue(allDay.isAllDay)
        assertTrue(agenda().any { it.key == "event:${allDay.id}" && it.isAllDay })
    }

    @Test
    fun eachAccountHasItsOwnEventsAndTheTimeZoneScenariosStudentLivesInAnotherZone() = runTest {
        val server = FakeServerInterceptor(UiTestOptions(scenario = UiTestOptions.Scenario.TIME_ZONE), now = now, zone = Zones.seoul)
        val student = fakeServerApi(server, FakeServerInterceptor.SESSION_TOKEN)
        val demo = fakeServerApi(server, FakeServerInterceptor.DEMO_SESSION_TOKEN)
        val zone = ZoneId.of(server.studentZoneId)
        assertTrue(zone.rules.getOffset(now) != Zones.seoul.rules.getOffset(now))

        apiCall { student.createEvent(input("Mine", october(11, 9), october(11, 10))) }.getOrThrow()
        suspend fun titles(api: com.slotremind.app.api.SlotRemindApi) =
            apiCall { api.getAgenda(weekStart, weekEnd) }.getOrThrow().items.filterIsInstance<PersonalEvent>().map { it.title }
        assertTrue(titles(student).contains("Mine"))
        assertFalse(titles(demo).contains("Mine"))

        // The student's all-day events were stored on that zone's midnights; a new one must be too.
        val hackathon = apiCall { student.getAgenda(weekStart, weekEnd) }.getOrThrow().items.first { it is PersonalEvent && it.title == "Hackathon" }
        assertTrue(FakeEventServer.isMidnight(hackathon.startsAt, zone))
        assertFalse(FakeEventServer.isMidnight(hackathon.startsAt, Zones.seoul))
        val refused = apiCall { student.createEvent(input("x", october(11), october(12), allDay = true)) }
        assertTrue("Seoul's midnights were accepted", refused is ApiResult.Failure && refused.failure is ApiFailure.Validation)
        val accepted = apiCall { student.createEvent(input("y", october(11, zone = zone), october(12, zone = zone), allDay = true)) }
        assertTrue("the account's midnights were refused", accepted is ApiResult.Success)
    }
}
