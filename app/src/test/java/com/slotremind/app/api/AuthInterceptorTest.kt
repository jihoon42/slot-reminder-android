package com.slotremind.app.api

import com.slotremind.app.Fixtures
import com.slotremind.app.model.ApiFailure
import com.slotremind.app.model.CellTime
import com.slotremind.app.model.FeedInput
import com.slotremind.app.model.TimetableCellInput
import com.slotremind.app.model.TimetableItemInput
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The whole stack against a real HTTP server (docs/app-android.md §2, §5.5): the token goes on every authenticated
 * request and on no public one, a 401 on an authenticated request is one signal and one exception, a 401 on a
 * public one is the documented answer, and every other failure becomes the `ApiFailure` the screens read.
 */
class AuthInterceptorTest {
    private val server = MockWebServer()
    private var token: String? = "fixture-session-token"
    private val expired = mutableListOf<String>()
    private lateinit var api: SlotRemindApi

    @Before
    fun start() {
        server.start()
        api = ApiClientFactory.make(server.url("/v1").toString(), AuthInterceptor({ token }, { expired += it }))
    }

    @After
    fun stop() {
        server.shutdown()
    }

    private fun json(status: Int, fixture: String) =
        MockResponse().setResponseCode(status).setHeader("Content-Type", "application/json").setBody(Fixtures.text(fixture))

    private fun take(): RecordedRequest = checkNotNull(server.takeRequest(2, TimeUnit.SECONDS))

    @Test
    fun anAuthenticatedCallCarriesTheBearerToken() = runTest {
        server.enqueue(json(200, "me"))
        val result = apiCall { api.getMe() }
        assertEquals("student", result.getOrThrow().login)
        val request = take()
        assertEquals("GET", request.method)
        assertEquals("/v1/me", request.path)
        assertEquals("Bearer fixture-session-token", request.getHeader("Authorization"))
        assertTrue(expired.isEmpty())
    }

    @Test
    fun aPublicCallCarriesNoTokenEvenWhenSignedIn() = runTest {
        server.enqueue(json(200, "session"))
        val result = apiCall { api.exchangeLoginCode(LoginCodeBody("one-time-code")) }
        assertEquals("fixture-session-token", result.getOrThrow().sessionToken)
        val request = take()
        assertEquals("POST", request.method)
        assertEquals("/v1/auth/exchange", request.path)
        assertNull(request.getHeader("Authorization"))
        assertEquals("""{"code":"one-time-code"}""", request.body.readUtf8())
    }

    @Test
    fun anEmptyTokenIsNoToken() = runTest {
        token = ""
        server.enqueue(json(200, "me"))
        apiCall { api.getMe() }
        assertNull(take().getHeader("Authorization"))
        token = null
        server.enqueue(json(401, "error-unauthorized"))
        assertEquals(ApiResult.Failure(ApiFailure.Unauthorized), apiCall { api.getMe() })
        assertTrue("no token was sent: nothing expired", expired.isEmpty())
    }

    @Test
    fun a401OnAnAuthenticatedCallReportsTheTokenItCarriedAndIsAnExpiredSession() = runTest {
        server.enqueue(json(401, "error-unauthorized"))
        assertEquals(ApiResult.Failure(ApiFailure.SessionExpired), apiCall { api.getMe() })
        assertEquals(listOf("fixture-session-token"), expired)
    }

    @Test
    fun a401OnAPublicCallIsTheDocumentedAnswerNotAnExpiredSession() = runTest {
        server.enqueue(json(401, "error-unauthorized"))
        assertEquals(ApiResult.Failure(ApiFailure.Unauthorized), apiCall { api.demoLogin(LoginCodeBody("wrong")) })
        assertTrue(expired.isEmpty())
    }

    @Test
    fun theServersErrorBodyBecomesTheFailure() = runTest {
        server.enqueue(json(409, "error-overlap"))
        assertEquals(
            ApiResult.Failure(ApiFailure.Overlap(CellTime(weekday = 4, startMinute = 570, endMinute = 690))),
            apiCall { api.createTimetableItem(12, TimetableItemInput(title = "Networks", cells = listOf(TimetableCellInput(4, 570, 690)))) },
        )
        server.enqueue(json(404, "error-not-found"))
        assertEquals(ApiResult.Failure(ApiFailure.NotFound), apiCallNoBody { api.deleteEvent(99) })
        server.enqueue(json(400, "error-validation"))
        assertEquals(
            ApiResult.Failure(ApiFailure.Validation(mapOf("code" to "required"))),
            apiCall { api.exchangeLoginCode(LoginCodeBody("")) },
        )
    }

    @Test
    fun aStatusWithoutABodyIsReadByItself() = runTest {
        server.enqueue(MockResponse().setResponseCode(503))
        assertEquals(ApiResult.Failure(ApiFailure.ServiceUnavailable), apiCall { api.createFeed(FeedInput()) })
        server.enqueue(MockResponse().setResponseCode(500))
        assertEquals(ApiResult.Failure(ApiFailure.UnexpectedResponse(500)), apiCallNoBody { api.logout() })
        server.enqueue(MockResponse().setResponseCode(404))
        assertEquals(ApiResult.Failure(ApiFailure.NotFound), apiCallNoBody { api.revokeFeed(1) })
        server.enqueue(MockResponse().setResponseCode(500).setBody("not json"))
        assertEquals(ApiResult.Failure(ApiFailure.UnexpectedResponse(500)), apiCall { api.getMe() })
    }

    @Test
    fun aSuccessWithoutABodyIsOneAndABodyThatCannotBeReadIsNot() = runTest {
        server.enqueue(MockResponse().setResponseCode(204))
        assertEquals(ApiResult.Success(Unit, 204), apiCallNoBody { api.logout() })
        // Retrofit throws while reading the body, before the status is in hand: it is not known here.
        server.enqueue(MockResponse().setResponseCode(200).setBody("not json"))
        assertEquals(ApiResult.Failure(ApiFailure.UnexpectedResponse(null)), apiCall { api.getMe() })
    }

    @Test
    fun noConnectionIsNetwork() = runTest {
        val url = server.url("/v1").toString()
        server.shutdown()
        val offline = ApiClientFactory.make(url, AuthInterceptor({ token }, { expired += it }))
        assertEquals(ApiResult.Failure(ApiFailure.Network), apiCall { offline.getMe() })
        assertTrue(expired.isEmpty())
    }

    @Test
    fun instantsGoOnTheQueryLineAsRfc3339AndTheAnswerIsSplitIntoItems() = runTest {
        server.enqueue(json(200, "agenda"))
        val from = Instant.parse("2026-09-27T15:00:00Z")
        val to = Instant.parse("2026-10-25T15:00:00Z")
        val agenda = apiCall { api.getAgenda(from, to) }.getOrThrow()
        assertEquals(14, agenda.items.size)
        assertEquals("/v1/me/agenda?from=2026-09-27T15%3A00%3A00Z&to=2026-10-25T15%3A00%3A00Z", take().path)
        server.enqueue(json(200, "evaluations"))
        apiCall { api.listEvaluations(from, to, includeCancelled = true) }.getOrThrow()
        assertTrue(take().path!!.endsWith("&include_cancelled=true"))
        server.enqueue(json(200, "notifications-page1"))
        apiCall { api.listNotifications(limit = 30, offset = 3) }.getOrThrow()
        assertEquals("/v1/me/notifications?limit=30&offset=3", take().path)
    }
}
