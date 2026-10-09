package com.slotremind.app.model

import com.slotremind.app.api.ApiInstant
import java.net.URI
import java.net.URISyntaxException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * An ICS feed the user made (docs/app-ios.md §4): the spec's `Feed`. The server keeps only a hash of its URL, so a
 * feed on hand has none — the URL exists in [FeedCreated], the moment it is made, and never again. A flag the server
 * leaves out takes the spec's default.
 */
@Serializable
data class Feed(
    val id: Long,
    @SerialName("created_at")
    val createdAt: ApiInstant,
    /** When a calendar app last read it; null until one has. */
    @SerialName("last_fetched_at")
    val lastFetchedAt: ApiInstant? = null,
    @SerialName("include_evaluations")
    val includesEvaluations: Boolean = true,
    @SerialName("include_slots")
    val includesSlots: Boolean = true,
    @SerialName("include_timetable")
    val includesTimetable: Boolean = false,
    @SerialName("include_personal")
    val includesPersonal: Boolean = false,
)

/** What a new feed carries (the spec's defaults: evaluations and open slots). Every flag is sent. */
@Serializable
data class FeedInput(
    @SerialName("include_evaluations")
    val includeEvaluations: Boolean = true,
    @SerialName("include_slots")
    val includeSlots: Boolean = true,
    @SerialName("include_timetable")
    val includeTimetable: Boolean = false,
    @SerialName("include_personal")
    val includePersonal: Boolean = false,
) {
    /** A feed of nothing is not refused by the server, but there is no point in making one. */
    val includesSomething: Boolean
        get() = includeEvaluations || includeSlots || includeTimetable || includePersonal
}

/** `createFeed`'s answer: the feed, and its secret URL — shown once. */
@Serializable
data class FeedCreated(
    val feed: Feed,
    val url: String,
) {
    /** The URL as one, or null when what the server sent is not a URL — not a state the user can act on; the store reports it. */
    val feedUrl: URI?
        get() = try {
            URI(url).takeIf { it.scheme != null && it.host != null }
        } catch (_: URISyntaxException) {
            null
        }

    /** The token never goes into a log whole (CLAUDE.md). */
    override fun toString(): String = "FeedCreated(feed=$feed, url=…${url.takeLast(4)})"
}

/** The URL as a calendar app takes it. */
object FeedLinks {
    /**
     * `https://…/feeds/<token>.ics` as `webcal://…/feeds/<token>.ics`: the subscription form (docs/app-ios.md §4;
     * on Android it is offered as text to paste, app-android.md §3.2). null for a URL that is not http(s).
     */
    fun webcal(url: String): String? {
        val scheme = try {
            URI(url).scheme ?: return null
        } catch (_: URISyntaxException) {
            return null
        }
        if (!scheme.equals("https", ignoreCase = true) && !scheme.equals("http", ignoreCase = true)) return null
        return "webcal" + url.substring(scheme.length)
    }
}
