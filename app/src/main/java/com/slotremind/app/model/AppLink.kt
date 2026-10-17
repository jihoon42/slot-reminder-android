package com.slotremind.app.model

import com.slotremind.app.api.parseApiDate
import java.net.URI
import java.net.URISyntaxException
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * A link that opens the app from outside the login round trip (docs/app-ios.md §4.1): the widget's
 * `slotreminder://week`, with `?day=YYYY-MM-DD` when it shows something on a day — the Week tab, at that day's
 * week, through the same `Router` a tapped notification takes. null for any other link: the 42 login's
 * `slotreminder://auth` callback is [LoginLink]'s, and anything unknown is nobody's. The scheme is the login's.
 */
object AppLink {
    const val SCHEME = LoginLink.SCHEME
    const val HOST = "week"
    const val DAY_QUERY = "day"

    /** Where `url` leads: [PushRoute.Day] for a well-formed day, [PushRoute.Week] for the bare link, null for anything else. */
    fun route(url: String): PushRoute? {
        val uri = try {
            URI(url)
        } catch (_: URISyntaxException) {
            return null
        }
        if (!SCHEME.equals(uri.scheme, ignoreCase = true) || !HOST.equals(uri.host, ignoreCase = true)) return null
        val day = queryItems(uri.rawQuery).firstOrNull { it.first == DAY_QUERY }?.second?.let(::parseApiDate)
        return day?.let(PushRoute::Day) ?: PushRoute.Week
    }

    /** The link to the Week tab at `day`, or to the tab alone when there is no day: what the widget's tap sends. */
    fun week(day: LocalDate?): String =
        if (day == null) "$SCHEME://$HOST" else "$SCHEME://$HOST?$DAY_QUERY=${day.format(DateTimeFormatter.ISO_LOCAL_DATE)}"
}
