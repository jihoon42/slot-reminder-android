@file:OptIn(ExperimentalCoroutinesApi::class)

package com.slotremind.app.services

import com.slotremind.app.api.ApiResult
import com.slotremind.app.api.getOrThrow
import com.slotremind.app.model.ApiFailure
import com.slotremind.app.model.CellTime
import com.slotremind.app.model.TimetableCellInput
import com.slotremind.app.model.TimetableInput
import com.slotremind.app.model.TimetableItemInput
import com.slotremind.app.model.User
import com.slotremind.app.support.ScriptedServer
import com.slotremind.app.support.Users
import com.slotremind.app.support.Zones
import com.slotremind.app.support.json
import com.slotremind.app.support.networkFailure
import com.slotremind.app.support.status
import java.io.File
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * iOS `TimetableStoreTests`: the timetable store (docs/app-ios.md §6) against a scripted server — the list, each
 * write and what it does to the list and to the agenda, and how each way a write can fail comes back.
 */
class TimetableStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    inner class Harness(scope: TestScope, responses: List<ScriptedServer.Scripted>) {
        val server = ScriptedServer(responses)
        val api = ScriptedServer.api(server, { "fixture-session-token" })
        val agenda = AgendaStore(api, AgendaCache(File(folder.root, UUID.randomUUID().toString())), now = { Users.fixedNow }, zone = { Zones.seoul })
        val store = TimetableStore(api, agenda, scope.backgroundScope)

        val state: TimetableStore.State
            get() = store.state.value

        /** Waits for the agenda reload a write started. */
        suspend fun settle() {
            store.agendaReload?.join()
        }
    }

    private val user: User = Users.student

    private val fallInput = TimetableInput("Fall semester", LocalDate.of(2026, 9, 1), LocalDate.of(2026, 12, 20))

    private val networksInput = TimetableItemInput(
        title = "Networks", color = "#C6EBD2", location = "B102", memo = null,
        cells = listOf(TimetableCellInput(CellTime(4, 570, 690)), TimetableCellInput(CellTime(6, 540, 630))),
    )

    // ---------------------------------------------------------------- Loading

    @Test
    fun theListIsReadWithTheTokenAndConvertedInTheServersOrder() = runTest {
        val harness = Harness(this, listOf(json(200, "timetables")))
        assertEquals(LoadState.Idle, harness.state.loadState)
        harness.store.load()
        assertEquals(listOf("GET /v1/me/timetables"), harness.server.paths)
        assertEquals("Bearer fixture-session-token", harness.server.recorded.first().authorization)
        assertEquals(LoadState.Loaded, harness.state.loadState)
        assertEquals(listOf(7L, 12L), harness.state.sets.map { it.id })
        assertEquals(listOf(31L, 32L), harness.state.set(12)?.items?.map { it.id })
        assertNull(harness.state.set(99))
    }

    @Test
    fun aLoadThatFailsKeepsWhatWasLoadedBeforeAndSaysWhy() = runTest {
        val harness = Harness(this, listOf(json(200, "timetables"), networkFailure, status(500)))
        harness.store.load()
        harness.store.load()
        assertEquals(LoadState.Failed(ApiFailure.Network), harness.state.loadState)
        assertEquals("still on screen", 2, harness.state.sets.size)
        harness.store.load()
        assertEquals(LoadState.Failed(ApiFailure.UnexpectedResponse(500)), harness.state.loadState)
    }

    @Test
    fun a401IsTheInterceptorsTheStoreChangesNothingAndGoesBackToIdle() = runTest {
        val harness = Harness(this, listOf(json(401, "error-unauthorized")))
        harness.store.load()
        assertEquals(LoadState.Idle, harness.state.loadState)
        assertTrue(harness.state.sets.isEmpty())
    }

    // ---------------------------------------------------------------- Sets

    @Test
    fun creatingASetSendsItsDaysAsDaysPutsItInTheListInOrderAndLeavesTheAgendaAlone() = runTest {
        val harness = Harness(this, listOf(json(200, "timetables"), json(201, "timetable-created")))
        harness.store.load()
        val input = TimetableInput("Part-time job", LocalDate.of(2026, 10, 7), LocalDate.of(2027, 2, 7))
        val created = harness.store.createSet(input).getOrThrow()
        assertEquals(40L, created.id)
        assertTrue(created.items.isEmpty())
        assertEquals("after the two that start earlier", listOf(7L, 12L, 40L), harness.state.sets.map { it.id })

        val body = harness.server.body(1)
        assertEquals("Part-time job", body["name"]!!.jsonPrimitive.content)
        assertEquals("2026-10-07", body["valid_from"]!!.jsonPrimitive.content)
        assertEquals("2027-02-07", body["valid_to"]!!.jsonPrimitive.content)
        assertEquals(listOf("GET /v1/me/timetables", "POST /v1/me/timetables"), harness.server.paths)
        assertNull("a new set has no classes: no week changed", harness.store.agendaReload)
    }

    @Test
    fun changingASetSendsAllThreeFieldsTakesTheServersAnswerAndReadsTheAgendaAgain() = runTest {
        val harness = Harness(this, listOf(json(200, "timetables"), json(200, "timetable-renamed"), json(200, "agenda-empty")))
        harness.store.load()
        val input = TimetableInput("Autumn semester", LocalDate.of(2026, 9, 1), LocalDate.of(2026, 12, 31))
        val updated = harness.store.updateSet(12, input, user).getOrThrow()
        assertEquals("Autumn semester", updated.name)
        assertEquals(LocalDate.of(2026, 12, 31), updated.validTo)
        assertEquals(updated, harness.state.set(12))
        assertEquals(listOf(7L, 12L), harness.state.sets.map { it.id })
        assertEquals(setOf("name", "valid_from", "valid_to"), harness.server.body(1).keys)

        harness.settle()
        assertEquals("the agenda, not the sync", listOf("GET /v1/me/timetables", "PATCH /v1/me/timetables/12", "GET /v1/me/agenda"), harness.server.paths)
        assertEquals(4, harness.agenda.state.value.weeks.size)
    }

    @Test
    fun deletingASetTakesItOffTheListAndReadsTheAgendaAgain() = runTest {
        val harness = Harness(this, listOf(json(200, "timetables"), status(204), json(200, "agenda-empty")))
        harness.store.load()
        assertNull(harness.store.deleteSet(12, user))
        assertEquals(listOf(7L), harness.state.sets.map { it.id })
        harness.settle()
        assertEquals(listOf("GET /v1/me/timetables", "DELETE /v1/me/timetables/12", "GET /v1/me/agenda"), harness.server.paths)
    }

    // ---------------------------------------------------------------- Classes

    @Test
    fun aNewClassIsPostedWithEveryCellLandsInItsSetAndReachesTheAgenda() = runTest {
        val harness = Harness(this, listOf(json(200, "timetables"), json(201, "timetable-item"), json(200, "agenda-empty")))
        harness.store.load()
        val saved = harness.store.saveItem(networksInput, id = null, timetableId = 12, user = user).getOrThrow()
        assertEquals(33L, saved.id)
        assertEquals(listOf(304L, 305L), saved.cells.map { it.id })
        assertEquals(listOf(31L, 32L, 33L), harness.state.set(12)?.items?.map { it.id })

        val body = harness.server.body(1)
        assertEquals("Networks", body["title"]!!.jsonPrimitive.content)
        assertEquals("B102", body["location"]!!.jsonPrimitive.content)
        assertNull("nil is left out", body["memo"])
        val times = body["times"]!!.jsonArray
        assertEquals(2, times.size)
        assertEquals(4, times[0].jsonObject["weekday"]!!.jsonPrimitive.content.toInt())
        assertEquals(570, times[0].jsonObject["start_minute"]!!.jsonPrimitive.content.toInt())
        assertEquals(630, times[1].jsonObject["end_minute"]!!.jsonPrimitive.content.toInt())

        harness.settle()
        assertEquals(listOf("GET /v1/me/timetables", "POST /v1/me/timetables/12/items", "GET /v1/me/agenda"), harness.server.paths)
    }

    @Test
    fun anExistingClassIsPutWholeAndReplacesTheOneInTheList() = runTest {
        val harness = Harness(this, listOf(json(200, "timetables"), json(200, "timetable-item"), json(200, "agenda-empty")))
        harness.store.load()
        val saved = harness.store.saveItem(networksInput, id = 31, timetableId = 12, user = user).getOrThrow()
        assertEquals("what the server answered", 33L, saved.id)
        assertEquals("31 gave way to the answer", listOf(32L, 33L), harness.state.set(12)?.items?.map { it.id })
        harness.settle()
        assertEquals(listOf("GET /v1/me/timetables", "PUT /v1/me/timetables/12/items/31", "GET /v1/me/agenda"), harness.server.paths)
    }

    @Test
    fun deletingAClassTakesItOutOfItsSetAndReadsTheAgendaAgain() = runTest {
        val harness = Harness(this, listOf(json(200, "timetables"), status(204), json(200, "agenda-empty")))
        harness.store.load()
        assertNull(harness.store.deleteItem(31, 12, user))
        assertEquals(listOf(32L), harness.state.set(12)?.items?.map { it.id })
        harness.settle()
        assertEquals(listOf("GET /v1/me/timetables", "DELETE /v1/me/timetables/12/items/31", "GET /v1/me/agenda"), harness.server.paths)
    }

    // ---------------------------------------------------------------- Failures

    @Test
    fun a409ComesBackWithTheCellTheServerNamesTheListAndTheAgendaAreLeftAlone() = runTest {
        val harness = Harness(this, listOf(json(200, "timetables"), json(409, "error-overlap")))
        harness.store.load()
        val result = harness.store.saveItem(networksInput, id = null, timetableId = 12, user = user)
        assertEquals(ApiResult.Failure(ApiFailure.Overlap(CellTime(4, 570, 690))), result)
        assertEquals(2, harness.state.set(12)?.items?.size)
        assertNull(harness.store.agendaReload)
        assertEquals(2, harness.server.recorded.size)
    }

    @Test
    fun a400ComesBackWithTheFieldsItNames() = runTest {
        val harness = Harness(this, listOf(json(200, "timetables"), json(400, "error-item-validation")))
        harness.store.load()
        val result = harness.store.saveItem(networksInput, id = 31, timetableId = 12, user = user)
        val failure = (result as ApiResult.Failure).failure as ApiFailure.Validation
        assertEquals(setOf("title", "times[1]", "times[0].location"), failure.fields.keys)
        assertNull(harness.store.agendaReload)
    }

    @Test
    fun a404OnASaveMeansTheListWasStaleItIsReadAgainAndSoIsTheAgenda() = runTest {
        val harness = Harness(
            this,
            listOf(json(200, "timetables"), json(404, "error-not-found"), json(200, "timetables"), json(200, "agenda-empty")),
        )
        harness.store.load()
        val result = harness.store.saveItem(networksInput, id = 99, timetableId = 12, user = user)
        assertEquals(ApiResult.Failure(ApiFailure.NotFound), result)
        harness.settle()
        assertEquals(
            listOf("GET /v1/me/timetables", "PUT /v1/me/timetables/12/items/99", "GET /v1/me/timetables", "GET /v1/me/agenda"),
            harness.server.paths,
        )
        assertEquals(LoadState.Loaded, harness.state.loadState)
    }

    @Test
    fun deletingWhatIsAlreadyGoneCountsAsDeletedTheListIsReadAgain() = runTest {
        val harness = Harness(
            this,
            listOf(
                json(200, "timetables"), json(404, "error-not-found"), json(200, "timetables"), json(200, "agenda-empty"),
                json(404, "error-not-found"), json(200, "timetables"), json(200, "agenda-empty"),
            ),
        )
        harness.store.load()
        assertNull(harness.store.deleteItem(99, 12, user))
        harness.settle()
        assertNull(harness.store.deleteSet(99, user))
        harness.settle()
        assertEquals(3, harness.server.paths.count { it == "GET /v1/me/timetables" })
    }

    @Test
    fun noNetworkAndA5xxComeBackAsSuchWithNothingChanged() = runTest {
        val cases = listOf(networkFailure to ApiFailure.Network, status(500) to ApiFailure.UnexpectedResponse(500))
        for ((response, expected) in cases) {
            val harness = Harness(this, listOf(json(200, "timetables"), response, response))
            harness.store.load()
            assertEquals(ApiResult.Failure(expected), harness.store.createSet(fallInput))
            assertEquals(expected, harness.store.deleteSet(12, user))
            assertEquals(2, harness.state.sets.size)
            assertNull(harness.store.agendaReload)
        }
    }

    // ---------------------------------------------------------------- Session

    @Test
    fun resetForgetsTheList() = runTest {
        val harness = Harness(this, listOf(json(200, "timetables")))
        harness.store.load()
        harness.store.reset()
        assertTrue(harness.state.sets.isEmpty())
        assertEquals(LoadState.Idle, harness.state.loadState)
    }

    @Test
    fun aLoadThatComesBackAfterAResetIsDropped() = runTest {
        val harness = Harness(this, listOf(json(200, "timetables")))
        harness.server.hold()
        val loading = launch { harness.store.load() }
        runCurrent()
        assertEquals(LoadState.Loading, harness.state.loadState)
        harness.store.reset()
        harness.server.open()
        loading.join()
        assertTrue("the answer to a load from before the reset is not kept", harness.state.sets.isEmpty())
        assertEquals(LoadState.Idle, harness.state.loadState)
    }

    @Test
    fun aLogoutOrAnotherAccountForgetsTheListTheSameUserWithANewProfileKeepsIt() = runTest {
        val harness = Harness(this, listOf(json(200, "timetables")))
        harness.store.load()
        val renamed = user.copy(displayName = "New Name", timeZoneId = "Europe/Paris")
        harness.store.sessionUserChanged(user, renamed)
        assertEquals(2, harness.state.sets.size)
        harness.store.sessionUserChanged(null, user)
        assertEquals("a login loads nothing here: the tab does when it is entered", 2, harness.state.sets.size)

        harness.store.sessionUserChanged(user, Users.other)
        assertTrue(harness.state.sets.isEmpty())

        harness.store.load()
        assertEquals("nothing left to answer", LoadState.Failed(ApiFailure.UnexpectedResponse(ScriptedServer.UNEXPECTED_STATUS)), harness.state.loadState)
        harness.store.sessionUserChanged(Users.other, null)
        assertEquals(LoadState.Idle, harness.state.loadState)
    }
}

/** Keeps the kotlinx JSON array type in scope for the tests above. */
@Suppress("unused")
private typealias Cells = JsonArray
