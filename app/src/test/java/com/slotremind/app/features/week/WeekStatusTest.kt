package com.slotremind.app.features.week

import com.slotremind.app.model.ApiFailure
import com.slotremind.app.model.SyncState
import com.slotremind.app.model.TimeZoneMismatch
import com.slotremind.app.support.EnUsLocale
import com.slotremind.app.support.JvmFormatters
import com.slotremind.app.support.XmlStrings
import com.slotremind.app.support.Zones
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

/**
 * iOS `WeekStatusTests`: the Week tab's status line and banner (docs/app-ios.md §4) as tables: what the stores' state
 * makes them, and what the line says. The `BannerDismissals` case is the store's (step 3); `isKept` is a set here.
 */
class WeekStatusTest {
    @get:Rule
    val locale = EnUsLocale()

    private val strings = XmlStrings.en
    private val formatters = JvmFormatters.en

    /** 2026-10-07T03:00:00Z. */
    private val now: Instant = Instant.ofEpochSecond(1_791_342_000)
    private val synced: Instant = now.minusSeconds(130)
    private val inParis = TimeZoneMismatch(device = Zones.seoul, server = Zones.paris)

    private fun status(
        syncState: SyncState,
        isLoading: Boolean = false,
        mismatch: TimeZoneMismatch? = null,
        isDemo: Boolean = false,
        kept: Set<TimeZoneMismatch> = emptySet(),
    ) = WeekStatus.make(syncState, isLoading, mismatch, isDemo) { it in kept }

    // The line

    @Test
    fun theLineSaysWhereTheSyncStands() {
        val cases = listOf(
            Triple(SyncState.Unknown, false, WeekStatus.Line.Blank),
            Triple(SyncState.Unknown, true, WeekStatus.Line.Updating),
            Triple(SyncState.Synced(synced), false, WeekStatus.Line.Updated(synced)),
            Triple(SyncState.Synced(synced), true, WeekStatus.Line.Updating),
            Triple(SyncState.Synced(null), false, WeekStatus.Line.Blank), // a demo account: no sync to report
            Triple(SyncState.Synced(null), true, WeekStatus.Line.Updating),
            Triple(SyncState.Offline(synced), false, WeekStatus.Line.Offline(synced)),
            Triple(SyncState.Offline(null), false, WeekStatus.Line.Offline(null)),
            Triple(SyncState.Offline(synced), true, WeekStatus.Line.Updating),
            Triple(SyncState.Paused(synced), false, WeekStatus.Line.Updated(synced)), // the banner says the rest
            Triple(SyncState.Paused(null), false, WeekStatus.Line.Blank),
        )
        for ((syncState, isLoading, expected) in cases) {
            assertEquals("$syncState, loading $isLoading", expected, status(syncState, isLoading).line)
        }
    }

    @Test
    fun theLinesWords() {
        fun text(line: WeekStatus.Line) = WeekStatusText.text(line, now, strings, formatters)
        assertNull(text(WeekStatus.Line.Blank))
        assertEquals("Updating…", text(WeekStatus.Line.Updating))
        assertEquals("Updated 2 minutes ago", text(WeekStatus.Line.Updated(synced)))
        assertEquals("Updated just now", text(WeekStatus.Line.Updated(now.minusSeconds(20))))
        assertEquals("Offline · last updated 2 minutes ago", text(WeekStatus.Line.Offline(synced)))
        assertEquals("Offline", text(WeekStatus.Line.Offline(null)))
    }

    @Test
    fun aSyncIsJustNowForItsFirstMinuteThenCountedFromTheCallersNow() {
        val cases = listOf(
            0L to "just now", -59L to "just now", 30L to "just now", // a moment `now` has not reached yet
            -61L to "1 minute ago", -3_700L to "1 hour ago",
            -86_400L to "yesterday", -172_800L to "2 days ago",
        )
        // A `now` far from the real one: the words must come from the distance between the two dates alone.
        for (base in listOf(now, Instant.now().plusSeconds(86_400L * 400))) {
            for ((offset, expected) in cases) {
                assertEquals("$offset s", expected, WeekStatusText.relative(base.plusSeconds(offset), base, strings, formatters))
            }
        }
    }

    // The banner

    @Test
    fun oneBannerAtATimeAPausedSyncBeforeATimeZoneThatDiffers() {
        val synced = SyncState.Synced(synced)
        val paused = SyncState.Paused(this.synced)
        val offline = SyncState.Offline(this.synced)
        assertNull(status(synced).banner)
        assertEquals(WeekStatus.Banner.Paused, status(paused).banner)
        assertEquals(WeekStatus.Banner.TimeZone(inParis), status(synced, mismatch = inParis).banner)
        assertEquals(WeekStatus.Banner.Paused, status(paused, mismatch = inParis).banner)
        assertEquals(WeekStatus.Banner.TimeZone(inParis), status(offline, mismatch = inParis).banner)
        assertEquals(WeekStatus.Banner.TimeZone(inParis), status(SyncState.Unknown, isLoading = true, mismatch = inParis).banner)
    }

    @Test
    fun theDemoAccountGetsNoBanner() {
        assertNull(status(SyncState.Synced(null), mismatch = inParis, isDemo = true).banner)
        assertNull(status(SyncState.Paused(null), mismatch = inParis, isDemo = true).banner)
        assertEquals(WeekStatus.Line.Blank, status(SyncState.Synced(null), mismatch = inParis, isDemo = true).line)
    }

    @Test
    fun aPairOfZonesTheUserKeptIsNotOfferedAgainAnotherPairIs() {
        val inNewYork = TimeZoneMismatch(device = Zones.seoul, server = Zones.newYork)
        val synced = SyncState.Synced(synced)
        assertNull(status(synced, mismatch = inParis, kept = setOf(inParis)).banner)
        assertEquals(WeekStatus.Banner.TimeZone(inNewYork), status(synced, mismatch = inNewYork, kept = setOf(inParis)).banner)
        assertEquals(WeekStatus.Banner.Paused, status(SyncState.Paused(this.synced), mismatch = inParis, kept = setOf(inParis)).banner)
        assertEquals("a pair is its two zone ids", inParis, TimeZoneMismatch(Zones.seoul, Zones.paris))
        assertNotEquals(inParis, TimeZoneMismatch(Zones.paris, Zones.seoul))
    }

    // A failed time zone change

    @Test
    fun aRefusedTimeZoneIsSaidAsThatAnyOtherFailureAsItIsEverywhere() {
        val refused = "The server did not accept this time zone."
        assertEquals(refused, WeekStatusText.timeZoneFailure(ApiFailure.Validation(emptyMap()), strings))
        assertEquals(refused, WeekStatusText.timeZoneFailure(ApiFailure.Validation(mapOf("timezone" to "unknown")), strings))
        assertNotEquals(refused, ApiFailure.Validation(emptyMap()).message(strings))
        assertEquals(ApiFailure.Network.message(strings), WeekStatusText.timeZoneFailure(ApiFailure.Network, strings))
        assertEquals(ApiFailure.ServerError.message(strings), WeekStatusText.timeZoneFailure(ApiFailure.ServerError, strings))
    }
}
