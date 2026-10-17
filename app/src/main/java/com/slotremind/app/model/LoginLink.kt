package com.slotremind.app.model

import java.net.URI
import java.net.URISyntaxException
import java.net.URLDecoder

/** What the `slotreminder://auth` callback carried. */
sealed interface LoginCallback {
    /** `?code=`: the one-time code to exchange. */
    data class Code(val code: String) : LoginCallback

    /** `?error=`, or a link that is not the callback at all. */
    data class Failure(val error: LoginError) : LoginCallback
}

/**
 * The two URLs of the login round trip (docs/app-ios.md §2, app-android.md §5.1): the page the Custom Tab opens and
 * the `slotreminder://auth` link the server sends the browser back to.
 */
object LoginLink {
    const val SCHEME = "slotreminder"
    const val HOST = "auth"

    /** `GET /auth/login?platform=android`, relative to `API_BASE_URL`. */
    fun start(baseUrl: String): String = baseUrl.trimEnd('/') + "/auth/login?platform=android"

    /** `slotreminder://auth?code=<one-time code>` on success, `slotreminder://auth?error=<code>` on failure. */
    fun parse(url: String): LoginCallback {
        val uri = try {
            URI(url)
        } catch (_: URISyntaxException) {
            return LoginCallback.Failure(LoginError.MalformedCallback)
        }
        if (!uri.scheme.equals(SCHEME, ignoreCase = true) || !uri.host.equals(HOST, ignoreCase = true)) {
            return LoginCallback.Failure(LoginError.MalformedCallback)
        }
        val items = queryItems(uri.rawQuery)
        val code = items.firstOrNull { it.first == "code" }?.second
        if (!code.isNullOrEmpty()) return LoginCallback.Code(code)
        val error = items.firstOrNull { it.first == "error" }?.second
        if (error != null) {
            return LoginCallback.Failure(LoginError.fromCallbackCode(error) ?: LoginError.MalformedCallback)
        }
        return LoginCallback.Failure(LoginError.MalformedCallback)
    }
}

/** The `name=value` pairs of a raw query, decoded; what [LoginLink] and [AppLink] read their links with. */
internal fun queryItems(rawQuery: String?): List<Pair<String, String>> =
    rawQuery.orEmpty().split('&').filter { it.isNotEmpty() }.map { item ->
        val name = item.substringBefore('=')
        val value = if ('=' in item) item.substringAfter('=') else ""
        URLDecoder.decode(name, "UTF-8") to URLDecoder.decode(value, "UTF-8")
    }
