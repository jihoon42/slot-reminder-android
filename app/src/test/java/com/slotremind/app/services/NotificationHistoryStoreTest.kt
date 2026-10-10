@file:OptIn(ExperimentalCoroutinesApi::class)

package com.slotremind.app.services

import com.slotremind.app.model.ApiFailure
import com.slotremind.app.support.ScriptedServer
import com.slotremind.app.support.Users
import com.slotremind.app.support.json
import com.slotremind.app.support.networkFailure
import com.slotremind.app.support.status
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * iOS `NotificationHistoryStoreTests`: the history store (docs/app-ios.md §6) against a scripted server — the first
 * page, the next pages by `next_offset`, pulling to start over, and the failures.
 */
class NotificationHistoryStoreTest {
    class Harness(responses: List<ScriptedServer.Scripted>) {
        val server = ScriptedServer(responses)
        val store = NotificationHistoryStore(ScriptedServer.api(server, { "fixture-session-token" }))

        val state: NotificationHistoryStore.State
            get() = store.state.value
    }

    @Test
    fun theFirstPageIsReadWithTheDefaultPageSizeFromOffset0AndTheNextByNextOffset() = runTest {
        val harness = Harness(listOf(json(200, "notifications-page1"), json(200, "notifications-page2")))
        harness.store.load()
        assertEquals(LoadState.Loaded, harness.state.loadState)
        assertEquals(listOf(903L, 902L, 901L), harness.state.items.map { it.id })
        assertEquals(3, harness.state.nextOffset)
        assertTrue(harness.state.hasMore)

        harness.store.loadMore()
        assertEquals("901 came twice — the pages shifted — and is kept once", listOf(903L, 902L, 901L, 900L), harness.state.items.map { it.id })
        assertNull(harness.state.nextOffset)
        assertFalse(harness.state.hasMore)
        assertFalse(harness.state.isLoadingMore)
        assertNull(harness.state.loadMoreFailure)
        assertEquals(
            listOf("GET /v1/me/notifications?limit=30&offset=0", "GET /v1/me/notifications?limit=30&offset=3"),
            harness.server.requests,
        )
        assertEquals("Bearer fixture-session-token", harness.server.recorded.first().authorization)

        harness.store.loadMore()
        assertEquals("nothing more to ask for", 2, harness.server.recorded.size)
    }

    @Test
    fun pullingToRefreshStartsOverFromOffset0AndReplacesTheList() = runTest {
        val harness = Harness(listOf(json(200, "notifications-page1"), json(200, "notifications-page2"), json(200, "notifications-page2")))
        harness.store.load()
        harness.store.loadMore()
        harness.store.load()
        assertEquals(listOf(901L, 900L), harness.state.items.map { it.id })
        assertNull(harness.state.nextOffset)
        assertEquals("GET /v1/me/notifications?limit=30&offset=0", harness.server.requests.last())
    }

    @Test
    fun anEmptyHistoryIsLoadedAndComplete() = runTest {
        val harness = Harness(listOf(json(200, "notifications-empty")))
        harness.store.load()
        assertEquals(LoadState.Loaded, harness.state.loadState)
        assertTrue(harness.state.items.isEmpty())
        assertFalse(harness.state.hasMore)
    }

    @Test
    fun aFirstPageThatFailsSaysSoAndKeepsWhatWasThereANextPageThatFailsIsSaidAtTheEnd() = runTest {
        val harness = Harness(listOf(json(200, "notifications-page1"), networkFailure, status(500), json(200, "notifications-page2")))
        harness.store.load()
        harness.store.loadMore()
        assertEquals(ApiFailure.Network, harness.state.loadMoreFailure)
        assertEquals("the page can be asked for again", 3, harness.state.items.size)
        assertEquals(3, harness.state.nextOffset)
        harness.store.load()
        assertEquals(LoadState.Failed(ApiFailure.UnexpectedResponse(500)), harness.state.loadState)
        assertEquals("the list stays", 3, harness.state.items.size)
        assertNull("a new first page clears it", harness.state.loadMoreFailure)
        harness.store.load()
        assertEquals(LoadState.Loaded, harness.state.loadState)
        assertEquals(listOf(901L, 900L), harness.state.items.map { it.id })
    }

    @Test
    fun aLogoutForgetsTheHistoryAndDropsAPageStillOnItsWay() = runTest {
        val harness = Harness(listOf(json(200, "notifications-page1")))
        harness.server.hold()
        val loading = launch { harness.store.load() }
        runCurrent()
        harness.store.sessionUserChanged(Users.student, null)
        harness.server.open()
        loading.join()
        assertTrue(harness.state.items.isEmpty())
        assertEquals(LoadState.Idle, harness.state.loadState)
        assertNull(harness.state.nextOffset)
    }
}
