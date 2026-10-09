package com.slotremind.app.model

import com.slotremind.app.R
import com.slotremind.app.text.Strings
import java.io.IOException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The spec's `Error`: what the server sends with a 4xx or 5xx. Its `message` is never shown (docs/app-ios.md §5.5). */
@Serializable
data class ApiError(
    val code: Code,
    val message: String,
    /** Field-level details for `validation`; the cell for `overlap`. Free-form. */
    val details: JsonObject? = null,
) {
    @Serializable
    enum class Code {
        @SerialName("validation")
        VALIDATION,

        @SerialName("unauthorized")
        UNAUTHORIZED,

        @SerialName("forbidden")
        FORBIDDEN,

        @SerialName("not_found")
        NOT_FOUND,

        @SerialName("overlap")
        OVERLAP,

        @SerialName("conflict")
        CONFLICT,

        @SerialName("rate_limited")
        RATE_LIMITED,

        @SerialName("sync_paused")
        SYNC_PAUSED,

        @SerialName("demo_disabled")
        DEMO_DISABLED,

        @SerialName("internal")
        INTERNAL,
    }
}

/** `AuthInterceptor` saw a 401 on an authenticated request (step 3); the session store signs out. */
class SessionExpiredException : IOException("the session has expired")

/**
 * What a failed API call means to the user (docs/app-ios.md §5.5, app-android.md §5.5).
 *
 * Built from the server's `Error.code`, from a transport error, or from a status the spec does not document —
 * never from the raw server message, so no token or code can reach a screen.
 */
sealed class ApiFailure {
    /** Field-level messages from `details`, keyed by field path. Only the keys are used (the words are the app's). */
    data class Validation(val fields: Map<String, String>) : ApiFailure()

    data object Unauthorized : ApiFailure()

    data object Forbidden : ApiFailure()

    data object NotFound : ApiFailure()

    /**
     * `overlap`: a timetable cell would overlap another cell of the same timetable. The cell is the one the server
     * could not place, as its `details` name it; null when they do not.
     */
    data class Overlap(val cell: CellTime?) : ApiFailure()

    data object Conflict : ApiFailure()

    data object RateLimited : ApiFailure()

    data object SyncPaused : ApiFailure()

    data object DemoDisabled : ApiFailure()

    /** `internal`. */
    data object ServerError : ApiFailure()

    /**
     * 503: the server is up but cannot do this — a dependency is down, or a feature it is not configured for (feed
     * URLs without `PUBLIC_BASE_URL`). Not in the spec's responses: it arrives as an undocumented status.
     */
    data object ServiceUnavailable : ApiFailure()

    /** The interceptor saw a 401 on an authenticated request; the session store has already signed out. */
    data object SessionExpired : ApiFailure()

    /** No response at all (an `IOException`). */
    data object Network : ApiFailure()

    /** An undocumented status, or a body that could not be decoded. */
    data class UnexpectedResponse(val status: Int?) : ApiFailure()

    fun message(strings: Strings): String = when (this) {
        is Validation -> strings.get(R.string.some_fields_are_not_valid)
        Unauthorized, SessionExpired -> strings.get(R.string.your_session_has_expired_please_log_in_a)
        Forbidden -> strings.get(R.string.you_do_not_have_access_to_this)
        NotFound -> strings.get(R.string.this_was_already_deleted)
        is Overlap -> strings.get(R.string.overlaps_another_time_in_this_timetable)
        Conflict -> strings.get(R.string.this_was_changed_elsewhere_refresh_and_t)
        RateLimited -> strings.get(R.string.too_many_attempts_please_wait_a_moment_a)
        SyncPaused -> strings.get(R.string.your_42_login_has_expired_log_in_again_t)
        DemoDisabled -> strings.get(R.string.reviewer_login_is_not_enabled_on_this_se)
        ServerError, is UnexpectedResponse -> strings.get(R.string.the_server_had_a_problem_please_try_agai)
        ServiceUnavailable -> strings.get(R.string.the_server_cannot_do_this_right_now_plea)
        Network -> strings.get(R.string.could_not_reach_the_server_check_your_co)
    }

    companion object {
        /** The failure a server `Error` body means. */
        fun from(error: ApiError): ApiFailure = when (error.code) {
            ApiError.Code.VALIDATION -> Validation(fieldMessages(error.details))
            ApiError.Code.UNAUTHORIZED -> Unauthorized
            ApiError.Code.FORBIDDEN -> Forbidden
            ApiError.Code.NOT_FOUND -> NotFound
            ApiError.Code.OVERLAP -> Overlap(overlapCell(error.details))
            ApiError.Code.CONFLICT -> Conflict
            ApiError.Code.RATE_LIMITED -> RateLimited
            ApiError.Code.SYNC_PAUSED -> SyncPaused
            ApiError.Code.DEMO_DISABLED -> DemoDisabled
            ApiError.Code.INTERNAL -> ServerError
        }

        /** A response that was not what the call wanted: its `Error` body when it had one, else its status alone. */
        fun from(status: Int, error: ApiError?): ApiFailure = error?.let(::from) ?: unexpected(status)

        /**
         * Classifies what a call threw: the interceptor's expired session, no connection, or a body that could not
         * be read (with the status it came with, when known).
         */
        fun from(thrown: Throwable, status: Int? = null): ApiFailure = when (thrown) {
            is SessionExpiredException -> SessionExpired
            is IOException -> Network
            is SerializationException -> unexpected(status)
            else -> unexpected(status)
        }

        /** A status the spec does not document for the call: 503 has a meaning of its own, the rest are what they are. */
        fun unexpected(status: Int?): ApiFailure = if (status == 503) ServiceUnavailable else UnexpectedResponse(status)

        private fun fieldMessages(details: JsonObject?): Map<String, String> =
            details.orEmpty().mapNotNull { (key, value) ->
                (value as? JsonPrimitive)?.takeIf { it.isString }?.let { key to it.content }
            }.toMap()

        /** The cell of a 409: `{"weekday": 1, "start_minute": 540, "end_minute": 630}`, three numbers. */
        private fun overlapCell(details: JsonObject?): CellTime? {
            val weekday = JsonValues.integer(details?.get("weekday")) ?: return null
            val startMinute = JsonValues.integer(details?.get("start_minute")) ?: return null
            val endMinute = JsonValues.integer(details?.get("end_minute")) ?: return null
            return CellTime(weekday = weekday.toInt(), startMinute = startMinute.toInt(), endMinute = endMinute.toInt())
        }
    }
}
