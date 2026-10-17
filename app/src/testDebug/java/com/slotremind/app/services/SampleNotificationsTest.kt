package com.slotremind.app.services

import com.slotremind.app.api.ApiResult
import com.slotremind.app.api.UserPatch
import com.slotremind.app.api.apiCall
import com.slotremind.app.api.apiCallNoBody
import com.slotremind.app.api.getOrThrow
import com.slotremind.app.model.ApiFailure
import com.slotremind.app.model.DeviceInput
import com.slotremind.app.model.FeedInput
import com.slotremind.app.model.FeedLinks
import com.slotremind.app.model.NotificationItem
import com.slotremind.app.model.NotificationSettings
import com.slotremind.app.model.Platform
import com.slotremind.app.model.PushEnvironment
import com.slotremind.app.model.PushRoute
import com.slotremind.app.model.QuietHours
import com.slotremind.app.model.ServerLocale
import com.slotremind.app.model.TimeRules
import com.slotremind.app.support.Zones
import com.slotremind.app.support.fakeServerApi
import com.slotremind.app.support.october
import java.time.Instant
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * iOS `SampleNotificationsTests` and the server part of `UITestPushTests`: the notification history the fake
 * server pages out, the settings and feeds it keeps under the server's rules, its device registrations, the
 * payload a fake tap carries, and the HTTP round trips through the client.
 */
class SampleNotificationsTest {
    /** Wednesday 2026-10-07 12:00 KST. */
    private val now: Instant = october(7, 12)
    private val ids = SampleNotifications.EvaluationIds(cached = 101, fetched = 202)
    private val examId = 303L

    // ---------------------------------------------------------------- Notifications

    @Test
    fun fortyFiveNotificationsNewestFirstEveryKindAndStatusIdsCountingDown() {
        val all = SampleNotifications.notifications(now, ids, examId)
        assertEquals(SampleNotifications.COUNT, all.size)
        assertEquals((0 until 45).map { 9000L - it }, all.map { it.id })
        assertTrue(all.zipWithNext().all { (a, b) -> a.scheduledFor.isAfter(b.scheduledFor) })
        assertEquals(NotificationItem.Kind.entries.toSet(), all.map { it.kind }.toSet())
        assertEquals(NotificationItem.Status.entries.toSet(), all.map { it.status }.toSet())
        assertEquals("the newest is still ahead", NotificationItem.Status.PENDING, all[0].status)
        assertTrue(all[0].scheduledFor.isAfter(now))
        assertTrue(all.drop(1).all { it.scheduledFor.isBefore(now) })
        assertTrue(all.filter { it.status == NotificationItem.Status.SENT }.all { it.sentAt != null })
        assertTrue(all.filter { it.status != NotificationItem.Status.SENT }.all { it.sentAt == null })
        assertTrue(all.all { it.title.isNotEmpty() && it.body.isNotEmpty() })
    }

    @Test
    fun theEvaluationIdsAlternateBetweenOneInTheLoadedAgendaAndOneToFetchOtherKindsCarryTheirOwnData() {
        val items = SampleNotifications.notifications(now, ids, examId)
        val evaluationKinds = setOf(
            NotificationItem.Kind.EVALUATION_REMINDER, NotificationItem.Kind.EVALUATION_CREATED, NotificationItem.Kind.CONFLICT,
            NotificationItem.Kind.EVALUATION_RESCHEDULED, NotificationItem.Kind.EVALUATION_CANCELLED,
        )
        val examKinds = setOf(NotificationItem.Kind.EXAM_REMINDER, NotificationItem.Kind.EXAM_CONFLICT, NotificationItem.Kind.EXAM_SLOT_OPEN)
        val cycle = SampleNotifications.kinds.size
        for ((index, item) in items.withIndex()) {
            val kind = checkNotNull(item.kind) { "item $index" }
            if (kind in evaluationKinds) {
                assertEquals("item $index", if ((index / cycle) % 2 == 0) ids.cached else ids.fetched, item.evaluationId)
            } else {
                assertNull("item $index", item.evaluationId)
            }
            assertEquals("item $index", kind in examKinds, item.examId == examId)
            val hasWindow = kind == NotificationItem.Kind.SLOT_REMINDER || kind == NotificationItem.Kind.EXAM_SLOT_OPEN
            assertEquals("item $index", hasWindow, item.slotWindowBegin != null)
            assertEquals("item $index", hasWindow, item.slotWindowEnd != null)
        }
        assertEquals(ids.cached, items[0].evaluationId)
        assertEquals(ids.fetched, items[cycle].evaluationId)
        assertEquals("an exam_slot_open row opens its exam", PushRoute.Exam(examId), PushRoute.from(items[10]))
    }

    @Test
    fun pagesTheDefault30Then15NextOffsetUntilTheEndTheLimitClampedToTheServersBounds() {
        val first = SampleNotifications.page(now, null, null, ids, examId)
        assertEquals(30, first.items.size)
        assertEquals(30, first.nextOffset)
        val second = SampleNotifications.page(now, 30, 30, ids, examId)
        assertEquals(15, second.items.size)
        assertNull(second.nextOffset)
        assertEquals("no gap, no overlap", 8971L, first.items.last().id)
        assertEquals(8970L, second.items.first().id)
        val small = SampleNotifications.page(now, 10, 40, ids, examId)
        assertEquals(5, small.items.size)
        assertNull(small.nextOffset)
        assertEquals(45, SampleNotifications.page(now, 500, 0, ids, examId).items.size)
        assertEquals(1, SampleNotifications.page(now, 0, 0, ids, examId).items.size)
        assertTrue(SampleNotifications.page(now, 30, 100, ids, examId).items.isEmpty())
    }

    // ---------------------------------------------------------------- Settings

    @Test
    fun aPutReplacesTheRowLeadsSortedAndDeduplicatedAMissingBooleanFalse() {
        val server = FakeSettingsServer()
        assertEquals(NotificationSettings.defaults, server.settings)
        val stored = server.replace(
            """{"eval_reminder_leads":[15,60,15,1440],"slot_reminder_leads":[],"notify_eval_created":true,"daily_digest_minute":540,"quiet_hours":{"start_minute":1380,"end_minute":480}}""",
        )
        assertEquals(listOf(1440, 60, 15), stored.evaluationLeads)
        assertTrue(stored.slotLeads.isEmpty())
        assertTrue(stored.notifyEvaluationCreated && !stored.notifyEvaluationCancelled && !stored.notifyConflict)
        assertEquals(540, stored.dailyDigestMinute)
        assertEquals(QuietHours(1380, 480), stored.quietHours)
        assertEquals(stored, server.settings)
    }

    @Test
    fun whatTheServerRefusesWithItsKey() {
        val cases = listOf(
            """{"eval_reminder_leads":[1,2,3,4,5,6,7,8,9,10,11]}""" to "eval_reminder_leads",
            """{"eval_reminder_leads":[1,1,1,1,1,1,1,1,1,1,1]}""" to "eval_reminder_leads",
            """{"slot_reminder_leads":[0]}""" to "slot_reminder_leads",
            """{"slot_reminder_leads":[10081]}""" to "slot_reminder_leads",
            """{"daily_digest_minute":1440}""" to "daily_digest_minute",
            """{"quiet_hours":{"start_minute":600,"end_minute":600}}""" to "quiet_hours",
            """{"quiet_hours":{"start_minute":-1,"end_minute":600}}""" to "quiet_hours",
            "not json" to "body",
        )
        for ((body, key) in cases) {
            val server = FakeSettingsServer()
            val rejection = assertThrows(body, FakeSettingsServer.Rejection::class.java) { server.replace(body) }
            assertEquals(body, setOf(key), rejection.details.keys)
            assertEquals("nothing stored", NotificationSettings.defaults, server.settings)
        }
    }

    // ---------------------------------------------------------------- Feeds

    @Test
    fun aFeedIsMadeWithTheSpecsDefaultsForAMissingFlagItsUrlAnsweredOnceRevokedByIdTwentyAtMost() {
        val server = FakeFeedServer()
        val (first, firstUrl) = server.create(null, now)
        assertEquals(1L, first.id)
        assertEquals(now, first.createdAt)
        assertNull(first.lastFetchedAt)
        assertTrue(first.includesEvaluations && first.includesSlots && !first.includesTimetable && !first.includesPersonal)
        assertTrue(firstUrl.startsWith(FakeFeedServer.BASE_URL) && firstUrl.endsWith(".ics"))
        val token = firstUrl.removePrefix(FakeFeedServer.BASE_URL).removeSuffix(".ics")
        assertEquals("32 random bytes as base64url", 43, token.length)
        assertTrue(token.all { it.isLetterOrDigit() || it == '-' || it == '_' })
        val (second, secondUrl) = server.create(FeedInput(includeEvaluations = false, includePersonal = true), now)
        assertEquals(2L, second.id)
        assertFalse(second.includesEvaluations)
        assertTrue(second.includesPersonal)
        assertNotEquals(firstUrl, secondUrl)
        assertEquals(listOf(1L, 2L), server.feeds.map { it.id })

        server.revoke(1)
        assertEquals(listOf(2L), server.feeds.map { it.id })
        assertThrows(FakeFeedServer.Rejection.NotFound::class.java) { server.revoke(1) }

        repeat(FakeFeedServer.MAX_ACTIVE - server.feeds.size) { server.create(null, now) }
        assertEquals(
            FakeFeedServer.Rejection.Validation(mapOf("feeds" to "at most 20 active feeds; revoke one first")),
            assertThrows(FakeFeedServer.Rejection.Validation::class.java) { server.create(null, now) },
        )
    }

    // ---------------------------------------------------------------- Over HTTP

    @Test
    fun theSettingsRoundTripThroughTheClientGetTheDefaultsPutAChangeGetItBackABadPutIsA400() = runTest {
        val server = FakeServerInterceptor(now = now, zone = Zones.seoul)
        val api = fakeServerApi(server, FakeServerInterceptor.SESSION_TOKEN)
        val loaded = apiCall { api.getNotificationSettings() }.getOrThrow()
        assertEquals(NotificationSettings.defaults, loaded)
        val changed = loaded.copy(evaluationLeads = listOf(15, 90, 1440), notifyConflict = false, quietHours = QuietHours.STANDARD)
        val saved = apiCall { api.updateNotificationSettings(changed) }.getOrThrow()
        assertEquals(changed.normalized, saved)
        assertEquals(saved, apiCall { api.getNotificationSettings() }.getOrThrow())
        assertEquals(
            ApiResult.Failure(ApiFailure.Validation(mapOf("quiet_hours" to "start and end must differ (omit quiet_hours to turn it off)"))),
            apiCall { api.updateNotificationSettings(saved.copy(quietHours = QuietHours(10, 10))) },
        )
        // The other account has its own row.
        val demo = fakeServerApi(server, FakeServerInterceptor.DEMO_SESSION_TOKEN)
        assertEquals(NotificationSettings.defaults, apiCall { demo.getNotificationSettings() }.getOrThrow())
    }

    @Test
    fun theHistoryIsPagedThroughTheClientAndItsFirstEvaluationIsOneOfTheSampleAgendas() = runTest {
        val server = FakeServerInterceptor(now = now, zone = Zones.seoul)
        val api = fakeServerApi(server, FakeServerInterceptor.SESSION_TOKEN)
        val first = apiCall { api.listNotifications() }.getOrThrow()
        assertEquals(30, first.items.size)
        assertEquals(30, first.nextOffset)
        val second = apiCall { api.listNotifications(limit = 30, offset = 30) }.getOrThrow()
        assertEquals(15, second.items.size)
        assertNull(second.nextOffset)
        assertEquals(server.notificationEvaluations.cached, first.items.first().evaluationId)
        // That evaluation is Monday's of this week in the agenda…
        val weekStart = october(5)
        val agenda = apiCall { api.getAgenda(weekStart, TimeRules.weekStart(weekStart, 1, Zones.seoul)) }.getOrThrow().items
        assertTrue(Router.evaluation(server.notificationEvaluations.cached, agenda) != null)
        // …and the one to fetch is three weeks on, which `listEvaluations` answers.
        val fetched = apiCall { api.listEvaluations(now, now.plusSeconds(30 * 86_400), includeCancelled = true) }.getOrThrow()
        assertTrue(fetched.any { it.id == server.notificationEvaluations.fetched })
        assertNull(Router.evaluation(server.notificationEvaluations.fetched, agenda))
    }

    @Test
    fun feedsThroughTheClientEmptyMadeWithTheUrlOnceListedWithoutItRevokedTheOtherAccountSeesNone() = runTest {
        val server = FakeServerInterceptor(now = now, zone = Zones.seoul)
        val api = fakeServerApi(server, FakeServerInterceptor.SESSION_TOKEN)
        assertTrue(apiCall { api.listFeeds() }.getOrThrow().isEmpty())
        val created = apiCall { api.createFeed(FeedInput()) }.getOrThrow()
        assertTrue(created.url.startsWith("https://"))
        assertTrue(FeedLinks.webcal(created.url) != null)
        assertEquals(listOf(created.feed), apiCall { api.listFeeds() }.getOrThrow())
        val demo = fakeServerApi(server, FakeServerInterceptor.DEMO_SESSION_TOKEN)
        assertTrue(apiCall { demo.listFeeds() }.getOrThrow().isEmpty())
        assertEquals(ApiResult.Success(Unit, 204), apiCallNoBody { api.revokeFeed(created.feed.id) })
        assertTrue(apiCall { api.listFeeds() }.getOrThrow().isEmpty())
        assertEquals(ApiResult.Failure(ApiFailure.NotFound), apiCallNoBody { api.revokeFeed(created.feed.id) })
    }

    @Test
    fun deletingTheAccountAnswers204AndStartsItsSettingsAndFeedsOverUpdateMeTakesALanguage() = runTest {
        val server = FakeServerInterceptor(now = now, zone = Zones.seoul)
        val api = fakeServerApi(server, FakeServerInterceptor.SESSION_TOKEN)
        apiCall { api.updateNotificationSettings(NotificationSettings.defaults.copy(notifyConflict = false)) }.getOrThrow()
        apiCall { api.createFeed(FeedInput()) }.getOrThrow()
        assertEquals(ApiResult.Success(Unit, 204), apiCallNoBody { api.deleteMe() })
        assertEquals(NotificationSettings.defaults, apiCall { api.getNotificationSettings() }.getOrThrow())
        assertTrue(apiCall { api.listFeeds() }.getOrThrow().isEmpty())

        val user = apiCall { api.updateMe(UserPatch(locale = ServerLocale.FR)) }.getOrThrow()
        assertEquals(ServerLocale.FR, user.locale)
        assertEquals(Zones.seoul.id, user.timeZoneId)
        assertEquals(ServerLocale.FR, apiCall { api.getMe() }.getOrThrow().locale)
    }

    // ---------------------------------------------------------------- Devices and a fake tap (iOS `UITestPushTests`)

    @Test
    fun aRegistrationIsKeptPerAccountAndAnsweredAsADeviceTheServersChecksRefuseWhatItWould() = runTest {
        val server = FakeServerInterceptor(now = now, zone = Zones.seoul)
        val student = fakeServerApi(server, FakeServerInterceptor.SESSION_TOKEN)
        val demo = fakeServerApi(server, FakeServerInterceptor.DEMO_SESSION_TOKEN)
        val installId = "7a0c2f1e-3b9d-4c58-9e21-5f6a7b8c9d0e"
        val input = DeviceInput(Platform.ANDROID, pushToken = FakeServerInterceptor.PUSH_TOKEN, pushEnv = null, pushEnabled = true, appVersion = "1.0 (1)", osVersion = "Android 16", timezone = "Asia/Seoul")
        val device = apiCall { student.registerDevice(installId, input) }.getOrThrow()
        assertEquals(installId, device.installId)
        assertEquals(input.pushToken, device.pushToken)
        assertNull(device.invalidatedAt)
        assertEquals(input, server.registeredDevices(isDemo = false)[installId])
        assertTrue("the demo account has none", server.registeredDevices(isDemo = true).isEmpty())

        // An iOS token without its gateway, a gateway on Android, a zone that is not a zone.
        val ios = input.copy(platform = Platform.IOS, pushEnv = null)
        assertEquals(ApiResult.Failure(ApiFailure.Validation(mapOf("push_env" to "required"))), apiCall { student.registerDevice(installId, ios) })
        val androidEnv = input.copy(pushEnv = PushEnvironment.PRODUCTION)
        assertEquals(ApiResult.Failure(ApiFailure.Validation(mapOf("push_env" to "must be null for android"))), apiCall { demo.registerDevice(installId, androidEnv) })
        val badZone = input.copy(timezone = "Mars/Olympus")
        assertEquals(ApiResult.Failure(ApiFailure.Validation(mapOf("timezone" to "must be an IANA zone name like Asia/Seoul"))), apiCall { student.registerDevice(installId, badZone) })
        assertEquals("the refused ones changed nothing", input, server.registeredDevices(isDemo = false)[installId])

        // Without a token nothing more is needed; unregistering forgets the install and is a 204 either way.
        val tokenless = DeviceInput(Platform.ANDROID, pushEnabled = false)
        apiCall { student.registerDevice(installId, tokenless) }.getOrThrow()
        assertEquals(tokenless, server.registeredDevices(isDemo = false)[installId])
        assertEquals(ApiResult.Success(Unit, 204), apiCallNoBody { student.unregisterDevice(installId) })
        assertTrue(server.registeredDevices(isDemo = false).isEmpty())
        assertEquals(ApiResult.Success(Unit, 204), apiCallNoBody { student.unregisterDevice(installId) })
    }

    @Test
    fun aFakeTapPointsAtWhatTheServerHasThisWeeksEvaluationNextWeeksTuesdayWindowNextMonday() {
        val server = FakeServerInterceptor(now = now, zone = Zones.seoul)
        val thisWeek = TimeRules.weekStart(now, Zones.seoul)
        val nextWeek = TimeRules.weekStart(thisWeek, 1, Zones.seoul)
        val reminder = checkNotNull(server.pushNotice("eval_reminder"))
        assertEquals(NotificationItem.Kind.EVALUATION_REMINDER, reminder.kind)
        assertEquals(PushRoute.Evaluation(server.notificationEvaluations.cached), reminder.route)
        assertEquals(PushRoute.Evaluation(server.notificationEvaluations.cached), server.pushNotice("conflict")?.route)
        val (begin, end) = SampleAgenda.tuesdayWindow(nextWeek, server.originHour, Zones.seoul)
        assertEquals(PushRoute.SlotWindow(begin, end), server.pushNotice("slot_reminder")?.route)
        assertTrue("always ahead: something of it can be booked", begin.isAfter(now))
        assertEquals(PushRoute.Day(nextWeek.atZone(Zones.seoul).toLocalDate()), server.pushNotice("daily_digest")?.route)
        assertEquals(PushRoute.Login, server.pushNotice("intra_token_invalid")?.route)
        assertNull(server.pushNotice("weekly_report"))
        // The exam kinds (1.1) point at next week's Friday exam, which is ahead and in the Home tab's range.
        val exam = SampleExams.examId(nextWeek)
        assertEquals(exam, server.notificationExam)
        for (kind in listOf("exam_reminder", "exam_conflict", "exam_slot_open")) {
            assertEquals(kind, PushRoute.Exam(exam), server.pushNotice(kind)?.route)
        }
        assertEquals(NotificationItem.Kind.EXAM_REMINDER, server.pushNotice("exam_reminder")?.kind)
        val (examBegin, examEnd) = SampleExams.bounds(nextWeek, server.originHour, Zones.seoul)
        assertTrue(examBegin.isAfter(now))
        assertTrue("inside the Home tab's sixty days", examEnd.isBefore(now.plusSeconds(60 * 86_400)))
        assertTrue(server.notificationEvaluations.cached != exam)
        // The window is the one the agenda serves for that week.
        val agenda = SampleAgenda.agenda(nextWeek, TimeRules.weekStart(nextWeek, 1, Zones.seoul), now, server.originHour, Zones.seoul, lastSyncAt = null).items
        assertEquals(begin, Router.slotWindow(begin, end, agenda)?.beginAt)
    }
}
