package com.slotremind.app.services

import com.slotremind.app.BuildConfig
import java.net.URI
import java.net.URISyntaxException

/** Build-time values that reach the app through `BuildConfig` (docs/app-android.md §2): the server, the version. */
object AppConfiguration {
    /** `API_BASE_URL` is empty, or not an absolute http(s) URL with a host and no query or fragment: a build bug. */
    class ConfigurationException(message: String) : IllegalStateException(message)

    /** The server root every API path is appended to, e.g. `https://api.slotremind.com/v1`. */
    val apiBaseUrl: String
        get() = parseApiBaseUrl(BuildConfig.API_BASE_URL)

    /** `versionName`, e.g. "1.0". */
    val version: String = BuildConfig.VERSION_NAME

    /** `versionCode`, e.g. "1". */
    val build: String = BuildConfig.VERSION_CODE.toString()

    /**
     * Validates the raw value and drops trailing slashes so that paths append cleanly (iOS `parseAPIBaseURL`).
     * Pure, so the table test covers it.
     */
    fun parseApiBaseUrl(raw: String?): String {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) throw ConfigurationException("API_BASE_URL is missing")
        if (trimmed.any { it.isWhitespace() }) throw ConfigurationException("API_BASE_URL is not a URL: $trimmed")
        val uri = try {
            URI(trimmed)
        } catch (_: URISyntaxException) {
            throw ConfigurationException("API_BASE_URL is not a URL: $trimmed")
        }
        val scheme = uri.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") throw ConfigurationException("API_BASE_URL is not http(s): $trimmed")
        if (uri.host.isNullOrEmpty()) throw ConfigurationException("API_BASE_URL has no host: $trimmed")
        if (uri.rawQuery != null || uri.rawFragment != null) throw ConfigurationException("API_BASE_URL has a query or a fragment: $trimmed")
        return trimmed.trimEnd('/')
    }
}
