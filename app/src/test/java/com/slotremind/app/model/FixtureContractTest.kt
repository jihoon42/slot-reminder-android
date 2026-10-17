package com.slotremind.app.model

import com.slotremind.app.Fixtures
import com.slotremind.app.api.ApiJson
import java.io.File
import java.time.LocalDate
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.serializer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The contract with the spec (docs/app-android.md §2, §10): every fixture — a server response copied from iOS —
 * decodes as the type the app reads that response into, and writes back as the same value — or, for the one
 * answer the app must refuse, does not decode; the input types write what the server takes. The fixture → type table
 * is in `Fixtures.kt`.
 */
class FixtureContractTest {
    private class Case(val name: String, val decode: () -> Any, val roundTrip: () -> Unit)

    /** A fixture the app refuses as a whole: decoding it as its type fails, and the call is an unexpected answer. */
    private inline fun <reified T : Any> refused(name: String): Case {
        val serializer: KSerializer<T> = serializer<T>()
        val decode = { assertThrows(name, SerializationException::class.java) { ApiJson.decodeFromString(serializer, Fixtures.text(name)) } }
        return Case(name = name, decode = decode, roundTrip = { decode() })
    }

    private inline fun <reified T : Any> case(name: String): Case {
        val serializer: KSerializer<T> = serializer<T>()
        return Case(
            name = name,
            decode = { ApiJson.decodeFromString(serializer, Fixtures.text(name)) },
            roundTrip = {
                val value = ApiJson.decodeFromString(serializer, Fixtures.text(name))
                val again = ApiJson.decodeFromString(serializer, ApiJson.encodeToString(serializer, value))
                assertEquals(name, value, again)
            },
        )
    }

    private val cases: List<Case> = listOf(
        case<Agenda>("agenda"),
        case<Agenda>("agenda-empty"),
        case<SyncStatus>("sync-requested"),
        case<SyncStatus>("sync-requested-first"),
        case<SyncStatus>("sync-not-requested"),
        case<SyncStatus>("sync-completed"),
        case<SyncStatus>("sync-paused"),
        case<List<Evaluation>>("evaluations"),
        case<List<Timetable>>("timetables"),
        case<Timetable>("timetable-created"),
        case<Timetable>("timetable-renamed"),
        case<TimetableItem>("timetable-item"),
        case<PersonalEvent>("event-created"),
        case<PersonalEvent>("event-updated"),
        case<Session>("session"),
        case<Session>("session-renewed"),
        case<Session>("session-other"),
        case<Session>("session-demo"),
        case<User>("me"),
        case<User>("me-locale-en"),
        case<NotificationSettings>("settings"),
        case<NotificationSettings>("settings-saved"),
        case<List<Feed>>("feeds"),
        case<FeedCreated>("feed-created"),
        case<NotificationPage>("notifications-page1"),
        case<NotificationPage>("notifications-page2"),
        case<NotificationPage>("notifications-empty"),
        case<NotificationPage>("notifications-unknown-kind"),
        case<LogtimeMonth>("logtime"),
        case<LogtimeMonth>("logtime-no-cap"),
        case<LogtimeMonth>("logtime-disabled"),
        case<LogtimeMonth>("logtime-pending"),
        refused<LogtimeMonth>("logtime-bad-month"),
        case<ExamList>("exams"),
        case<ExamList>("exams-empty"),
        case<ExamList>("exams-disabled"),
        case<Device>("device"),
        case<ApiError>("error-validation"),
        case<ApiError>("error-unauthorized"),
        case<ApiError>("error-demo-disabled"),
        case<ApiError>("error-not-found"),
        case<ApiError>("error-overlap"),
        case<ApiError>("error-item-validation"),
        case<ApiError>("error-event-validation"),
        case<ApiError>("error-event-all-day"),
        case<ApiError>("error-settings-validation"),
        case<ApiError>("error-timezone"),
        case<ApiError>("error-feeds-limit"),
        case<ApiError>("error-sync-paused"),
    )

    @Test
    fun everyFixtureDecodesAsItsResponseType() {
        for (case in cases) {
            val value = runCatching { case.decode() }
            assertTrue("${case.name}: ${value.exceptionOrNull()}", value.isSuccess)
        }
    }

    @Test
    fun everyFixtureWritesBackAsTheSameValue() {
        for (case in cases) {
            case.roundTrip()
        }
    }

    @Test
    fun theTableCoversEveryFixtureFileOnce() {
        val folder = File(checkNotNull(Fixtures::class.java.getResource("/fixtures")).toURI())
        val files = folder.listFiles { file -> file.extension == "json" }.orEmpty().map { it.nameWithoutExtension }
        assertEquals(49, files.size)
        assertEquals(files.sorted(), cases.map { it.name }.sorted())
    }

    @Test
    fun aMissingKeyAndAnExplicitNullBothReadAsNull() {
        val agenda = Fixtures.decode<Agenda>("agenda")
        val evaluations = agenda.items.filterIsInstance<Evaluation>()
        assertEquals("key absent", null, evaluations[2].correctorLogin)
        assertEquals("explicit null", null, evaluations[3].correctorLogin)
        val sets = Fixtures.decode<List<Timetable>>("timetables")
        assertEquals("key absent", null, sets[1].items[0].memo)
        assertEquals("explicit null", null, sets[1].items[1].color)
        assertEquals("explicit null", null, Fixtures.decode<NotificationSettings>("settings").quietHours)
        assertEquals("key absent", null, Fixtures.decode<SyncStatus>("sync-requested-first").lastSuccessAt)
        val plainExam = Fixtures.decode<ExamList>("exams").items[1]
        assertEquals("explicit null", null, plainExam.location)
        assertEquals("key absent", null, plainExam.campusId)
        assertEquals("explicit null", null, Fixtures.decode<LogtimeMonth>("logtime-no-cap").dailyCapHours)
    }

    @Test
    fun aKindTheAppDoesNotKnowIsOneRowNotAFailedPageAndWritesBackAsItCame() {
        val page = Fixtures.decode<NotificationPage>("notifications-unknown-kind")
        assertEquals(listOf(NotificationItem.Kind.EXAM_SLOT_OPEN, null, NotificationItem.Kind.EXAM_REMINDER), page.items.map { it.kind })
        assertEquals(listOf(null, "weekly_report", null), page.items.map { it.unknownKind })
        val again = ApiJson.encodeToString(NotificationPage.serializer(), page)
        assertTrue(again, "\"kind\":\"weekly_report\"" in again)
    }

    @Test
    fun fractionalSecondsAreReadWithoutALenientDecoder() {
        assertEquals("2026-09-15T02:00:00.500Z", Fixtures.decode<User>("me").createdAt.toString())
        assertEquals("2026-10-18T11:33:20.123456Z", Fixtures.decode<Session>("session").expiresAt.toString())
    }

    private fun keysOf(json: String): Set<String> = ApiJson.parseToJsonElement(json).jsonObject.keys

    @Test
    fun inputsLeaveNullsOutAndSayEveryBoolean() {
        val event = PersonalEventInput(
            title = "Board games", startsAt = Fixtures.decode<PersonalEvent>("event-created").startsAt,
            endsAt = Fixtures.decode<PersonalEvent>("event-created").endsAt, isAllDay = false,
            location = null, memo = null, color = null,
        )
        val eventJson = ApiJson.encodeToString(PersonalEventInput.serializer(), event)
        assertEquals(setOf("title", "starts_at", "ends_at", "all_day"), keysOf(eventJson))
        assertEquals(event, ApiJson.decodeFromString(PersonalEventInput.serializer(), eventJson))

        val item = TimetableItemInput(
            title = "Networks", color = null, location = "B102", memo = null,
            cells = listOf(
                TimetableCellInput(CellTime(4, 570, 690), null),
                TimetableCellInput(CellTime(6, 0, 1440), "Lab"),
            ),
        )
        val itemJson = ApiJson.encodeToString(TimetableItemInput.serializer(), item)
        assertEquals(setOf("title", "location", "times"), keysOf(itemJson))
        val cells = ApiJson.parseToJsonElement(itemJson).jsonObject.getValue("times")
        assertEquals(setOf("weekday", "start_minute", "end_minute"), cells.jsonArray[0].jsonObject.keys)
        assertEquals(item, ApiJson.decodeFromString(TimetableItemInput.serializer(), itemJson))

        val set = TimetableInput("Fall", LocalDate.of(2026, 9, 1), LocalDate.of(2026, 12, 31))
        val setJson = ApiJson.encodeToString(TimetableInput.serializer(), set)
        assertTrue(setJson, "\"valid_from\":\"2026-09-01\"" in setJson && "\"valid_to\":\"2026-12-31\"" in setJson)
        assertEquals(set, ApiJson.decodeFromString(TimetableInput.serializer(), setJson))

        val feed = FeedInput(includeEvaluations = false, includeSlots = true, includeTimetable = false, includePersonal = true)
        val feedJson = ApiJson.encodeToString(FeedInput.serializer(), feed)
        assertEquals(
            setOf("include_evaluations", "include_slots", "include_timetable", "include_personal"),
            keysOf(feedJson),
        )
        assertEquals(feed, ApiJson.decodeFromString(FeedInput.serializer(), feedJson))

        val device = DeviceInput(platform = Platform.ANDROID, pushToken = null, pushEnabled = false, timezone = "Asia/Seoul")
        val deviceJson = ApiJson.encodeToString(DeviceInput.serializer(), device)
        assertEquals(setOf("platform", "push_enabled", "timezone"), keysOf(deviceJson))
        assertFalse("push_env is iOS only", "push_env" in deviceJson)
        assertEquals(device, ApiJson.decodeFromString(DeviceInput.serializer(), deviceJson))

        val settings = NotificationSettings.defaults
        val settingsJson = ApiJson.encodeToString(NotificationSettings.serializer(), settings)
        assertEquals(
            setOf("eval_reminder_leads", "slot_reminder_leads", "notify_eval_created", "notify_eval_cancelled", "notify_conflict"),
            keysOf(settingsJson),
        )
        assertEquals(settings, ApiJson.decodeFromString(NotificationSettings.serializer(), settingsJson))
    }
}
