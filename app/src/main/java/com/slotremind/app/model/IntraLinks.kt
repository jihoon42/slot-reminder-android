package com.slotremind.app.model

import java.util.Locale

/**
 * The pages of the 42 intra the detail sheet opens (docs/app-ios.md §4). The app never writes to 42; these take the
 * user to where they can. Plain `https` strings: the screen hands them to `Intent.ACTION_VIEW`.
 */
object IntraLinks {
    /** `https://profile.intra.42.fr/slots`: where the user opens and closes slots. */
    const val SLOTS = "https://profile.intra.42.fr/slots"

    /**
     * `https://projects.intra.42.fr/projects/<slug>`: the project of an evaluation. Whatever the slug contains it
     * stays one path segment under `/projects/`; null when there is nothing to point at.
     */
    fun project(slug: String): String? {
        if (slug.isEmpty() || slug == "." || slug == "..") return null
        return "https://projects.intra.42.fr/projects/" + encodedSegment(slug)
    }

    /** RFC 3986 `pchar` without `/`: unreserved, sub-delims, `:` and `@` stay; everything else is percent-encoded. */
    private val allowed: Set<Char> =
        (('A'..'Z') + ('a'..'z') + ('0'..'9') + "-._~!$&'()*+,;=:@".toList()).toSet()

    private fun encodedSegment(text: String): String = buildString {
        for (byte in text.toByteArray(Charsets.UTF_8)) {
            val value = byte.toInt() and 0xFF
            if (value < 0x80 && value.toChar() in allowed) {
                append(value.toChar())
            } else {
                append('%').append(String.format(Locale.ROOT, "%02X", value))
            }
        }
    }
}
