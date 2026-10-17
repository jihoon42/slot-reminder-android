@file:OptIn(ExperimentalCoroutinesApi::class)

package com.slotremind.app.services

import com.slotremind.app.model.ApiFailure
import com.slotremind.app.support.ScriptedServer
import com.slotremind.app.support.Users
import com.slotremind.app.support.Zones
import com.slotremind.app.support.json
import com.slotremind.app.support.networkFailure
import com.slotremind.app.support.status
import java.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * iOS `HomeStoreTests`: the Home tab's store (docs/app-ios.md §6) against a scripted server — both reads at once
 * with their queries, one failing while the other answers, both failing, what a logout forgets, and a late answer.
 * The two requests go out at once, in an order the threads decide, so the answers are scripted per route.
 */
class HomeStoreTest {
    /** Wednesday 2026-10-07 12:00 KST. */
    private val now: Instant = Users.fixedNow

    inner class Harness(logtime: List<ScriptedServer.Scripted>, exams: List<ScriptedServer.Scripted>) {
        val server = ScriptedServer()
            .on("GET", "/v1/me/logtime", *logtime.toTypedArray())
            .on("GET", "/v1/me/exams", *exams.toTypedArray())
        val api = ScriptedServer.api(server, { "fixture-session-token" })
        val store = HomeStore(api, now = { now }, zone = { Zones.seoul })

        val state: HomeStore.State
            get() = store.state.value

        /** The requests so far, method and path, sorted: the two go out at once. */
        val paths: List<String>
            get() = server.paths.sorted()
    }

    @Test
    fun bothReadsGoOutAtOnceTheMonthWithoutAParameterTheExamsForTodayThroughSixtyDays() = runTest {
        val harness = Harness(listOf(json(200, "logtime")), listOf(json(200, "exams")))
        assertEquals(LoadState.Idle, harness.state.loadState)
        assertFalse(harness.state.isFirstLoadOver)
        harness.store.load()
        assertEquals(LoadState.Loaded, harness.state.loadState)
        assertTrue(harness.state.isFirstLoadOver)
        assertEquals(135_000, harness.state.logtime?.countedSeconds)
        assertEquals(listOf(7301L, 7302L), harness.state.exams?.items?.map { it.id })
        assertEquals(listOf(7301L, 7302L), harness.store.examsOnHand.map { it.id })
        assertEquals(listOf("GET /v1/me/exams", "GET /v1/me/logtime"), harness.paths)
        val exams = harness.server.recorded.first { it.pathWithoutQuery == "/v1/me/exams" }
        val query = harness.server.query(harness.server.recorded.indexOf(exams))
        // Today 00:00 KST is 2026-10-06T15:00:00Z; sixty days on is 2026-12-05T15:00:00Z.
        assertEquals(mapOf("from" to "2026-10-06T15:00:00Z", "to" to "2026-12-05T15:00:00Z"), query)
        assertEquals("no month: the current one", "/v1/me/logtime", harness.server.recorded.first { it.pathWithoutQuery == "/v1/me/logtime" }.path)
        assertTrue(harness.server.recorded.all { it.authorization == "Bearer fixture-session-token" })
    }

    @Test
    fun theExamRangeIsSixtyDaysFromTodaysLocalMidnight() {
        val (from, to) = HomeStore.examRange(now, Zones.seoul)
        assertEquals(Instant.ofEpochSecond(1_791_298_800), from)
        assertEquals(Instant.ofEpochSecond(1_796_482_800), to)
    }

    @Test
    fun anAccountTheMirrorsAreOffForLoadsAsSuchEnabledFalseNothingListed() = runTest {
        val harness = Harness(listOf(json(200, "logtime-disabled")), listOf(json(200, "exams-disabled")))
        harness.store.load()
        assertEquals(LoadState.Loaded, harness.state.loadState)
        assertEquals(false, harness.state.logtime?.isEnabled)
        assertEquals(false, harness.state.exams?.isEnabled)
    }

    @Test
    fun aMonthThatCannotBeReadIsAnUnexpectedAnswerTheExamsStillArrive() = runTest {
        // iOS says `unexpectedResponse(status: 200)`; here the body fails to decode inside the call, which keeps no status.
        val harness = Harness(listOf(json(200, "logtime-bad-month")), listOf(json(200, "exams")))
        harness.store.load()
        assertEquals(LoadState.Failed(ApiFailure.UnexpectedResponse(null)), harness.state.loadState)
        assertNull(harness.state.logtime)
        assertEquals(2, harness.state.exams?.items?.size)
        assertTrue(harness.state.isFirstLoadOver)
    }

    @Test
    fun oneReadFailingKeepsTheOthersAnswerAndWhatWasLoadedBeforeBothFailingSaysTheFirst() = runTest {
        val harness = Harness(
            listOf(json(200, "logtime"), networkFailure, status(500)),
            listOf(json(200, "exams"), json(200, "exams-empty"), networkFailure),
        )
        harness.store.load()
        harness.store.load()
        assertEquals(LoadState.Failed(ApiFailure.Network), harness.state.loadState)
        assertEquals("the month from before stays", 135_000, harness.state.logtime?.countedSeconds)
        assertEquals("the exams came through", true, harness.state.exams?.items?.isEmpty())
        harness.store.load()
        assertEquals(LoadState.Failed(ApiFailure.UnexpectedResponse(500)), harness.state.loadState)
        assertNotNull(harness.state.logtime)
        assertNotNull(harness.state.exams)
    }

    @Test
    fun a503IsTheServerSayingItCannot() = runTest {
        val harness = Harness(listOf(status(503)), listOf(status(503)))
        harness.store.load()
        assertEquals(LoadState.Failed(ApiFailure.ServiceUnavailable), harness.state.loadState)
        assertNull(harness.state.logtime)
        assertNull(harness.state.exams)
    }

    @Test
    fun aLogoutForgetsEverythingAnAnswerThatComesBackAfterItChangesNothing() = runTest {
        val harness = Harness(listOf(json(200, "logtime")), listOf(json(200, "exams")))
        harness.server.hold()
        val loading = launch { harness.store.load() }
        runCurrent()
        assertEquals(LoadState.Loading, harness.state.loadState)
        assertFalse(harness.state.isFirstLoadOver)
        harness.store.sessionUserChanged(Users.student, null)
        assertEquals(LoadState.Idle, harness.state.loadState)
        harness.server.open()
        loading.join()
        assertEquals("the late answers are dropped", LoadState.Idle, harness.state.loadState)
        assertNull(harness.state.logtime)
        assertNull(harness.state.exams)

        // The same user's profile refreshed: nothing is forgotten. Another account: everything is.
        val again = Harness(listOf(json(200, "logtime")), listOf(json(200, "exams")))
        again.store.load()
        again.store.sessionUserChanged(Users.student, Users.student)
        assertEquals(LoadState.Loaded, again.state.loadState)
        assertNotNull(again.state.logtime)
        again.store.sessionUserChanged(Users.student, Users.demo)
        assertEquals(LoadState.Idle, again.state.loadState)
        assertNull(again.state.exams)
    }
}
