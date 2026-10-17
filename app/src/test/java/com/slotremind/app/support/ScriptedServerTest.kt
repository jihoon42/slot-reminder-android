package com.slotremind.app.support

import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The tests' scripted server (docs/app-android.md §10, iOS `FakeTransportTests`): answers in the order asked, and
 * answers held for a route that reach it whichever request comes first — what `HomeStore`'s two reads at once need.
 * iOS scripts those by operation (`forOperation`, after CI's runner had the exams request first and the two
 * fixtures swapped, 2026-10-17); here `on(method, path, …)` holds them by route, and this pins that down.
 */
class ScriptedServerTest {
    /** The status the server answers a GET of `path` (under the test base URL) with. */
    private fun statusOf(server: ScriptedServer, path: String): Int {
        val client = OkHttpClient.Builder().addInterceptor(server).build()
        return client.newCall(Request.Builder().url("${ScriptedServer.BASE_URL}$path").build()).execute().use { it.code }
    }

    @Test
    fun answersScriptedForNoRouteGoOutInTheOrderAskedThenNothing() {
        val server = ScriptedServer(listOf(status(201), status(202)))
        assertEquals(201, statusOf(server, "/a"))
        assertEquals(202, statusOf(server, "/b"))
        assertEquals("the script ran out", ScriptedServer.UNEXPECTED_STATUS, statusOf(server, "/c"))
    }

    @Test
    fun anAnswerHeldForARouteGoesToThatRouteWhicheverRequestComesFirst() {
        val server = ScriptedServer()
            .on("GET", "/v1/me/logtime", status(200))
            .on("GET", "/v1/me/exams", status(204))
        // The reverse of the order the answers were scripted in: the exams first.
        assertEquals(204, statusOf(server, "/me/exams"))
        assertEquals(200, statusOf(server, "/me/logtime"))
        assertEquals(ScriptedServer.UNEXPECTED_STATUS, statusOf(server, "/me/logtime"))
    }

    @Test
    fun anAnswerForNoRouteServesAnyRequestOneHeldForAnotherRouteWaits() {
        val server = ScriptedServer(listOf(status(201))).on("GET", "/v1/me/exams", status(204))
        assertEquals(201, statusOf(server, "/me/logtime"))
        assertEquals("the exams' answer is not the logtime's", ScriptedServer.UNEXPECTED_STATUS, statusOf(server, "/me/logtime"))
        assertEquals(204, statusOf(server, "/me/exams"))
        assertEquals(
            "every request is recorded, answered or not",
            listOf("GET /v1/me/logtime", "GET /v1/me/logtime", "GET /v1/me/exams"),
            server.paths,
        )
    }
}
