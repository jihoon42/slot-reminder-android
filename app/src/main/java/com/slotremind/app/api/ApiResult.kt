package com.slotremind.app.api

import com.slotremind.app.model.ApiError
import com.slotremind.app.model.ApiFailure
import java.net.HttpURLConnection
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.serialization.SerializationException
import retrofit2.Response

/** What an API call came to: the body it wanted, or why not (iOS `Result<T, APIFailure>`). */
sealed interface ApiResult<out T> {
    data class Success<T>(val value: T, val status: Int) : ApiResult<T>

    data class Failure(val failure: ApiFailure) : ApiResult<Nothing>

    val valueOrNull: T?
        get() = (this as? Success)?.value

    val failureOrNull: ApiFailure?
        get() = (this as? Failure)?.failure

    fun <R> map(transform: (T) -> R): ApiResult<R> = when (this) {
        is Success -> Success(transform(value), status)
        is Failure -> this
    }
}

/** The value, or the test fails: what a test writes for a call it expects to succeed. */
fun <T> ApiResult<T>.getOrThrow(): T = when (this) {
    is ApiResult.Success -> value
    is ApiResult.Failure -> throw IllegalStateException("expected a success, got $failure")
}

/**
 * The one place a response becomes a result (docs/app-android.md §5.5): a 2xx with a body is the value; a 2xx
 * without one (204, or a body the call did not want) is [ApiResult.Success] of `Unit` for [apiCallNoBody] and a
 * failure here; any other status is read as the server's `Error` when it carries one, else by the status alone;
 * what the call threw is classified by [ApiFailure.from] — the interceptor's expired session, no connection, a body
 * that could not be read. A cancellation is not a failure: it goes on up, as it must.
 */
suspend fun <T : Any> apiCall(call: suspend () -> Response<T>): ApiResult<T> =
    try {
        val response = call()
        val body = response.body()
        when {
            !response.isSuccessful -> ApiResult.Failure(failure(response))
            body != null -> ApiResult.Success(body, response.code())
            else -> ApiResult.Failure(ApiFailure.unexpected(response.code()))
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (thrown: Exception) {
        ApiResult.Failure(ApiFailure.from(thrown))
    }

/** [apiCall] for an operation whose success has no body (204). */
suspend fun apiCallNoBody(call: suspend () -> Response<Unit>): ApiResult<Unit> =
    try {
        val response = call()
        if (response.isSuccessful) ApiResult.Success(Unit, response.code()) else ApiResult.Failure(failure(response))
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (thrown: Exception) {
        ApiResult.Failure(ApiFailure.from(thrown))
    }

/** A response that was not what the call wanted: its `Error` body when it has one, else what the status says. */
private fun failure(response: Response<*>): ApiFailure {
    val status = response.code()
    val error = response.errorBody()?.let { body ->
        try {
            ApiJson.decodeFromString(ApiError.serializer(), body.string())
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }
    if (error != null) return ApiFailure.from(error)
    return when (status) {
        HttpURLConnection.HTTP_UNAUTHORIZED -> ApiFailure.Unauthorized
        HttpURLConnection.HTTP_FORBIDDEN -> ApiFailure.Forbidden
        HttpURLConnection.HTTP_NOT_FOUND -> ApiFailure.NotFound
        else -> ApiFailure.unexpected(status)
    }
}
