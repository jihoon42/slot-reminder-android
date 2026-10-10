@file:OptIn(ExperimentalCoroutinesApi::class)

package com.slotremind.app.services

import com.slotremind.app.api.ApiResult
import com.slotremind.app.api.getOrThrow
import com.slotremind.app.model.ApiFailure
import com.slotremind.app.model.FeedInput
import com.slotremind.app.support.ScriptedServer
import com.slotremind.app.support.Users
import com.slotremind.app.support.json
import com.slotremind.app.support.networkFailure
import com.slotremind.app.support.status
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * iOS `FeedStoreTests`: the feed store (docs/app-ios.md §6) against a scripted server — the list, making a feed and
 * the URL that comes once, revoking, and how each way it can fail comes back.
 */
class FeedStoreTest {
    class Harness(responses: List<ScriptedServer.Scripted>) {
        val server = ScriptedServer(responses)
        val store = FeedStore(ScriptedServer.api(server, { "fixture-session-token" }))

        val state: FeedStore.State
            get() = store.state.value
    }

    @Test
    fun theListIsReadWithTheTokenOldestFirst() = runTest {
        val harness = Harness(listOf(json(200, "feeds")))
        harness.store.load()
        assertEquals(LoadState.Loaded, harness.state.loadState)
        assertEquals(listOf(11L, 12L), harness.state.feeds.map { it.id })
        assertEquals(true, harness.state.feed(12)?.includesTimetable)
        assertEquals(listOf("GET /v1/me/feeds"), harness.server.paths)
        assertEquals("Bearer fixture-session-token", harness.server.recorded.first().authorization)
    }

    @Test
    fun aLoadThatFailsKeepsTheListAndSaysSo() = runTest {
        val harness = Harness(listOf(json(200, "feeds"), status(500)))
        harness.store.load()
        harness.store.load()
        assertEquals(LoadState.Failed(ApiFailure.UnexpectedResponse(500)), harness.state.loadState)
        assertEquals(2, harness.state.feeds.size)
    }

    @Test
    fun aNewFeedIsPostedWithItsFourFlagsJoinsTheListAndAnswersWithTheUrl() = runTest {
        val harness = Harness(listOf(json(200, "feeds"), json(201, "feed-created")))
        harness.store.load()
        val created = harness.store.create(FeedInput(includeEvaluations = true, includeSlots = true, includeTimetable = false, includePersonal = false)).getOrThrow()
        assertEquals(13L, created.feed.id)
        assertEquals("https://api.example.com/v1/feeds/fixture-feed-token.ics", created.url)
        assertEquals(listOf(11L, 12L, 13L), harness.state.feeds.map { it.id })
        val body = harness.server.body(1)
        assertEquals("true", body["include_evaluations"]!!.jsonPrimitive.content)
        assertEquals("true", body["include_slots"]!!.jsonPrimitive.content)
        assertEquals("false", body["include_timetable"]!!.jsonPrimitive.content)
        assertEquals("false", body["include_personal"]!!.jsonPrimitive.content)
    }

    @Test
    fun a503MeansThisServerHasNoFeedUrls() = runTest {
        val harness = Harness(listOf(status(503)))
        assertEquals(ApiResult.Failure(ApiFailure.ServiceUnavailable), harness.store.create(FeedInput()))
        assertTrue(harness.state.feeds.isEmpty())
    }

    @Test
    fun a400ForTooManyFeedsNamesTheField() = runTest {
        val harness = Harness(listOf(json(400, "error-feeds-limit")))
        assertEquals(
            ApiResult.Failure(ApiFailure.Validation(mapOf("feeds" to "at most 20 active feeds; revoke one first"))),
            harness.store.create(FeedInput()),
        )
    }

    @Test
    fun revokingRemovesTheFeedOneTheServerNoLongerHadCountsAsRevoked() = runTest {
        val harness = Harness(listOf(json(200, "feeds"), status(204), json(404, "error-not-found")))
        harness.store.load()
        assertNull(harness.store.revoke(11))
        assertEquals(listOf(12L), harness.state.feeds.map { it.id })
        assertNull(harness.store.revoke(12))
        assertTrue(harness.state.feeds.isEmpty())
        assertEquals(listOf("GET /v1/me/feeds", "DELETE /v1/me/feeds/11", "DELETE /v1/me/feeds/12"), harness.server.paths)
    }

    @Test
    fun noNetworkAndA5xxComeBackAsSuchARevokeThatFailedKeepsTheFeed() = runTest {
        val cases = listOf(networkFailure to ApiFailure.Network, status(500) to ApiFailure.UnexpectedResponse(500))
        for ((response, expected) in cases) {
            val harness = Harness(listOf(json(200, "feeds"), response, response))
            harness.store.load()
            assertEquals(ApiResult.Failure(expected), harness.store.create(FeedInput()))
            assertEquals(expected, harness.store.revoke(11))
            assertEquals(listOf(11L, 12L), harness.state.feeds.map { it.id })
        }
    }

    @Test
    fun aLogoutForgetsTheListAWriteThatComesBackAfterItChangesNothing() = runTest {
        val harness = Harness(listOf(json(201, "feed-created")))
        harness.server.hold()
        val writing = async { harness.store.create(FeedInput()) }
        runCurrent()
        harness.store.sessionUserChanged(Users.student, null)
        harness.server.open()
        assertEquals(ApiResult.Failure(ApiFailure.SessionExpired), writing.await())
        assertTrue(harness.state.feeds.isEmpty())
        assertEquals(LoadState.Idle, harness.state.loadState)
    }
}
