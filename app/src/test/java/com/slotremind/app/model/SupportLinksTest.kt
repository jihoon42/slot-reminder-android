package com.slotremind.app.model

import org.junit.Assert.assertEquals
import org.junit.Test

/** iOS `SupportLinksTests`: the pages the Settings tab links to are the server's, over https. */
class SupportLinksTest {
    @Test
    fun thePrivacyPolicyAndTheSupportPageAreTheServersOverHttps() {
        val pages = listOf(
            SupportLinks.privacyPolicy to "https://api.slotremind.com/privacy",
            SupportLinks.support to "https://api.slotremind.com/support",
        )
        for ((url, expected) in pages) {
            assertEquals(expected, url)
        }
    }
}
