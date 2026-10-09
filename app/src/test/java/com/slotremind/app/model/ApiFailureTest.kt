package com.slotremind.app.model

import com.slotremind.app.Fixtures
import com.slotremind.app.support.XmlStrings
import java.io.IOException
import java.net.SocketTimeoutException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** iOS `APIFailureTests`: the server's codes, a 409's cell, and what a thrown error becomes (docs/app-ios.md §5.5). */
class ApiFailureTest {
    private val strings = XmlStrings.en

    @Test
    fun mapsEveryServerErrorCodeAndNeverRepeatsTheServerMessage() {
        val cases = listOf(
            ApiError.Code.VALIDATION to ApiFailure.Validation(emptyMap()),
            ApiError.Code.UNAUTHORIZED to ApiFailure.Unauthorized,
            ApiError.Code.FORBIDDEN to ApiFailure.Forbidden,
            ApiError.Code.NOT_FOUND to ApiFailure.NotFound,
            ApiError.Code.OVERLAP to ApiFailure.Overlap(null),
            ApiError.Code.CONFLICT to ApiFailure.Conflict,
            ApiError.Code.RATE_LIMITED to ApiFailure.RateLimited,
            ApiError.Code.SYNC_PAUSED to ApiFailure.SyncPaused,
            ApiError.Code.DEMO_DISABLED to ApiFailure.DemoDisabled,
            ApiError.Code.INTERNAL to ApiFailure.ServerError,
        )
        for ((code, expected) in cases) {
            val failure = ApiFailure.from(ApiError(code, "raw server message with secret-token"))
            assertEquals("$code", expected, failure)
            val message = failure.message(strings)
            assertTrue("$code", message.isNotEmpty())
            assertFalse("$code", "secret-token" in message)
        }
    }

    @Test
    fun keepsTheFieldDetailsOfAValidationError() {
        val details = buildJsonObject {
            put("times[1].end_minute", "must be > start_minute")
            put("count", 3)
        }
        val failure = ApiFailure.from(ApiError(ApiError.Code.VALIDATION, "validation failed", details))
        assertEquals(ApiFailure.Validation(mapOf("times[1].end_minute" to "must be > start_minute")), failure)
    }

    @Test
    fun keepsTheCellA409NamesAsNumbersAndNothingWhenTheDetailsAreNotThreeNumbers() {
        fun overlap(details: JsonObject?): ApiFailure =
            ApiFailure.from(ApiError(ApiError.Code.OVERLAP, "a cell overlaps another cell", details))
        val cell = CellTime(weekday = 4, startMinute = 570, endMinute = 690)
        val cases: List<Triple<String, JsonObject?, ApiFailure>> = listOf(
            Triple("three numbers", buildJsonObject { put("weekday", 4); put("start_minute", 570); put("end_minute", 690) }, ApiFailure.Overlap(cell)),
            Triple("however the decoder typed the numbers", buildJsonObject { put("weekday", 4.0); put("start_minute", 570.0); put("end_minute", 690.0) }, ApiFailure.Overlap(cell)),
            Triple("one short", buildJsonObject { put("weekday", 4); put("start_minute", 570) }, ApiFailure.Overlap(null)),
            Triple("text", buildJsonObject { put("weekday", "4"); put("start_minute", 570); put("end_minute", 690) }, ApiFailure.Overlap(null)),
            Triple("a fraction", buildJsonObject { put("weekday", 4.5); put("start_minute", 570); put("end_minute", 690) }, ApiFailure.Overlap(null)),
            Triple("empty", JsonObject(emptyMap()), ApiFailure.Overlap(null)),
            Triple("no details", null, ApiFailure.Overlap(null)),
        )
        for ((name, details, expected) in cases) {
            assertEquals(name, expected, overlap(details))
        }
        assertEquals(ApiFailure.Overlap(cell).message(strings), ApiFailure.Overlap(null).message(strings))
    }

    @Test
    fun the409FixtureDecodesToItsCell() {
        val error = Fixtures.decode<ApiError>("error-overlap")
        assertEquals(ApiFailure.Overlap(CellTime(weekday = 4, startMinute = 570, endMinute = 690)), ApiFailure.from(error))
    }

    @Test
    fun classifiesWhatACallThrows() {
        assertEquals(ApiFailure.SessionExpired, ApiFailure.from(SessionExpiredException()))
        assertEquals(ApiFailure.SessionExpired, ApiFailure.from(SessionExpiredException(), status = 401))
        assertEquals(ApiFailure.Network, ApiFailure.from(SocketTimeoutException("timed out")))
        assertEquals(ApiFailure.Network, ApiFailure.from(IOException("not connected")))
        assertEquals(ApiFailure.UnexpectedResponse(200), ApiFailure.from(SerializationException("bad json"), status = 200))
        assertEquals(ApiFailure.UnexpectedResponse(null), ApiFailure.from(IllegalStateException("other")))
    }

    @Test
    fun aResponseWithoutAnErrorBodyIsItsStatus() {
        assertEquals(ApiFailure.ServiceUnavailable, ApiFailure.from(503, null))
        assertEquals(ApiFailure.UnexpectedResponse(502), ApiFailure.from(502, null))
        assertEquals(ApiFailure.NotFound, ApiFailure.from(404, Fixtures.decode<ApiError>("error-not-found")))
        assertEquals(ApiFailure.ServiceUnavailable, ApiFailure.unexpected(503))
        assertEquals(ApiFailure.UnexpectedResponse(500), ApiFailure.unexpected(500))
        assertEquals(ApiFailure.UnexpectedResponse(null), ApiFailure.unexpected(null))
    }

    @Test
    fun validationDetailsKeepOnlyTexts() {
        val details = JsonObject(mapOf("title" to JsonPrimitive("x"), "n" to JsonPrimitive(1), "flag" to JsonPrimitive(true)))
        assertEquals(ApiFailure.Validation(mapOf("title" to "x")), ApiFailure.from(ApiError(ApiError.Code.VALIDATION, "m", details)))
    }
}
