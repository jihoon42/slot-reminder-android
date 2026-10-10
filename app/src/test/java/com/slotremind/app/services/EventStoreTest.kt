@file:OptIn(ExperimentalCoroutinesApi::class)

package com.slotremind.app.services

import com.slotremind.app.api.ApiResult
import com.slotremind.app.api.getOrThrow
import com.slotremind.app.model.ApiFailure
import com.slotremind.app.model.PersonalEventInput
import com.slotremind.app.model.User
import com.slotremind.app.support.ScriptedServer
import com.slotremind.app.support.Users
import com.slotremind.app.support.Zones
import com.slotremind.app.support.json
import com.slotremind.app.support.networkFailure
import com.slotremind.app.support.status
import java.io.File
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * iOS `EventStoreTests`: the event store (docs/app-ios.md §6) against a scripted server — each write, what it
 * sends, what it does to the agenda, and how each way a write can fail comes back.
 */
class EventStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    inner class Harness(scope: TestScope, responses: List<ScriptedServer.Scripted>) {
        val server = ScriptedServer(responses)
        val api = ScriptedServer.api(server, { "fixture-session-token" })
        val agenda = AgendaStore(api, AgendaCache(File(folder.root, UUID.randomUUID().toString())), now = { Users.fixedNow }, zone = { Zones.seoul })
        val store = EventStore(api, agenda, scope.backgroundScope)

        suspend fun settle() {
            store.agendaReload?.join()
        }
    }

    private val user: User = Users.student

    /** Sunday 2026-10-11 13:15–14:15 KST. */
    private val timedInput = PersonalEventInput(
        title = "Board games", startsAt = Instant.ofEpochSecond(1_791_692_100), endsAt = Instant.ofEpochSecond(1_791_695_700),
        isAllDay = false, location = "Cluster 1", memo = null, color = "#F4D2EE",
    )

    /** Wednesday 2026-10-07, all day in Seoul. */
    private val allDayInput = PersonalEventInput(
        title = "Dentist", startsAt = Instant.ofEpochSecond(1_791_298_800), endsAt = Instant.ofEpochSecond(1_791_385_200),
        isAllDay = true, location = null, memo = "Check-up", color = null,
    )

    @Test
    fun aNewEventIsPostedWholeAllDaySaidEvenWhenFalseEmptyTextsLeftOutAndReachesTheAgenda() = runTest {
        val harness = Harness(this, listOf(json(201, "event-created"), json(200, "agenda-empty")))
        val created = harness.store.create(timedInput, user).getOrThrow()
        assertEquals(501L, created.id)
        assertEquals("Board games", created.title)
        assertFalse(created.isAllDay)
        assertEquals("Cluster 1", created.location)
        assertNull(created.memo)

        val body = harness.server.body(0)
        assertEquals("Board games", body["title"]!!.jsonPrimitive.content)
        assertEquals("2026-10-11T04:15:00Z", body["starts_at"]!!.jsonPrimitive.content)
        assertEquals("2026-10-11T05:15:00Z", body["ends_at"]!!.jsonPrimitive.content)
        assertEquals("always said: the server reads a missing one as false", "false", body["all_day"]!!.jsonPrimitive.content)
        assertEquals("Cluster 1", body["location"]!!.jsonPrimitive.content)
        assertNull(body["memo"])
        assertEquals("#F4D2EE", body["color"]!!.jsonPrimitive.content)

        harness.settle()
        assertEquals("the agenda, not the sync", listOf("POST /v1/me/events", "GET /v1/me/agenda"), harness.server.paths)
        assertEquals("Bearer fixture-session-token", harness.server.recorded.first().authorization)
        assertEquals(4, harness.agenda.state.value.weeks.size)
    }

    @Test
    fun aChangeIsPatchedWholeWithTheServersMidnightsForAnAllDayEventAndReachesTheAgenda() = runTest {
        val harness = Harness(this, listOf(json(200, "event-updated"), json(200, "agenda-empty")))
        val updated = harness.store.update(201, allDayInput, user).getOrThrow()
        assertEquals(201L, updated.id)
        assertTrue(updated.isAllDay)
        assertEquals("Check-up", updated.memo)

        val body = harness.server.body(0)
        assertEquals(setOf("title", "starts_at", "ends_at", "all_day", "memo"), body.keys)
        assertEquals("true", body["all_day"]!!.jsonPrimitive.content)
        assertEquals("Seoul midnight", "2026-10-06T15:00:00Z", body["starts_at"]!!.jsonPrimitive.content)
        assertEquals("2026-10-07T15:00:00Z", body["ends_at"]!!.jsonPrimitive.content)

        harness.settle()
        assertEquals(listOf("PATCH /v1/me/events/201", "GET /v1/me/agenda"), harness.server.paths)
    }

    @Test
    fun aDeletionAnswersNullAndReadsTheAgendaAgain() = runTest {
        val harness = Harness(this, listOf(status(204), json(200, "agenda-empty")))
        assertNull(harness.store.delete(201, user))
        harness.settle()
        assertEquals(listOf("DELETE /v1/me/events/201", "GET /v1/me/agenda"), harness.server.paths)
    }

    @Test
    fun a400ComesBackWithTheFieldsItNamesTheAgendaIsLeftAlone() = runTest {
        val harness = Harness(this, listOf(json(400, "error-event-validation")))
        val result = harness.store.create(timedInput, user)
        val failure = (result as ApiResult.Failure).failure as ApiFailure.Validation
        assertEquals(setOf("title", "ends_at", "location"), failure.fields.keys)
        assertNull(harness.store.agendaReload)
        assertEquals(1, harness.server.recorded.size)
    }

    @Test
    fun a400OnTheAllDayBoundsNamesAllDay() = runTest {
        val harness = Harness(this, listOf(json(400, "error-event-all-day")))
        val result = harness.store.update(201, allDayInput, user)
        assertEquals(
            ApiResult.Failure(ApiFailure.Validation(mapOf("all_day" to "an all-day event must start and end at local midnight (Asia/Seoul)"))),
            result,
        )
    }

    @Test
    fun a404OnAChangeMeansTheEventIsGoneItIsSaidAndTheAgendaIsReadAgainSoTheGridDropsIt() = runTest {
        val harness = Harness(this, listOf(json(404, "error-not-found"), json(200, "agenda-empty")))
        assertEquals(ApiResult.Failure(ApiFailure.NotFound), harness.store.update(99, timedInput, user))
        harness.settle()
        assertEquals(listOf("PATCH /v1/me/events/99", "GET /v1/me/agenda"), harness.server.paths)
    }

    @Test
    fun deletingWhatIsAlreadyGoneCountsAsDeletedTheAgendaIsReadAgain() = runTest {
        val harness = Harness(this, listOf(json(404, "error-not-found"), json(200, "agenda-empty")))
        assertNull(harness.store.delete(99, user))
        harness.settle()
        assertEquals(listOf("DELETE /v1/me/events/99", "GET /v1/me/agenda"), harness.server.paths)
    }

    @Test
    fun noNetworkAndA5xxComeBackAsSuchWithNothingReadAgain() = runTest {
        val cases = listOf(networkFailure to ApiFailure.Network, status(500) to ApiFailure.UnexpectedResponse(500))
        for ((response, expected) in cases) {
            val harness = Harness(this, listOf(response, response, response))
            assertEquals(ApiResult.Failure(expected), harness.store.create(timedInput, user))
            assertEquals(ApiResult.Failure(expected), harness.store.update(201, timedInput, user))
            assertEquals(expected, harness.store.delete(201, user))
            assertNull(harness.store.agendaReload)
            assertEquals(3, harness.server.recorded.size)
        }
    }

    @Test
    fun aWriteThatComesBackAfterALogoutOrAnotherAccountChangesNothing() = runTest {
        val harness = Harness(this, listOf(json(201, "event-created")))
        harness.server.hold()
        val writing = async { harness.store.create(timedInput, user) }
        runCurrent()
        harness.store.sessionUserChanged(user, Users.other)
        harness.server.open()
        assertEquals(ApiResult.Failure(ApiFailure.SessionExpired), writing.await())
        assertNull("the agenda of the account that is gone is not read", harness.store.agendaReload)

        // The same user with a new profile, or a login, forgets nothing.
        harness.store.sessionUserChanged(Users.other, Users.other)
        harness.store.sessionUserChanged(null, Users.other)
    }
}
