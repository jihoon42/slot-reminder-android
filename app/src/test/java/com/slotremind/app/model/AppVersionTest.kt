package com.slotremind.app.model

import com.slotremind.app.services.AppConfiguration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * iOS `AppVersionTests`: the version the server reads off a device's `app_version` (docs/app-ios.md §5.3) — the same
 * parsing as `notify/versions.go`, the mark the exam notices need, and that this build is past it.
 */
class AppVersionTest {
    @Test
    fun theVersionTheServerReadsOffAppVersionIsTheLeadingDottedNumberComparedPartByPart() {
        val cases = listOf(
            "1.1.0 (1)" to AppVersion(1, 1, 0), "1.0.0 (9)" to AppVersion(1, 0, 0), "1.10" to AppVersion(1, 10, 0), "2" to AppVersion(2, 0, 0),
            " 1.1.0 " to AppVersion(1, 1, 0), "1.1.0.5" to AppVersion(1, 1, 0), "1.1 (2)" to AppVersion(1, 1, 0),
            "" to null, "beta" to null, "1..2" to null, ".1" to null, "1." to null, "v1.1.0" to null,
        )
        for ((text, expected) in cases) {
            assertEquals(text, expected, AppVersion.parse(text))
        }
    }

    @Test
    fun oneDotOneIsTheFirstVersionThatKnowsTheExamKindsOlderOnesAreBelowIt() {
        assertTrue(AppVersion(1, 1, 0) >= AppVersion.EXAM_NOTICES)
        assertTrue(AppVersion(1, 1, 1) > AppVersion.EXAM_NOTICES)
        assertTrue(AppVersion(1, 2, 0) > AppVersion.EXAM_NOTICES)
        assertTrue(AppVersion(2, 0, 0) > AppVersion.EXAM_NOTICES)
        assertTrue(AppVersion(1, 0, 9) < AppVersion.EXAM_NOTICES)
        assertTrue(AppVersion(0, 9, 0) < AppVersion.EXAM_NOTICES)
    }

    /** The build settings reach `BuildConfig`: this build reports a version the server plans exam notices for. */
    @Test
    fun theBuildsVersionIsOneDotOneOrLater() {
        val version = AppVersion.parse(AppConfiguration.version)
        assertNotNull("versionName is ${AppConfiguration.version}", version)
        assertTrue("versionName is ${AppConfiguration.version}", version!! >= AppVersion.EXAM_NOTICES)
        assertEquals("1.1 (2)", "${AppConfiguration.version} (${AppConfiguration.build})")
    }
}
