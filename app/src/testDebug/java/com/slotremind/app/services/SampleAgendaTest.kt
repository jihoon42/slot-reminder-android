@file:OptIn(ExperimentalCoroutinesApi::class)

package com.slotremind.app.services

import com.slotremind.app.AppDependencies
import com.slotremind.app.UiTestMode
import com.slotremind.app.api.ApiResult
import com.slotremind.app.api.LoginCodeBody
import com.slotremind.app.api.apiCall
import com.slotremind.app.api.getOrThrow
import com.slotremind.app.features.upcoming.UpcomingSections
import com.slotremind.app.features.week.WeekLayout
import com.slotremind.app.model.AgendaItem
import com.slotremind.app.model.ApiFailure
import com.slotremind.app.model.ClassOccurrence
import com.slotremind.app.model.Evaluation
import com.slotremind.app.model.PersonalEvent
import com.slotremind.app.model.RefreshOutcome
import com.slotremind.app.model.SessionState
import com.slotremind.app.model.SlotWindow
import com.slotremind.app.model.SyncState
import com.slotremind.app.model.TimeRules
import com.slotremind.app.model.TimeZoneMismatch
import com.slotremind.app.model.displayTitle
import com.slotremind.app.model.signedInUser
import com.slotremind.app.support.XmlStrings
import com.slotremind.app.support.Zones
import com.slotremind.app.support.fakeServerApi
import com.slotremind.app.support.october
import java.io.File
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * iOS `SampleAgendaTests`: the sample week behind the fake server, the previews and several tests (docs/app-ios.md
 * §9) has to hold everything the grid can draw, fit the first screen whenever the app is started, and always leave
 * rows for the Upcoming tab — the smoke test and the screenshots stand on that.
 */
class SampleAgendaTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val strings = XmlStrings.en

    /** Monday 2026-10-05 00:00 KST. */
    private val weekStart: Instant = october(5)

    private fun titles(items: List<AgendaItem>): List<String> = items.map { it.displayTitle(strings) }

    @Test
    fun thePatternHangsOnTheHourAfterTheCurrentOneBetween8And19() {
        val cases = listOf(
            Triple(3, 0, 8), Triple(6, 59, 8), Triple(7, 0, 8), Triple(7, 59, 8), Triple(8, 10, 9), Triple(12, 30, 13),
            Triple(15, 59, 16), Triple(18, 59, 19), Triple(19, 0, 19), Triple(21, 59, 19), Triple(23, 30, 19),
        )
        for ((hour, minute, expected) in cases) {
            assertEquals("$hour:$minute", expected, SampleAgenda.originHour(october(6, hour, minute), Zones.seoul))
        }
    }

    @Test
    fun theFullWeekHasEveryKindBothConflictsLanesAShortSlotAndADayWithThreeAllDayEvents() {
        val items = SampleAgenda.items(weekStart = weekStart, zone = Zones.seoul)
        assertEquals(AgendaItem.Kind.entries.toSet(), items.map { it.kind }.toSet())
        assertTrue(items.any { it.kind == AgendaItem.Kind.EVALUATION && it.hasConflict })
        assertTrue(items.any { it.kind == AgendaItem.Kind.SLOT_WINDOW && it.hasConflict })
        assertTrue(items.any { it.kind == AgendaItem.Kind.EVALUATION && !it.hasConflict })
        assertTrue(items.any { it.kind == AgendaItem.Kind.CLASS_OCCURRENCE && it.color == null })
        assertTrue(items.any { it.kind == AgendaItem.Kind.EVENT && !it.isAllDay && it.color == null })
        assertEquals(items.size, items.map { it.key }.toSet().size)

        val layout = WeekLayout(items, weekStart, Zones.seoul)
        assertTrue("Thursday: a class beside an event", layout.days[3].blocks.any { it.laneCount == 2 })
        assertEquals("Friday: more all-day events than the strip has rows", 3, layout.days[4].allDay.size)
        assertEquals("the two-day event reaches Saturday", 1, layout.days[5].allDay.size)
        assertTrue("a single 15-minute chunk", layout.days.flatMap { it.blocks }.any { it.height == 15 })
        assertTrue(layout.days.flatMap { it.blocks }.all { !it.continues && !it.isContinuation })

        // The roles and the hidden corrector the detail sheet shows.
        val evaluations = items.filterIsInstance<Evaluation>()
        assertEquals(setOf(Evaluation.Role.CORRECTOR, Evaluation.Role.CORRECTED), evaluations.map { it.role }.toSet())
        assertTrue(evaluations.any { it.role == Evaluation.Role.CORRECTED && it.correctorLogin == null })
    }

    @Test
    fun whateverHourItHangsOnThePatternStartsHalfAnHourAfterItAndEndsInsideTheDay() {
        for (originHour in SampleAgenda.ORIGIN_HOURS) {
            val items = SampleAgenda.items(weekStart = weekStart, originHour = originHour, zone = Zones.seoul)
            val blocks = WeekLayout(items, weekStart, Zones.seoul).days.flatMap { it.blocks }
            assertEquals("$originHour", originHour * 60 + 30, blocks.minOf { it.yStart })
            assertEquals("$originHour", originHour * 60 + 255, blocks.maxOf { it.yEnd })
            assertTrue(originHour * 60 + 255 <= TimeRules.MINUTES_PER_DAY)
            assertTrue(blocks.all { !it.continues && !it.isContinuation })
        }
    }

    @Test
    fun theSingleStatesOfDesignMd() {
        val cases = listOf(
            SampleAgenda.Variant.EMPTY to emptySet(),
            SampleAgenda.Variant.SLOT_WINDOWS_ONLY to setOf(AgendaItem.Kind.SLOT_WINDOW),
            SampleAgenda.Variant.EVALUATIONS to setOf(AgendaItem.Kind.CLASS_OCCURRENCE, AgendaItem.Kind.EVALUATION, AgendaItem.Kind.EVENT, AgendaItem.Kind.SLOT_WINDOW),
            SampleAgenda.Variant.CONFLICTS to setOf(AgendaItem.Kind.CLASS_OCCURRENCE, AgendaItem.Kind.EVALUATION, AgendaItem.Kind.EVENT, AgendaItem.Kind.SLOT_WINDOW),
            SampleAgenda.Variant.ALL_DAY to setOf(AgendaItem.Kind.EVENT, AgendaItem.Kind.SLOT_WINDOW),
        )
        for ((variant, kinds) in cases) {
            val items = SampleAgenda.items(variant, weekStart, zone = Zones.seoul)
            assertEquals("$variant", kinds, items.map { it.kind }.toSet())
            when (variant) {
                SampleAgenda.Variant.SLOT_WINDOWS_ONLY, SampleAgenda.Variant.EVALUATIONS -> assertTrue(items.all { !it.hasConflict })
                SampleAgenda.Variant.CONFLICTS -> assertEquals(2, items.count { it.hasConflict })
                SampleAgenda.Variant.ALL_DAY -> {
                    // Friday's window sits under three all-day events, which never conflict (data-model.md §6).
                    assertEquals(listOf(0, 0), items.filter { it.kind == AgendaItem.Kind.SLOT_WINDOW }.map { it.conflicts.size }.sorted())
                    assertTrue(items.filter { it.kind == AgendaItem.Kind.EVENT }.all { !it.hasConflict })
                }
                else -> Unit
            }
        }
    }

    @Test
    fun theEarlyAndLateWeekHasAClassFrom0640AndAnEventUntil2330BothInsideTheirDay() {
        val items = SampleAgenda.items(SampleAgenda.Variant.DAY_EDGES, weekStart, zone = Zones.seoul)
        val blocks = WeekLayout(items, weekStart, Zones.seoul).days.flatMap { it.blocks }
        assertTrue("a class from 06:40", blocks.any { it.yStart == 400 && it.yEnd == 450 })
        assertTrue("an event until 23:30", blocks.any { it.yStart == 1350 && it.yEnd == 1410 })
        assertTrue(blocks.all { !it.continues && !it.isContinuation })
    }

    @Test
    fun thePastMidnightWeekCutsItsNightEventInTwoAndThePieceAfterMidnightOpensTheWholeDay() {
        val items = SampleAgenda.items(SampleAgenda.Variant.PAST_MIDNIGHT, weekStart, zone = Zones.seoul)
        val layout = WeekLayout(items, weekStart, Zones.seoul)
        assertTrue(layout.days[3].blocks.any { it.continues && it.yStart == 1380 && it.yEnd == 1440 })
        assertTrue(layout.days[4].blocks.any { it.isContinuation && it.yStart == 0 && it.yEnd == 30 })
    }

    @Test
    fun theFakeServersAnswerIsCutToTheRangeInTheServersOrderWithIdsThatDifferByWeek() {
        val from = TimeRules.weekStart(weekStart, -1, Zones.seoul)
        val to = TimeRules.weekStart(weekStart, 3, Zones.seoul)
        val now = october(7, 12)
        val agenda = SampleAgenda.agenda(from, to, now, originHour = 12, zone = Zones.seoul, lastSyncAt = now.minusSeconds(120))
        assertEquals(from, agenda.from)
        assertEquals(to, agenda.to)
        assertEquals(now, agenda.generatedAt)
        assertEquals(now.minusSeconds(120), agenda.lastSyncAt)

        val week = SampleAgenda.items(weekStart = weekStart, originHour = 12, zone = Zones.seoul)
        assertEquals(4 * week.size, agenda.items.size)
        val starts = agenda.items.map { it.startsAt }
        assertEquals(starts.sorted(), starts)
        assertEquals(agenda.items.size, agenda.items.map { it.key }.toSet().size)

        // Tuesday afternoon to Wednesday afternoon: only what touches those 24 hours.
        val day = SampleAgenda.agenda(october(6, 13), october(7, 13), now, originHour = 12, zone = Zones.seoul, lastSyncAt = null)
        assertNull("an account without a sync", day.lastSyncAt)
        assertEquals(listOf("Dentist", "Open slot", "Open slot"), titles(day.items))
        assertTrue(SampleAgenda.agenda(to, to, now, originHour = 12, zone = Zones.seoul, lastSyncAt = null).items.isEmpty())
    }

    @Test
    fun aWeekInAZoneWithSummerTimeKeepsItsWallClockTimes() {
        val weekStart = october(19, zone = Zones.paris)
        val items = SampleAgenda.items(weekStart = weekStart, originHour = 9, zone = Zones.paris)
        val layout = WeekLayout(items, weekStart, Zones.paris)
        assertEquals(570, layout.days[0].blocks.first().yStart)
        assertEquals("Saturday, the day before the clocks go back", 570, layout.days[5].blocks.first().yStart)
    }

    @Test
    fun wheneverTheAppIsStartedUpcomingHasAnOpenSlotAndThePhilosophersEvaluation() {
        val cases = listOf(5 to 0, 5 to 9, 6 to 14, 7 to 23, 8 to 17, 9 to 12, 10 to 3, 11 to 21, 11 to 23)
        for ((day, hour) in cases) {
            val now = october(day, hour, if (hour == 23 || hour == 21 || hour == 14) 30 else 0)
            val weekStarts = AgendaStore.defaultWeekStarts(now, Zones.seoul)
            val agenda = SampleAgenda.agenda(
                weekStarts.first(), TimeRules.weekRange(weekStarts.last(), Zones.seoul).end, now,
                originHour = SampleAgenda.originHour(now, Zones.seoul), zone = Zones.seoul, lastSyncAt = null,
            )
            val sections = UpcomingSections.make(agenda.items, now, Zones.seoul)
            val titles = sections.flatMap { it.items }.map { it.displayTitle(strings) }
            assertTrue("$day $hour: $titles", titles.contains("Open slot"))
            assertTrue("$day $hour: $titles", titles.contains("Philosophers"))
        }
    }

    // ---------------------------------------------------------------- The fake server

    @Test
    fun theEvaluationsNameWhoeverTheAgendaBelongsTo() {
        fun logins(login: String): Set<String> =
            SampleAgenda.items(weekStart = weekStart, zone = Zones.seoul, login = login).filterIsInstance<Evaluation>()
                .flatMap { it.correctedLogins + listOfNotNull(it.correctorLogin) }.toSet()
        assertEquals(setOf("demo", "student2", "student3"), logins(SampleAgenda.DEMO_LOGIN))
        assertEquals(setOf("student1", "student2", "student3"), logins(SampleAgenda.STUDENT_LOGIN))
    }

    @Test
    fun theLaunchExtrasChooseHowTheFakeServerStarts() {
        assertEquals(UiTestOptions(), UiTestOptions.parse(signedIn = false, scenario = null, pushPrompt = false, openPush = null))
        assertTrue(UiTestOptions.parse(signedIn = true, scenario = null, pushPrompt = false, openPush = null).startsSignedIn)
        assertEquals(
            UiTestOptions(startsSignedIn = true, scenario = UiTestOptions.Scenario.PAUSED),
            UiTestOptions.parse(signedIn = true, scenario = "paused", pushPrompt = false, openPush = null),
        )
        assertEquals(UiTestOptions.Scenario.TIME_ZONE, UiTestOptions.parse(false, "timezone", false, null).scenario)
        assertEquals(UiTestOptions.Scenario.OFFLINE, UiTestOptions.parse(false, "offline", false, null).scenario)
        assertNull(UiTestOptions.parse(false, "nonsense", false, null).scenario)
        assertNull(UiTestOptions.parse(false, null, false, null).scenario)
        val push = UiTestOptions.parse(signedIn = true, scenario = null, pushPrompt = true, openPush = "slot_reminder")
        assertTrue(push.startsSignedIn && push.showsPushPrompt && push.openPush == "slot_reminder")
        assertNull(UiTestOptions.parse(false, null, false, "").openPush)
    }

    @Test
    fun theFakeServerAnswersGetAgendaForTheRangeItIsAskedForAndRejectsARangeWithoutOne() = runTest {
        val server = FakeServerInterceptor(now = october(6, 14, 30), zone = Zones.seoul)
        assertEquals("the hour after 14:30", 15, server.originHour)
        val api = fakeServerApi(server, FakeServerInterceptor.SESSION_TOKEN)

        val to = TimeRules.weekStart(weekStart, 1, Zones.seoul)
        val agenda = apiCall { api.getAgenda(weekStart, to) }.getOrThrow()
        assertEquals(weekStart, agenda.from)
        assertEquals(to, agenda.to)
        val expected = SampleAgenda.items(weekStart = weekStart, originHour = 15, zone = Zones.seoul, login = SampleAgenda.STUDENT_LOGIN)
        assertEquals(expected, agenda.items)
        val lastSyncAt = checkNotNull(agenda.lastSyncAt)
        assertTrue("synced two minutes ago", Math.abs(Instant.now().epochSecond - lastSyncAt.epochSecond - FakeServerInterceptor.LAST_SYNC_AGE_SECONDS) < 5)

        val reversed = apiCall { api.getAgenda(to, weekStart) }
        assertTrue("a reversed range was not rejected", reversed is ApiResult.Failure && reversed.failure is ApiFailure.Validation)
    }

    @Test
    fun theReviewerLoginGivesTheDemoAccountInTheDevicesZoneNoSyncNoSyncTime() = runTest {
        val server = FakeServerInterceptor(now = october(6, 14, 30), zone = Zones.paris)
        val session = apiCall { fakeServerApi(server, null).demoLogin(LoginCodeBody("anything")) }.getOrThrow()
        assertEquals(FakeServerInterceptor.DEMO_SESSION_TOKEN, session.sessionToken)
        assertEquals(FakeServerInterceptor.SESSION_EXPIRY, session.expiresAt)

        val api = fakeServerApi(server, session.sessionToken)
        val user = apiCall { api.getMe() }.getOrThrow()
        assertEquals(session.user, user)
        assertEquals("demo", user.login)
        assertTrue(user.isDemo)
        assertEquals("Europe/Paris", user.timeZoneId)
        assertEquals(ApiResult.Failure(ApiFailure.NotFound), apiCall { api.getSyncStatus() })

        val to = TimeRules.weekStart(weekStart, 1, Zones.paris)
        val agenda = apiCall { api.getAgenda(weekStart, to) }.getOrThrow()
        assertNull(agenda.lastSyncAt)
        assertTrue(agenda.items.isNotEmpty())
    }

    @Test
    fun a42LoginGivesARegularStudentWhoseSyncRanTwoMinutesAgo() = runTest {
        val server = FakeServerInterceptor(now = october(6, 14, 30), zone = Zones.paris)
        val session = apiCall { fakeServerApi(server, null).exchangeLoginCode(LoginCodeBody("anything")) }.getOrThrow()
        assertEquals(FakeServerInterceptor.SESSION_TOKEN, session.sessionToken)

        val api = fakeServerApi(server, session.sessionToken)
        val user = apiCall { api.getMe() }.getOrThrow()
        assertEquals(session.user, user)
        assertEquals("student1", user.login)
        assertFalse(user.isDemo)
        assertEquals("Europe/Paris", user.timeZoneId)

        val status = apiCall { api.getSyncStatus() }.getOrThrow()
        assertNull(status.pausedReason)
        assertFalse(status.requested)
        val requested = apiCall { api.requestSync() }.getOrThrow()
        assertFalse("the server ran one within the last minute", requested.requested)
    }

    private fun TestScope.makeUiTesting(options: UiTestOptions = UiTestOptions(), zone: ZoneId = ZoneId.systemDefault()) =
        UiTestMode.makeUiTesting(File(folder.root, "cache"), options, scope = backgroundScope, zone = { zone })

    @Test
    fun uiTestSignedInStartsWithTheSessionAndTheProfileAnEarlier42LoginWouldHaveLeft() = runTest {
        val signedOut = makeUiTesting()
        assertEquals(SessionState.SignedOut(null), signedOut.dependencies.session.state.value)

        val made = makeUiTesting(UiTestOptions(startsSignedIn = true))
        val stores = made.dependencies
        val user = stores.session.state.value.signedInUser
        assertEquals("student1", user?.login)
        assertEquals(false, user?.isDemo)
        assertEquals(ZoneId.systemDefault().id, user?.timeZoneId)

        // The restored session works against the fake server: the profile refreshes and the agenda loads.
        stores.session.refresh()
        assertEquals(user, stores.session.state.value.signedInUser)
        stores.agenda.refresh(checkNotNull(user), AgendaStore.Trigger.LAUNCH)
        val agenda = stores.agenda.state.value
        assertEquals(4, agenda.weeks.size)
        assertNull(agenda.timeZoneMismatch)
        assertEquals(RefreshOutcome.Requested(false), agenda.lastRefresh)
        assertNotNull(agenda.syncState.lastSyncAt)
        assertTrue(agenda.allItems.any { it.displayTitle(strings) == "Philosophers" })
    }

    // ---------------------------------------------------------------- Scenarios

    @Test
    fun thePausedScenarioRefusesASyncRequestAndSaysWhyBeforeAndAfterSigningInAgain() = runTest {
        val stores = makeUiTesting(UiTestOptions(startsSignedIn = true, scenario = UiTestOptions.Scenario.PAUSED)).dependencies
        val user = checkNotNull(stores.session.state.value.signedInUser)
        stores.agenda.refresh(user, AgendaStore.Trigger.LAUNCH)
        assertEquals(RefreshOutcome.Failed(ApiFailure.SyncPaused), stores.agenda.state.value.lastRefresh)
        assertEquals(4, stores.agenda.state.value.weeks.size)
        val paused = stores.agenda.state.value.syncState as SyncState.Paused
        assertTrue("nothing was synced for days", Instant.now().epochSecond - checkNotNull(paused.lastSyncAt).epochSecond > 86_400)

        stores.agenda.refresh(user, AgendaStore.Trigger.RELOGIN)
        assertTrue(stores.agenda.state.value.syncState is SyncState.Paused)
    }

    @Test
    fun theTimeZoneScenarioPutsTheAccountInAZoneAtAnotherOffsetUntilUpdateMeMovesIt() = runTest {
        val stores = makeUiTesting(UiTestOptions(startsSignedIn = true, scenario = UiTestOptions.Scenario.TIME_ZONE), zone = Zones.seoul).dependencies
        val user = checkNotNull(stores.session.state.value.signedInUser)
        val server = ZoneId.of(user.timeZoneId)
        assertNotEquals(server.rules.getOffset(Instant.now()), Zones.seoul.rules.getOffset(Instant.now()))
        stores.agenda.refresh(user, AgendaStore.Trigger.LAUNCH)
        assertEquals(TimeZoneMismatch(Zones.seoul, server), stores.agenda.state.value.timeZoneMismatch)

        assertEquals(ApiResult.Failure(ApiFailure.Validation(emptyMap())), stores.session.updateTimeZone("Mars/Olympus_Mons"))
        assertEquals(user, stores.session.state.value.signedInUser)

        val moved = stores.session.updateTimeZone(Zones.seoul.id).getOrThrow()
        assertEquals(Zones.seoul.id, moved.timeZoneId)
        stores.agenda.reloadAfterServerZoneChange(moved)
        assertNull(stores.agenda.state.value.timeZoneMismatch)
        assertEquals(4, stores.agenda.state.value.weeks.size)
        stores.session.refresh()
        assertEquals("the server remembers the zone it was given", moved, stores.session.state.value.signedInUser)
    }

    @Test
    fun theOfflineScenarioAnswersOneAgendaAndThenNothing() = runTest {
        val stores = makeUiTesting(UiTestOptions(startsSignedIn = true, scenario = UiTestOptions.Scenario.OFFLINE)).dependencies
        val user = checkNotNull(stores.session.state.value.signedInUser)
        stores.agenda.refresh(user, AgendaStore.Trigger.LAUNCH)
        assertEquals(4, stores.agenda.state.value.weeks.size)
        val lastSyncAt = checkNotNull(stores.agenda.state.value.syncState.lastSyncAt)
        assertEquals(SyncState.Synced(lastSyncAt), stores.agenda.state.value.syncState)

        stores.agenda.refresh(user, AgendaStore.Trigger.PULL_TO_REFRESH)
        assertEquals(SyncState.Offline(lastSyncAt), stores.agenda.state.value.syncState)
        assertEquals(RefreshOutcome.Failed(ApiFailure.Network), stores.agenda.state.value.lastRefresh)
        assertEquals("what was loaded stays on screen", 4, stores.agenda.state.value.weeks.size)
        stores.session.refresh()
        assertEquals("a profile that cannot be refreshed keeps the session", user, stores.session.state.value.signedInUser)
    }

    @Test
    fun theWholeStackLogsInAsTheReviewerAndOutAgainOverTheFakeServer() = runTest {
        val stores = makeUiTesting().dependencies
        stores.session.logInDemo("review-code")
        val user = checkNotNull(stores.session.state.value.signedInUser)
        assertTrue(user.isDemo)
        stores.agenda.refresh(user, AgendaStore.Trigger.LAUNCH)
        assertEquals(RefreshOutcome.NotRequested, stores.agenda.state.value.lastRefresh)
        assertTrue(stores.agenda.state.value.allItems.filterIsInstance<ClassOccurrence>().isNotEmpty())
        assertTrue(stores.agenda.state.value.allItems.filterIsInstance<PersonalEvent>().isNotEmpty())
        assertTrue(stores.agenda.state.value.allItems.filterIsInstance<SlotWindow>().isNotEmpty())
        stores.session.logOut()
        assertEquals(SessionState.SignedOut(null), stores.session.state.value)
    }
}
