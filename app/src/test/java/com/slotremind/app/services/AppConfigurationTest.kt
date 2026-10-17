package com.slotremind.app.services

import java.net.URI
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/** iOS `AppConfigurationTests`: what `API_BASE_URL` may be, and that the build carries the production server. */
class AppConfigurationTest {
    @Test
    fun acceptsAbsoluteHttpUrlsAndTrimsWhitespaceAndTrailingSlashes() {
        val cases = listOf(
            "https://api.slotremind.com/v1" to "https://api.slotremind.com/v1",
            "https://api.slotremind.com/v1/" to "https://api.slotremind.com/v1",
            "https://api.slotremind.com/v1//" to "https://api.slotremind.com/v1",
            "https://api.slotremind.com" to "https://api.slotremind.com",
            "http://localhost:8080/v1" to "http://localhost:8080/v1",
            "  https://api.slotremind.com/v1\n" to "https://api.slotremind.com/v1",
            "HTTPS://api.slotremind.com/v1" to "HTTPS://api.slotremind.com/v1",
        )
        for ((raw, expected) in cases) {
            assertEquals(raw, expected, AppConfiguration.parseApiBaseUrl(raw))
        }
    }

    @Test
    fun rejectsRelativeNonHttpAndQueryCarryingValues() {
        val cases = listOf(
            "api.slotremind.com/v1", "/v1", "ftp://api.slotremind.com/v1", "https:///v1",
            "https://api.slotremind.com/v1?debug=1", "https://api.slotremind.com/v1#top", "https://api.slotremind.com/v1 extra",
        )
        for (raw in cases) {
            assertThrows(raw, AppConfiguration.ConfigurationException::class.java) { AppConfiguration.parseApiBaseUrl(raw) }
        }
    }

    @Test
    fun treatsNullEmptyAndWhitespaceOnlyValuesAsMissing() {
        for (raw in listOf(null, "", "   ", "\n")) {
            assertThrows("$raw", AppConfiguration.ConfigurationException::class.java) { AppConfiguration.parseApiBaseUrl(raw) }
        }
    }

    /** The `buildConfigField` of app/build.gradle.kts: every build type points at the production server. */
    @Test
    fun theBuildCarriesTheProductionServerUrl() {
        val url = URI(AppConfiguration.apiBaseUrl)
        assertEquals("https", url.scheme)
        assertEquals("api.slotremind.com", url.host)
        assertEquals("/v1", url.path)
        assertEquals("1.1", AppConfiguration.version)
        assertEquals("2", AppConfiguration.build)
    }
}
