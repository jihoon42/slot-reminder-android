package com.slotremind.app.services

import com.slotremind.app.features.week.WeekStatus
import com.slotremind.app.model.SyncState
import com.slotremind.app.model.TimeZoneMismatch
import com.slotremind.app.support.Zones
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** iOS `WeekStatusTests.bannerDismissals` (deferred from step 2): the pairs the user kept, and the banner that reads them. */
class BannerDismissalsTest {
    private val inParis = TimeZoneMismatch(device = Zones.seoul, server = Zones.paris)

    @Test
    fun aKeptPairIsKeptAsItsTwoZoneIdsNotTheOtherWayRound() {
        val banners = BannerDismissals()
        assertFalse(banners.keepsTimeZones(inParis))
        banners.keepTimeZones(inParis)
        assertTrue(banners.keepsTimeZones(inParis))
        assertTrue(banners.keepsTimeZones(TimeZoneMismatch(device = Zones.seoul, server = Zones.paris)))
        assertFalse(banners.keepsTimeZones(TimeZoneMismatch(device = Zones.seoul, server = Zones.newYork)))
        assertFalse(banners.keepsTimeZones(TimeZoneMismatch(device = Zones.paris, server = Zones.seoul)))
        assertEquals(setOf(BannerDismissals.ZonePair("Asia/Seoul", "Europe/Paris")), banners.kept.value)

        val status = WeekStatus.make(
            syncState = SyncState.Synced(Instant.ofEpochSecond(1_791_341_870)), isLoading = false, mismatch = inParis, isDemo = false,
            isKept = { banners.keepsTimeZones(it) },
        )
        assertNull(status.banner)
    }
}
