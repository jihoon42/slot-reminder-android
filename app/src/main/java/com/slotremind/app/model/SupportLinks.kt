package com.slotremind.app.model

import java.net.URI

/**
 * The two pages the Settings tab links to (docs/app-ios.md §4, §12-3): the privacy policy and the support page,
 * served by the server next to the API — the same addresses the store listings carry. Fixed: should the pages move
 * to another domain, the server redirects and the app does not change.
 */
object SupportLinks {
    const val HOST = "api.slotremind.com"

    /** `https://api.slotremind.com/privacy`. */
    val privacyPolicy: String = page("/privacy")

    /** `https://api.slotremind.com/support`. */
    val support: String = page("/support")

    /** `https://<host><path>`. */
    fun page(path: String): String = URI("https", HOST, path, null).toString()
}
