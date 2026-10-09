package com.slotremind.app.features.feeds

import com.slotremind.app.Fixtures
import com.slotremind.app.api.ApiJson
import com.slotremind.app.model.ApiFailure
import com.slotremind.app.model.Feed
import com.slotremind.app.model.FeedCreated
import com.slotremind.app.model.FeedInput
import com.slotremind.app.model.FeedLinks
import com.slotremind.app.support.EnUsLocale
import com.slotremind.app.support.JvmFormatters
import com.slotremind.app.support.XmlStrings
import com.slotremind.app.support.Zones
import java.time.Instant
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** iOS `FeedModelTests`: the feed types (docs/app-ios.md §4): the decoding, the `webcal` link, and the words. */
class FeedModelTest {
    @get:Rule
    val locale = EnUsLocale()

    private val strings = XmlStrings.en
    private val formatters = JvmFormatters.en

    @Test
    fun aFeedDecodesWithEveryFlagAndAMissingFlagTakesTheSpecsDefault() {
        val feeds = Fixtures.decode<List<Feed>>("feeds")
        assertEquals(listOf(11L, 12L), feeds.map { it.id })
        assertTrue(feeds[0].includesEvaluations && feeds[0].includesSlots && !feeds[0].includesTimetable && !feeds[0].includesPersonal)
        assertTrue(feeds[1].includesEvaluations && !feeds[1].includesSlots && feeds[1].includesTimetable && feeds[1].includesPersonal)
        assertNotNull(feeds[0].lastFetchedAt)
        assertNull(feeds[1].lastFetchedAt)

        val bare = ApiJson.decodeFromString(Feed.serializer(), """{"id": 1, "created_at": "1970-01-01T00:00:00Z", "last_fetched_at": null}""")
        assertTrue(bare.includesEvaluations && bare.includesSlots && !bare.includesTimetable && !bare.includesPersonal)
    }

    @Test
    fun theInputSendsEveryFlagAndAFeedOfNothingIsKnownAsSuch() {
        val input = FeedInput(includeEvaluations = false, includeSlots = true, includeTimetable = false, includePersonal = true)
        val json = ApiJson.parseToJsonElement(ApiJson.encodeToString(FeedInput.serializer(), input)).jsonObject
        assertEquals("false", json.getValue("include_evaluations").jsonPrimitive.content)
        assertEquals("true", json.getValue("include_slots").jsonPrimitive.content)
        assertEquals("false", json.getValue("include_timetable").jsonPrimitive.content)
        assertEquals("true", json.getValue("include_personal").jsonPrimitive.content)
        assertTrue(FeedInput().includesSomething)
        assertFalse(FeedInput(includeEvaluations = false, includeSlots = false).includesSomething)
    }

    @Test
    fun theCreatedFeedCarriesItsUrlOnceAUrlThatIsNotOneIsRefused() {
        val created = Fixtures.decode<FeedCreated>("feed-created")
        assertEquals(13L, created.feed.id)
        assertEquals("https://api.example.com/v1/feeds/fixture-feed-token.ics", created.url)
        assertEquals("https://api.example.com/v1/feeds/fixture-feed-token.ics", created.feedUrl.toString())
        assertNull(FeedCreated(created.feed, "").feedUrl)
        assertNull(FeedCreated(created.feed, "not a url").feedUrl)
        assertFalse("the token stays out of logs", "fixture-feed-token" in created.toString())
    }

    @Test
    fun httpsBecomesWebcalWhichACalendarAppTakesAsASubscription() {
        val cases: List<Pair<String, String?>> = listOf(
            "https://api.slotremind.com/v1/feeds/abc_-123.ics" to "webcal://api.slotremind.com/v1/feeds/abc_-123.ics",
            "http://localhost:8080/v1/feeds/t.ics" to "webcal://localhost:8080/v1/feeds/t.ics",
            "HTTPS://Example.com/x.ics" to "webcal://Example.com/x.ics",
            "ftp://example.com/x.ics" to null,
            "slotreminder://auth?code=x" to null,
        )
        for ((url, expected) in cases) {
            assertEquals(url, expected, FeedLinks.webcal(url))
        }
    }

    @Test
    fun theRowNamesWhatAFeedIncludesWhenItWasMadeAndWhenItWasLastRead() {
        val feeds = Fixtures.decode<List<Feed>>("feeds")
        assertEquals("Evaluations, Open slots", FeedText.includes(feeds[0], strings, formatters))
        assertEquals("Evaluations, Weekly events, Events", FeedText.includes(feeds[1], strings, formatters))
        val nothing = Feed(1, feeds[0].createdAt, null, includesEvaluations = false, includesSlots = false, includesTimetable = false, includesPersonal = false)
        assertEquals("Nothing", FeedText.includes(nothing, strings, formatters))
        assertEquals("Created Sep 20, 2026", FeedText.created(feeds[0].createdAt, Zones.seoul, strings, formatters))
        val now = Instant.ofEpochSecond(1_791_342_000) // 2026-10-07T03:00:00Z
        assertEquals("Last read 20 minutes ago", FeedText.lastFetched(feeds[0].lastFetchedAt, now, strings, formatters))
        assertEquals("Not read by a calendar yet", FeedText.lastFetched(null, now, strings, formatters))
        assertEquals("This server does not provide calendar feeds.", FeedText.creationFailure(ApiFailure.ServiceUnavailable, strings))
        assertEquals("You already have 20 feeds. Revoke one first.", FeedText.creationFailure(ApiFailure.Validation(mapOf("feeds" to "x")), strings))
        assertEquals(ApiFailure.Network.message(strings), FeedText.creationFailure(ApiFailure.Network, strings))
    }
}
