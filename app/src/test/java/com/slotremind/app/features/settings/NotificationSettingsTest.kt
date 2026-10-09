package com.slotremind.app.features.settings

import com.slotremind.app.Fixtures
import com.slotremind.app.api.ApiJson
import com.slotremind.app.features.timetable.QuarterHour
import com.slotremind.app.model.ApiFailure
import com.slotremind.app.model.LeadMinutes
import com.slotremind.app.model.NotificationSettings
import com.slotremind.app.model.QuietHours
import com.slotremind.app.model.ServerLocale
import com.slotremind.app.support.EnUsLocale
import com.slotremind.app.support.JvmFormatters
import com.slotremind.app.support.XmlStrings
import java.util.Locale
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * iOS `NotificationSettingsTests`: the settings model (docs/app-ios.md §4): the server's rules for leads, the quiet
 * hours, the digest minute as the picker holds it, the round trip through the wire, and the Settings words.
 */
class NotificationSettingsTest {
    @get:Rule
    val locale = EnUsLocale()

    private val strings = XmlStrings.en
    private val formatters = JvmFormatters.en

    @Test
    fun leadsAreStoredDescendingAndUniqueAsTheServerKeepsThem() {
        val cases = listOf(
            listOf(15, 60, 1440) to listOf(1440, 60, 15),
            listOf(60, 60, 15, 15, 1440) to listOf(1440, 60, 15),
            emptyList<Int>() to emptyList(),
            listOf(30) to listOf(30),
            listOf(5, 10080, 1, 5) to listOf(10080, 5, 1),
        )
        for ((input, expected) in cases) {
            assertEquals("$input", expected, LeadMinutes.normalized(input))
        }
    }

    @Test
    fun togglingAPresetAddsItOrTakesItAwayNormalized() {
        assertEquals(listOf(1440, 120, 60, 15), LeadMinutes.toggling(120, listOf(1440, 60, 15)))
        assertEquals(listOf(1440, 15), LeadMinutes.toggling(60, listOf(1440, 60, 15)))
        assertEquals("what is not a preset, descending", listOf(90, 7), LeadMinutes.custom(listOf(1440, 90, 60, 7)))
    }

    @Test
    fun aTypedLeadIsAWholeNumberOfMinutesInTheServersRangeNewAndWithinTheTen() {
        val cases = listOf(
            Triple("90", listOf(1440, 60), LeadMinutes.Parsed.Accepted(90)),
            Triple(" 45 ", listOf(1440), LeadMinutes.Parsed.Accepted(45)),
            Triple("1", emptyList(), LeadMinutes.Parsed.Accepted(1)),
            Triple("10080", emptyList(), LeadMinutes.Parsed.Accepted(10080)),
            Triple("0", emptyList(), LeadMinutes.Parsed.Rejected(LeadMinutes.InputIssue.OUT_OF_RANGE)),
            Triple("10081", emptyList(), LeadMinutes.Parsed.Rejected(LeadMinutes.InputIssue.OUT_OF_RANGE)),
            Triple("-5", emptyList(), LeadMinutes.Parsed.Rejected(LeadMinutes.InputIssue.OUT_OF_RANGE)),
            Triple("abc", emptyList(), LeadMinutes.Parsed.Rejected(LeadMinutes.InputIssue.NOT_A_NUMBER)),
            Triple("", emptyList(), LeadMinutes.Parsed.Rejected(LeadMinutes.InputIssue.NOT_A_NUMBER)),
            Triple("1.5", emptyList(), LeadMinutes.Parsed.Rejected(LeadMinutes.InputIssue.NOT_A_NUMBER)),
            Triple("60", listOf(1440, 60), LeadMinutes.Parsed.Rejected(LeadMinutes.InputIssue.ALREADY_THERE)),
            Triple("7", listOf(1, 2, 3, 4, 5, 6, 8, 9, 10, 11), LeadMinutes.Parsed.Rejected(LeadMinutes.InputIssue.TOO_MANY)),
            Triple("3", listOf(1, 2, 3, 4, 5, 6, 8, 9, 10, 11), LeadMinutes.Parsed.Rejected(LeadMinutes.InputIssue.ALREADY_THERE)),
        )
        for ((text, leads, expected) in cases) {
            assertEquals("'$text' into $leads", expected, LeadMinutes.parse(text, leads))
        }
    }

    @Test
    fun quietHoursMayCrossMidnightButNotStartAndEndAtTheSameMinute() {
        data class Case(val start: Int, val end: Int, val crosses: Boolean, val valid: Boolean)
        val cases = listOf(
            Case(1380, 480, true, true), Case(480, 1380, false, true), Case(0, 1439, false, true), Case(1439, 0, true, true),
            Case(600, 600, false, false), Case(-1, 480, false, false), Case(480, 1440, false, false),
        )
        for (case in cases) {
            val hours = QuietHours(case.start, case.end)
            assertEquals("$case", case.crosses, hours.crossesMidnight)
            assertEquals("$case", case.valid, hours.isValid)
        }
        assertEquals(QuietHours(1380, 480), QuietHours.STANDARD)
    }

    @Test
    fun theDigestAndQuietHourMinutesGoThroughTheQuarterHourPickerAndBack() {
        data class Case(val minute: Int, val shown: Pair<Int, Int>, val back: Int)
        val cases = listOf(
            Case(480, 8 to 0, 480), Case(0, 0 to 0, 0), Case(1425, 23 to 45, 1425), Case(1380, 23 to 0, 1380),
            // A minute off the quarter hour (another client stored it) shows as it is and snaps when picked.
            Case(1439, 23 to 59, 1425), Case(497, 8 to 17, 495),
        )
        for (case in cases) {
            assertEquals("$case", case.shown, QuarterHour.shown(case.minute))
            assertEquals("$case", case.back, QuarterHour.snap(case.minute, isEnd = false))
        }
    }

    @Test
    fun theDefaultsAreTheServers() {
        val defaults = NotificationSettings.defaults
        assertEquals(listOf(1440, 60, 15), defaults.evaluationLeads)
        assertEquals(listOf(30), defaults.slotLeads)
        assertTrue(defaults.notifyEvaluationCreated && defaults.notifyEvaluationCancelled && defaults.notifyConflict)
        assertNull(defaults.dailyDigestMinute)
        assertNull(defaults.quietHours)
    }

    @Test
    fun theWireConvertsBothWaysLeadsNormalizedQuietHoursAndTheDigestOptional() {
        val settings = ApiJson.decodeFromString(
            NotificationSettings.serializer(),
            """{"eval_reminder_leads": [15, 1440, 15], "slot_reminder_leads": [], "notify_eval_created": false,
               "notify_eval_cancelled": true, "notify_conflict": false, "daily_digest_minute": 540,
               "quiet_hours": {"start_minute": 1380, "end_minute": 480}}""",
        )
        assertEquals(listOf(1440, 15), settings.evaluationLeads)
        assertTrue(settings.slotLeads.isEmpty())
        assertFalse(settings.notifyEvaluationCreated)
        assertTrue(settings.notifyEvaluationCancelled)
        assertFalse(settings.notifyConflict)
        assertEquals(540, settings.dailyDigestMinute)
        assertEquals(QuietHours(1380, 480), settings.quietHours)

        val back = ApiJson.parseToJsonElement(ApiJson.encodeToString(NotificationSettings.serializer(), settings)).jsonObject
        assertEquals(listOf("1440", "15"), back.getValue("eval_reminder_leads").jsonArray.map { it.jsonPrimitive.content })
        assertEquals("540", back.getValue("daily_digest_minute").jsonPrimitive.content)
        assertEquals("1380", back.getValue("quiet_hours").jsonObject.getValue("start_minute").jsonPrimitive.content)

        val off = settings.copy(dailyDigestMinute = null, quietHours = null, evaluationLeads = listOf(60, 60, 1440))
        val encoded = ApiJson.parseToJsonElement(ApiJson.encodeToString(NotificationSettings.serializer(), off)).jsonObject
        assertFalse("off is absent: off on the server", "daily_digest_minute" in encoded.keys || "quiet_hours" in encoded.keys)
        assertEquals("sent in the stored form", listOf("1440", "60"), encoded.getValue("eval_reminder_leads").jsonArray.map { it.jsonPrimitive.content })
        assertTrue("every boolean is said: a missing one is false on the server", encoded.keys.containsAll(setOf("notify_eval_created", "notify_eval_cancelled", "notify_conflict")))
        assertEquals(listOf(1440, 60), off.normalized.evaluationLeads)
    }

    @Test
    fun theFixtureDecodesToTheDefaults() {
        assertEquals(NotificationSettings.defaults, Fixtures.decode<NotificationSettings>("settings"))
    }

    // Words

    @Test
    fun leadsAreNamedAndSummedUpWithTheLocalesUnits() {
        assertEquals("1 day", SettingsText.leadName(1440, formatters))
        assertEquals("2 hours", SettingsText.leadName(120, formatters))
        assertEquals("1 hour, 30 minutes", SettingsText.leadName(90, formatters))
        assertEquals("15 minutes", SettingsText.leadName(15, formatters))
        assertEquals("1 day, 1 hr, 15 min", SettingsText.leadsSummary(listOf(15, 1440, 60), strings, formatters))
        assertEquals("Off", SettingsText.leadsSummary(emptyList(), strings, formatters))
        assertEquals("Korean", SettingsText.languageName(ServerLocale.KO, Locale.US))
        assertEquals("프랑스어", SettingsText.languageName(ServerLocale.FR, Locale.KOREA))
    }

    @Test
    fun aFailedSaveSaysOfflineForNoNetworkARefusalForA400AndTheUsualOtherwise() {
        assertTrue(SettingsText.saveFailureMessage(ApiFailure.Network, strings).startsWith("Offline"))
        assertEquals("The server did not accept this change.", SettingsText.saveFailureMessage(ApiFailure.Validation(mapOf("quiet_hours" to "x")), strings))
        assertEquals(ApiFailure.ServerError.message(strings), SettingsText.saveFailureMessage(ApiFailure.ServerError, strings))
        assertEquals("At most 10 reminders.", SettingsText.inputIssueMessage(LeadMinutes.InputIssue.TOO_MANY, strings))
    }
}
