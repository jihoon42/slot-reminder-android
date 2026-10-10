package com.slotremind.app.support

import com.slotremind.app.Fixtures
import com.slotremind.app.api.ApiClientFactory
import com.slotremind.app.api.AuthInterceptor
import com.slotremind.app.api.SlotRemindApi
import java.io.IOException
import java.util.concurrent.CountDownLatch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody

/**
 * A scripted server (docs/app-ios.md §9, iOS `FakeTransport`): an OkHttp interceptor that answers every request
 * with the next scripted response and records what was sent. A request with nothing left to answer fails as an
 * unexpected response. [hold] keeps every request waiting until [open], for what a store does with an answer that
 * arrives after a reset (iOS `GatedTransport`).
 */
class ScriptedServer(responses: List<Scripted> = emptyList()) : Interceptor {
    sealed interface Scripted {
        /** A JSON body from `fixtures/<fixture>.json`. */
        data class Json(val status: Int, val fixture: String) : Scripted

        /** A status with no body (204, or a 401 whose body the caller never reads). */
        data class Status(val code: Int) : Scripted

        /** No response at all: an `IOException`. */
        data object NetworkFailure : Scripted
    }

    /** @property path the path and the query, as the server would see them. */
    data class Recorded(val method: String, val path: String, val authorization: String?, val body: String?) {
        val pathWithoutQuery: String
            get() = path.substringBefore('?')
    }

    private val responses = responses.toMutableList()
    private val routes = mutableMapOf<String, MutableList<Scripted>>()
    private val recordedRequests = mutableListOf<Recorded>()

    @Volatile
    private var gate: CountDownLatch? = null

    /** How many of the requests to come the gate holds; null for all of them. */
    @Volatile
    private var held: Int? = null

    val recorded: List<Recorded>
        @Synchronized get() = recordedRequests.toList()

    /** "GET /me/agenda": the requests so far without their queries. */
    val paths: List<String>
        get() = recorded.map { "${it.method} ${it.pathWithoutQuery}" }

    /** "GET /me/notifications?limit=30&offset=0". */
    val requests: List<String>
        get() = recorded.map { "${it.method} ${it.path}" }

    /** The query of the nth request, decoded. */
    fun query(index: Int): Map<String, String> =
        recorded[index].path.substringAfter('?', "").split('&').filter { it.isNotEmpty() }.associate { item ->
            java.net.URLDecoder.decode(item.substringBefore('='), "UTF-8") to java.net.URLDecoder.decode(item.substringAfter('=', ""), "UTF-8")
        }

    /** The JSON body of the nth request. */
    fun body(index: Int): kotlinx.serialization.json.JsonObject =
        kotlinx.serialization.json.Json.parseToJsonElement(checkNotNull(recorded[index].body) { "request $index had no body" }) as kotlinx.serialization.json.JsonObject

    /** Holds the requests to come until [open]. */
    fun hold() {
        held = null
        gate = CountDownLatch(1)
    }

    /** Holds the next `count` requests until [open]; the ones after them go through. */
    fun holdNext(count: Int) {
        held = count
        gate = CountDownLatch(1)
    }

    /** Lets every request through, the ones waiting and the ones to come. */
    fun open() {
        gate?.countDown()
        gate = null
        held = null
    }

    /** Waits (real time) until `count` requests have reached this server: what a held request needs before the next step. */
    suspend fun awaitRecorded(count: Int) {
        withContext(Dispatchers.IO) {
            val deadline = System.currentTimeMillis() + 5_000
            while (recorded.size < count) {
                check(System.currentTimeMillis() < deadline) { "only ${recorded.size} of $count requests arrived" }
                Thread.sleep(5)
            }
        }
    }

    @Synchronized
    private fun takeGate(): CountDownLatch? {
        val gate = gate ?: return null
        val left = held ?: return gate
        if (left <= 0) return null
        held = left - 1
        return gate
    }

    /**
     * Answers for one route ("GET", "/v1/me"), taken before the sequential script: for tests whose stores send
     * several requests at once, in an order the threads decide.
     */
    @Synchronized
    fun on(method: String, path: String, vararg answers: Scripted): ScriptedServer {
        routes.getOrPut("$method $path") { mutableListOf() }.addAll(answers)
        return this
    }

    @Synchronized
    private fun next(method: String, path: String): Scripted? {
        routes["$method $path"]?.let { queue -> if (queue.isNotEmpty()) return queue.removeAt(0) }
        return if (responses.isEmpty()) null else responses.removeAt(0)
    }

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val body = request.body?.let { body ->
            val buffer = okio.Buffer()
            body.writeTo(buffer)
            buffer.readUtf8()
        }
        synchronized(this) {
            recordedRequests += Recorded(
                method = request.method,
                path = request.url.encodedPath + (request.url.encodedQuery?.let { "?$it" } ?: ""),
                authorization = request.header("Authorization"),
                body = body,
            )
        }
        takeGate()?.await()
        return when (val scripted = next(request.method, request.url.encodedPath)) {
            // Loud in a failure message, and not a network failure: a test's script ran out.
            null -> response(chain, UNEXPECTED_STATUS, null)
            Scripted.NetworkFailure -> throw IOException("no connection")
            is Scripted.Status -> response(chain, scripted.code, null)
            is Scripted.Json -> response(chain, scripted.status, Fixtures.text(scripted.fixture))
        }
    }

    private fun response(chain: Interceptor.Chain, code: Int, json: String?): Response =
        Response.Builder()
            .request(chain.request())
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message("scripted")
            .body((json ?: "").toResponseBody(if (json != null) "application/json".toMediaType() else null))
            .build()

    companion object {
        const val BASE_URL = "https://api.example.com/v1"

        /** The status of a request the script had no answer for: `ApiFailure.UnexpectedResponse(599)`. */
        const val UNEXPECTED_STATUS = 599

        /** A client over this server that sends `token` and reports a 401 to `onUnauthorized`. */
        fun api(server: ScriptedServer, token: () -> String?, onUnauthorized: (String) -> Unit = {}): SlotRemindApi =
            ApiClientFactory.make(BASE_URL, AuthInterceptor(token, onUnauthorized), listOf(server))
    }
}

fun json(status: Int, fixture: String): ScriptedServer.Scripted = ScriptedServer.Scripted.Json(status, fixture)

fun status(code: Int): ScriptedServer.Scripted = ScriptedServer.Scripted.Status(code)

val networkFailure: ScriptedServer.Scripted = ScriptedServer.Scripted.NetworkFailure
