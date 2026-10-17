package com.slotremind.app.model

import com.slotremind.app.features.widget.WidgetLink
import com.slotremind.app.support.Zones
import com.slotremind.app.support.october
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * iOS `AppLinkTests`: the links the app answers from outside the login (docs/app-ios.md §4.1) — the widget's
 * `slotreminder://week` with or without a day, and nothing else.
 */
class AppLinkTest {
    private val thursday: PushRoute = PushRoute.Day(LocalDate.of(2026, 10, 8))

    /** (the link, the route — null for a link that is not the app's to open this way). */
    private val table: List<Pair<String, PushRoute?>> = listOf(
        "slotreminder://week" to PushRoute.Week,
        "SLOTREMINDER://Week" to PushRoute.Week,
        "slotreminder://week?day=2026-10-08" to thursday,
        "slotreminder://week?other=1&day=2026-10-08" to thursday,
        "slotreminder://week?day=2026-10-8" to PushRoute.Week,
        "slotreminder://week?day=" to PushRoute.Week,
        "slotreminder://week?day=tomorrow" to PushRoute.Week,
        "slotreminder://auth?code=abc" to null,
        "slotreminder://auth?error=access_denied" to null,
        "slotreminder://evaluation?id=1" to null,
        "slotreminder://" to null,
        "https://api.slotremind.com/week" to null,
        "telecadeta://week" to null,
        "not a link at all" to null,
    )

    @Test
    fun aLinkAndWhereItLeads() {
        for ((link, expected) in table) {
            assertEquals(link, expected, AppLink.route(link))
        }
    }

    @Test
    fun theWidgetsLinkParsesBackToTheDayItNamesAndTheLoginsCallbackIsLeftToTheLogin() {
        val url = WidgetLink.url(october(8, 14), Zones.seoul)
        assertEquals("slotreminder://week?day=2026-10-08", url)
        assertEquals(thursday, AppLink.route(url))
        assertEquals(PushRoute.Week, AppLink.route(WidgetLink.url(null, Zones.seoul)))
        val callback = "slotreminder://auth?code=one-time"
        assertNull(AppLink.route(callback))
        assertEquals(LoginCallback.Code("one-time"), LoginLink.parse(callback))
    }
}
