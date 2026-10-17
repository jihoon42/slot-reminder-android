@file:OptIn(ExperimentalCoroutinesApi::class)

package com.slotremind.app.services

import com.slotremind.app.model.ApiFailure
import com.slotremind.app.model.RefreshOutcome
import com.slotremind.app.model.ServerLocale
import com.slotremind.app.model.SyncState
import com.slotremind.app.model.TimeRules
import com.slotremind.app.model.TimeZoneMismatch
import com.slotremind.app.model.User
import com.slotremind.app.model.WidgetSnapshot
import com.slotremind.app.support.ScriptedServer
import com.slotremind.app.support.Users
import com.slotremind.app.support.Zones
import com.slotremind.app.support.json
import com.slotremind.app.support.networkFailure
import java.io.File
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * iOS `AgendaStoreTests`: the refresh flow of docs/app-ios.md §5.2 and §6 against a scripted server and a
 * temporary cache folder. A sync the server moves forward (`sync-requested`) is waited for with status reads; one it
 * ran a moment ago (`sync-not-requested`) is not, so most tests use that one. The waits are virtual time: what iOS
 * records as `slept` is read off the test clock here.
 * "Now" is Wednesday 2026-10-07 12:00 KST; the four weeks around it start on 09-28, 10-05, 10-12 and 10-19.
 */
class AgendaStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    inner class Harness(
        val scope: TestScope,
        responses: List<ScriptedServer.Scripted>,
        root: File = File(folder.root, UUID.randomUUID().toString()),
        zone: ZoneId = Zones.seoul,
        widget: WidgetSnapshotStore? = null,
    ) {
        val server = ScriptedServer(responses)
        val cache = AgendaCache(root)
        var now: Instant = fixedNow
        var unauthorizedCalls = 0
        val api = ScriptedServer.api(server, { "fixture-session-token" }, { unauthorizedCalls += 1 })
        val store = AgendaStore(api, cache, now = { now }, zone = { zone }, widget = widget)

        val state: AgendaStore.State
            get() = store.state.value

        /** How many two-second waits the store took (iOS `slept`). */
        val sleeps: Int
            get() = (scope.testScheduler.currentTime / AgendaStore.SYNC_POLL_INTERVAL_MILLIS).toInt()
    }

    private fun TestScope.harness(
        vararg responses: ScriptedServer.Scripted,
        root: File? = null,
        zone: ZoneId = Zones.seoul,
        widget: WidgetSnapshotStore? = null,
    ) = if (root == null) {
        Harness(this, responses.toList(), zone = zone, widget = widget)
    } else {
        Harness(this, responses.toList(), root, zone, widget)
    }

    // ---------------------------------------------------------------- Loading

    @Test
    fun aRefreshRequestsASyncWaitsForItToFinishLoadsFourWeeksInOneCallAndSplitsThem() = runTest {
        val harness = harness(json(202, "sync-requested"), json(200, "sync-completed"), json(200, "agenda"))
        harness.store.refresh(user, AgendaStore.Trigger.FOREGROUND)

        assertEquals(listOf("POST /v1/me/sync", "GET /v1/me/sync", "GET /v1/me/agenda"), harness.server.paths)
        assertEquals("Bearer fixture-session-token", harness.server.recorded.first().authorization)
        assertEquals(mapOf("from" to "2026-09-27T15:00:00Z", "to" to "2026-10-25T15:00:00Z"), harness.server.query(2))

        val state = harness.state
        assertEquals(mondays, state.weeks.keys.sorted())
        assertEquals("the week-boundary event is in two weeks", 15, state.weeks.values.sumOf { it.items.size })
        assertEquals(listOf("evaluation:9004"), state.weeks.getValue(mondays[0]).items.map { it.key })
        assertEquals(11, state.weeks.getValue(mondays[1]).items.size)
        assertEquals(listOf("event:204", "slot_window:1792213200"), state.weeks.getValue(mondays[2]).items.map { it.key })
        assertEquals(listOf("slot_window:1792630800"), state.weeks.getValue(mondays[3]).items.map { it.key })
        assertEquals(mondays[1], state.weeks.getValue(mondays[1]).from)
        assertEquals(mondays[2], state.weeks.getValue(mondays[1]).to)
        assertEquals(14, state.allItems.size)

        assertEquals(RefreshOutcome.Requested(true), state.lastRefresh)
        assertEquals("one status read, two seconds after the request", 1, harness.sleeps)
        assertEquals(SyncState.Synced(fixtureLastSync), state.syncState)
        assertNull(state.timeZoneMismatch)
        assertFalse(state.isLoading)
        assertEquals(Zones.seoul, state.zone)
    }

    @Test
    fun whenTheServerRanASyncAMomentAgoThereIsNothingToWaitFor() = runTest {
        val harness = harness(json(202, "sync-not-requested"), json(200, "agenda"))
        harness.store.refresh(user, AgendaStore.Trigger.PULL_TO_REFRESH)
        assertEquals(RefreshOutcome.Requested(false), harness.state.lastRefresh)
        assertEquals(0, harness.sleeps)
        assertEquals(4, harness.state.weeks.size)
    }

    @Test
    fun whileARequestedSyncRunsTheStatusIsReadEveryTwoSecondsUntilLastSuccessAtMovesOn() = runTest {
        val harness = harness(
            json(202, "sync-requested"), json(200, "sync-not-requested"), json(200, "sync-completed"), json(200, "agenda"),
        )
        harness.store.refresh(user, AgendaStore.Trigger.PULL_TO_REFRESH)
        assertEquals(listOf("POST /v1/me/sync", "GET /v1/me/sync", "GET /v1/me/sync", "GET /v1/me/agenda"), harness.server.paths)
        assertEquals(2, harness.sleeps)
        assertEquals(RefreshOutcome.Requested(true), harness.state.lastRefresh)
        assertEquals("the agenda's own time", SyncState.Synced(fixtureLastSync), harness.state.syncState)
        assertEquals(4, harness.state.weeks.size)
        assertFalse(harness.state.isLoading)
    }

    @Test
    fun aFirstSyncWithNoLastSuccessAtBeforeItIsFinishedByTheFirstStatusThatHasOne() = runTest {
        val harness = harness(json(202, "sync-requested-first"), json(200, "sync-completed"), json(200, "agenda"))
        harness.store.refresh(user, AgendaStore.Trigger.LAUNCH)
        assertEquals(listOf("POST /v1/me/sync", "GET /v1/me/sync", "GET /v1/me/agenda"), harness.server.paths)
        assertEquals(SyncState.Synced(fixtureLastSync), harness.state.syncState)
    }

    @Test
    fun afterTenReadsWithoutAChangeTheAgendaIsReadAnywayAndTheStatusLineKeepsTheServersTime() = runTest {
        val harness = harness(
            json(202, "sync-requested"),
            *Array(10) { json(200, "sync-not-requested") },
            json(200, "agenda"),
        )
        harness.store.refresh(user, AgendaStore.Trigger.PULL_TO_REFRESH)
        val paths = harness.server.paths
        assertEquals(12, paths.size)
        assertEquals("GET /v1/me/agenda", paths.last())
        assertTrue(paths.drop(1).dropLast(1).all { it == "GET /v1/me/sync" })
        assertEquals(10, harness.sleeps)
        assertEquals(RefreshOutcome.Requested(true), harness.state.lastRefresh)
        assertEquals(SyncState.Synced(fixtureLastSync), harness.state.syncState)
        assertEquals(4, harness.state.weeks.size)
    }

    @Test
    fun aStatusThatSaysTheSyncIsPausedEndsTheWaitAtOnceTheBannerThenTheAgenda() = runTest {
        val harness = harness(
            json(202, "sync-requested"), json(200, "sync-not-requested"), json(200, "sync-paused"), json(200, "agenda"),
        )
        harness.store.refresh(user, AgendaStore.Trigger.FOREGROUND)
        assertEquals(listOf("POST /v1/me/sync", "GET /v1/me/sync", "GET /v1/me/sync", "GET /v1/me/agenda"), harness.server.paths)
        assertEquals("no third read", 2, harness.sleeps)
        assertEquals(SyncState.Paused(fixtureLastSync), harness.state.syncState)
        assertEquals(RefreshOutcome.Requested(true), harness.state.lastRefresh)
        assertEquals(4, harness.state.weeks.size)
    }

    @Test
    fun aStatusThatCannotBeReadEndsTheWaitTooTheAgendaCallSaysWhatTheServerIsUpTo() = runTest {
        val harness = harness(json(202, "sync-requested"), networkFailure, json(200, "agenda"))
        harness.store.refresh(user, AgendaStore.Trigger.PULL_TO_REFRESH)
        assertEquals(listOf("POST /v1/me/sync", "GET /v1/me/sync", "GET /v1/me/agenda"), harness.server.paths)
        assertEquals(1, harness.sleeps)
        assertEquals(SyncState.Synced(fixtureLastSync), harness.state.syncState)
        assertEquals(4, harness.state.weeks.size)
    }

    @Test
    fun aDemoAccountLoadsTheAgendaWithoutTouchingTheSync() = runTest {
        val harness = harness(json(200, "agenda-empty"))
        harness.store.refresh(Users.demo, AgendaStore.Trigger.LAUNCH)
        assertEquals(listOf("GET /v1/me/agenda"), harness.server.paths)
        assertEquals(RefreshOutcome.NotRequested, harness.state.lastRefresh)
        assertEquals(SyncState.Synced(null), harness.state.syncState)
        assertEquals(4, harness.state.weeks.size)
        assertTrue(harness.state.allItems.isEmpty())
    }

    @Test
    fun aSecondRefreshWithinAMinuteReadsTheStatusInsteadOfRequestingAgainAPullAlwaysRequests() = runTest {
        val harness = harness(
            json(202, "sync-not-requested"), json(200, "agenda"),
            json(200, "sync-not-requested"), json(200, "agenda"),
            json(202, "sync-requested"), json(200, "sync-completed"), json(200, "agenda"),
            json(202, "sync-not-requested"), json(200, "agenda"),
        )
        harness.store.refresh(user, AgendaStore.Trigger.LAUNCH)
        assertEquals(RefreshOutcome.Requested(false), harness.state.lastRefresh)
        harness.now = harness.now.plusSeconds(30)
        harness.store.refresh(user, AgendaStore.Trigger.FOREGROUND)
        assertEquals(RefreshOutcome.NotRequested, harness.state.lastRefresh)
        harness.store.refresh(user, AgendaStore.Trigger.PULL_TO_REFRESH)
        assertEquals(RefreshOutcome.Requested(true), harness.state.lastRefresh)
        harness.now = harness.now.plusSeconds(61)
        harness.store.refresh(user, AgendaStore.Trigger.FOREGROUND)
        assertEquals(RefreshOutcome.Requested(false), harness.state.lastRefresh)
        assertEquals(
            listOf(
                "POST /v1/me/sync", "GET /v1/me/agenda", "GET /v1/me/sync", "GET /v1/me/agenda",
                "POST /v1/me/sync", "GET /v1/me/sync", "GET /v1/me/agenda", "POST /v1/me/sync", "GET /v1/me/agenda",
            ),
            harness.server.paths,
        )
    }

    // ---------------------------------------------------------------- Paused, offline, cache

    @Test
    fun a409FromRequestSyncMarksTheSyncPausedTheAgendaStillLoads() = runTest {
        val harness = harness(json(409, "error-sync-paused"), json(200, "agenda"))
        harness.store.refresh(user, AgendaStore.Trigger.FOREGROUND)
        assertEquals(RefreshOutcome.Failed(ApiFailure.SyncPaused), harness.state.lastRefresh)
        assertEquals(SyncState.Paused(fixtureLastSync), harness.state.syncState)
        assertEquals(4, harness.state.weeks.size)
        assertEquals(0, harness.sleeps)
    }

    @Test
    fun getSyncStatusReportingTokenInvalidPausesTooAndALaterSuccessfulRequestClearsIt() = runTest {
        val harness = harness(
            json(202, "sync-not-requested"), json(200, "agenda"),
            json(200, "sync-paused"), json(200, "agenda"),
            json(202, "sync-not-requested"), json(200, "agenda"),
        )
        harness.store.refresh(user, AgendaStore.Trigger.LAUNCH)
        harness.store.refresh(user, AgendaStore.Trigger.FOREGROUND)
        assertEquals(SyncState.Paused(fixtureLastSync), harness.state.syncState)
        harness.store.refresh(user, AgendaStore.Trigger.PULL_TO_REFRESH)
        assertEquals(SyncState.Synced(fixtureLastSync), harness.state.syncState)
    }

    @Test
    fun aNetworkFailureKeepsTheLoadedWeeksAndReportsOfflineWithTheLastSyncTime() = runTest {
        val harness = harness(json(202, "sync-not-requested"), json(200, "agenda"), networkFailure, networkFailure)
        harness.store.refresh(user, AgendaStore.Trigger.LAUNCH)
        harness.store.refresh(user, AgendaStore.Trigger.PULL_TO_REFRESH)
        assertEquals(4, harness.state.weeks.size)
        assertEquals(14, harness.state.allItems.size)
        assertEquals(SyncState.Offline(fixtureLastSync), harness.state.syncState)
        assertEquals(RefreshOutcome.Failed(ApiFailure.Network), harness.state.lastRefresh)
        assertFalse(harness.state.isLoading)
    }

    @Test
    fun aColdStartShowsTheCachedWeeksEvenWhenTheServerIsUnreachable() = runTest {
        val root = File(folder.root, "shared")
        val first = harness(json(202, "sync-not-requested"), json(200, "agenda"), root = root)
        first.store.refresh(user, AgendaStore.Trigger.LAUNCH)

        val second = harness(networkFailure, networkFailure, root = root)
        second.store.refresh(user, AgendaStore.Trigger.LAUNCH)
        assertEquals(mondays, second.state.weeks.keys.sorted())
        assertEquals(14, second.state.allItems.size)
        assertEquals(SyncState.Offline(fixtureLastSync), second.state.syncState)

        val third = harness(root = root)
        third.store.refresh(Users.demo, AgendaStore.Trigger.LAUNCH)
        assertTrue("the cache is per user and the demo user has no files", third.state.weeks.isEmpty())
    }

    @Test
    fun theAgendaIsCachedPerWeekAndReadBackAsTheSameInstants() = runTest {
        val harness = harness(json(202, "sync-not-requested"), json(200, "agenda"))
        harness.store.refresh(user, AgendaStore.Trigger.LAUNCH)
        val cached = checkNotNull(harness.cache.load(user.id, mondays[1], Zones.seoul))
        assertEquals(harness.state.weeks[mondays[1]], cached)
    }

    // ---------------------------------------------------------------- Zones, session, reset

    @Test
    fun aRefreshNotesWhenTheServerSchedulesInAnotherZoneThanTheDevices() = runTest {
        val harness = harness(json(200, "agenda-empty"))
        val parisUser = Users.demo.copy(timeZoneId = "Europe/Paris", locale = ServerLocale.FR)
        harness.store.refresh(parisUser, AgendaStore.Trigger.LAUNCH)
        assertEquals(TimeZoneMismatch(device = Zones.seoul, server = Zones.paris), harness.state.timeZoneMismatch)
    }

    @Test
    fun theZonesDifferWhenTheirNamesDoAndTheirClocksDoAtThatMoment() {
        val cases = listOf(
            listOf("Asia/Seoul", "Asia/Seoul", "10", "false"),
            listOf("Asia/Seoul", "Asia/Tokyo", "10", "false"), // another name, the same clock all year
            listOf("Asia/Seoul", "Europe/Paris", "10", "true"),
            listOf("Asia/Seoul", "Europe/Paris", "1", "true"),
            listOf("America/Phoenix", "America/Denver", "7", "true"), // Denver is on summer time, Phoenix never is
            listOf("America/Phoenix", "America/Denver", "1", "false"),
            listOf("Europe/Paris", "Europe/Berlin", "7", "false"),
            listOf("Asia/Seoul", "Not/AZone", "10", "false"), // a zone this device does not know is left alone
        )
        for ((device, server, month, expected) in cases) {
            val deviceZone = ZoneId.of(device)
            val now = LocalDateTime.of(2026, month.toInt(), 15, 12, 0).toInstant(ZoneOffset.UTC)
            val mismatch = AgendaStore.mismatch(deviceZone, server, now)
            assertEquals("$device vs $server in month $month", expected.toBoolean(), mismatch != null)
            if (mismatch != null) {
                assertEquals(deviceZone, mismatch.device)
                assertEquals(server, mismatch.server.id)
            }
        }
    }

    @Test
    fun a401IsLeftToTheInterceptorTheStoreChangesNothing() = runTest {
        val harness = harness(json(401, "error-unauthorized"))
        harness.store.refresh(user, AgendaStore.Trigger.FOREGROUND)
        assertEquals(1, harness.unauthorizedCalls)
        assertEquals(listOf("POST /v1/me/sync"), harness.server.paths)
        assertNull(harness.state.lastRefresh)
        assertEquals(SyncState.Unknown, harness.state.syncState)
        assertTrue(harness.state.weeks.isEmpty())
        assertFalse(harness.state.isLoading)
    }

    @Test
    fun theWidgetSnapshotIsWrittenAfterTheCacheAndAfterTheServerAndRemovedByAReset() = runTest {
        var drawn = 0
        val widget = WidgetSnapshotStore(File(folder.root, "widget-${UUID.randomUUID()}"), refreshWidget = { drawn += 1 })
        val harness = harness(json(202, "sync-not-requested"), json(200, "agenda"), widget = widget)
        harness.store.refresh(user, AgendaStore.Trigger.LAUNCH)
        assertEquals(WidgetSnapshot.of(harness.state.allItems, fixedNow), widget.read())
        assertEquals("one write: nothing was cached yet", 1, drawn)

        // A new store over the same cache: the restored weeks reach the widget before the server answers, then the answer.
        val again = harness(json(202, "sync-not-requested"), json(200, "agenda"), root = harness.cache.root, widget = widget)
        again.store.refresh(user, AgendaStore.Trigger.FOREGROUND)
        assertEquals(3, drawn)
        assertEquals(WidgetSnapshot.of(again.state.allItems, fixedNow), widget.read())

        again.store.reset()
        assertNull(widget.read())
        assertEquals(4, drawn)
        again.store.reset()
        assertEquals("nothing to remove, nothing to draw", 4, drawn)
    }

    @Test
    fun resetForgetsTheWeeksAndDeletesTheUsersFiles() = runTest {
        val harness = harness(json(202, "sync-not-requested"), json(200, "agenda"))
        harness.store.refresh(user, AgendaStore.Trigger.LAUNCH)
        assertTrue(harness.cache.userFolder(user.id).isDirectory)
        harness.store.reset()
        assertTrue(harness.state.weeks.isEmpty())
        assertEquals(SyncState.Unknown, harness.state.syncState)
        assertNull(harness.state.lastRefresh)
        assertNull(harness.state.timeZoneMismatch)
        assertFalse(harness.cache.userFolder(user.id).exists())
    }

    @Test
    fun anotherWeekCanBeLoadedOnItsOwn() = runTest {
        val harness = harness(
            json(202, "sync-not-requested"), json(200, "agenda"),
            json(200, "sync-not-requested"), json(200, "agenda-empty"),
        )
        harness.store.refresh(user, AgendaStore.Trigger.LAUNCH)
        harness.store.load(listOf(rangeEnd), user, AgendaStore.Trigger.FOREGROUND)
        assertEquals(5, harness.state.weeks.size)
        assertEquals(mapOf("from" to "2026-10-25T15:00:00Z", "to" to "2026-11-01T15:00:00Z"), harness.server.query(3))
        assertTrue(harness.state.weeks.getValue(rangeEnd).items.isEmpty())
    }

    @Test
    fun movingToAnotherWeekReadsOnlyThatWeeksAgendaAndLeavesTheSyncAlone() = runTest {
        val harness = harness(json(202, "sync-not-requested"), json(200, "agenda"), json(200, "agenda-empty"))
        harness.store.refresh(user, AgendaStore.Trigger.LAUNCH)
        harness.now = harness.now.plusSeconds(300)
        harness.store.load(listOf(rangeEnd), user, AgendaStore.Trigger.NAVIGATION)

        assertEquals(listOf("POST /v1/me/sync", "GET /v1/me/agenda", "GET /v1/me/agenda"), harness.server.paths)
        assertEquals(mapOf("from" to "2026-10-25T15:00:00Z", "to" to "2026-11-01T15:00:00Z"), harness.server.query(2))
        assertEquals(5, harness.state.weeks.size)
        assertTrue(harness.state.weeks.getValue(rangeEnd).items.isEmpty())
        assertEquals("still what the last sync request did", RefreshOutcome.Requested(false), harness.state.lastRefresh)
        assertEquals("nothing to wait for", 0, harness.sleeps)
        assertFalse(harness.state.isLoading)
    }

    @Test
    fun theFirstLoadIsOverOnceARefreshHasEndedWithOrWithoutAnAgendaAndStartsOverOnReset() = runTest {
        val harness = harness(networkFailure, networkFailure)
        assertFalse("nothing has been asked for yet", harness.state.isFirstLoadOver)
        harness.store.refresh(user, AgendaStore.Trigger.LAUNCH)
        assertTrue("the attempt ended empty-handed: the status line says offline", harness.state.isFirstLoadOver)
        assertTrue(harness.state.weeks.isEmpty())
        assertEquals(RefreshOutcome.Failed(ApiFailure.Network), harness.state.lastRefresh)
        harness.store.reset()
        assertFalse("signed out: the next user's first load is ahead", harness.state.isFirstLoadOver)
    }

    @Test
    fun aNotificationAboutTheAgendaInTheForegroundReadsTheFourWeeksAgainAndLeavesTheSyncAlone() = runTest {
        val harness = harness(json(202, "sync-not-requested"), json(200, "agenda"), json(200, "agenda"))
        harness.store.refresh(user, AgendaStore.Trigger.LAUNCH)
        harness.store.refresh(user, AgendaStore.Trigger.PUSH)
        assertEquals(listOf("POST /v1/me/sync", "GET /v1/me/agenda", "GET /v1/me/agenda"), harness.server.paths)
        assertEquals(4, harness.state.weeks.size)
        assertEquals("still what the last sync request did", RefreshOutcome.Requested(false), harness.state.lastRefresh)
        assertFalse(AgendaStore.Trigger.PUSH.discardsCache)
    }

    @Test
    fun aWeekThatCannotBeLoadedWhileMovingIsReportedAsOfflineTheOthersStay() = runTest {
        val harness = harness(json(202, "sync-not-requested"), json(200, "agenda"), networkFailure)
        harness.store.refresh(user, AgendaStore.Trigger.LAUNCH)
        harness.store.load(listOf(rangeEnd), user, AgendaStore.Trigger.NAVIGATION)
        assertEquals(4, harness.state.weeks.size)
        assertNull(harness.state.weeks[rangeEnd])
        assertEquals(SyncState.Offline(fixtureLastSync), harness.state.syncState)
    }

    // ---------------------------------------------------------------- Signing in again, the server's zone, another account

    @Test
    fun afterSigningInTo42AgainTheStatusAndTheAgendaAreReadAndNoSyncIsRequested() = runTest {
        val harness = harness(
            json(409, "error-sync-paused"), json(200, "agenda"),
            json(200, "sync-not-requested"), json(200, "agenda"),
        )
        harness.store.refresh(user, AgendaStore.Trigger.FOREGROUND)
        assertEquals(SyncState.Paused(fixtureLastSync), harness.state.syncState)

        harness.store.refresh(user, AgendaStore.Trigger.RELOGIN)
        assertEquals(
            "the server put the sync back on its schedule when it took the login",
            listOf("POST /v1/me/sync", "GET /v1/me/agenda", "GET /v1/me/sync", "GET /v1/me/agenda"),
            harness.server.paths,
        )
        assertEquals(SyncState.Synced(fixtureLastSync), harness.state.syncState)
        assertEquals(RefreshOutcome.NotRequested, harness.state.lastRefresh)
        assertEquals(0, harness.sleeps)
        assertEquals(4, harness.state.weeks.size)
    }

    @Test
    fun aSyncThatIsStillPausedAfterSigningInAgainStaysOnTheBanner() = runTest {
        val harness = harness(json(200, "sync-paused"), json(200, "agenda"))
        harness.store.refresh(user, AgendaStore.Trigger.RELOGIN)
        assertEquals(SyncState.Paused(fixtureLastSync), harness.state.syncState)
    }

    @Test
    fun whenTheServersZoneChangesEveryWeekOnHandIsReadAgainFromTheServerNotFromTheCache() = runTest {
        val harness = harness(
            json(202, "sync-not-requested"), json(200, "agenda"),
            json(200, "agenda-empty"), json(200, "agenda-empty"),
        )
        harness.store.refresh(user, AgendaStore.Trigger.LAUNCH)
        harness.store.load(listOf(rangeEnd), user, AgendaStore.Trigger.NAVIGATION)
        assertEquals(5, harness.state.weeks.size)
        assertEquals(14, harness.state.allItems.size)

        harness.store.reloadAfterServerZoneChange(user)
        assertEquals(
            "the agenda only: the sync is left alone",
            listOf("POST /v1/me/sync", "GET /v1/me/agenda", "GET /v1/me/agenda", "GET /v1/me/agenda"),
            harness.server.paths,
        )
        assertEquals("the five loaded weeks", mapOf("from" to "2026-09-27T15:00:00Z", "to" to "2026-11-01T15:00:00Z"), harness.server.query(3))
        assertEquals(5, harness.state.weeks.size)
        assertTrue("what the server answers now, not what was there", harness.state.allItems.isEmpty())
        val cached = checkNotNull(harness.cache.load(user.id, mondays[1], Zones.seoul))
        assertTrue("the cache holds the new answer", cached.items.isEmpty())
        assertEquals("still what the last sync request did", RefreshOutcome.Requested(false), harness.state.lastRefresh)
    }

    @Test
    fun whenThatReloadFailsTheWeeksStayTheStateIsOfflineAndNothingCachedBeforeTheChangeIsLeft() = runTest {
        val harness = harness(json(202, "sync-not-requested"), json(200, "agenda"), networkFailure)
        harness.store.refresh(user, AgendaStore.Trigger.LAUNCH)
        harness.store.reloadAfterServerZoneChange(user)
        assertEquals(4, harness.state.weeks.size)
        assertEquals(14, harness.state.allItems.size)
        assertEquals(SyncState.Offline(fixtureLastSync), harness.state.syncState)
        assertFalse(harness.cache.userFolder(user.id).exists())
        assertFalse(harness.state.isLoading)
    }

    @Test
    fun aTimetableOrEventChangeReadsEveryWeekOnHandAgainFromTheServerWithoutTheCacheOrTheSync() = runTest {
        val harness = harness(
            json(202, "sync-not-requested"), json(200, "agenda"),
            json(200, "agenda-empty"), json(200, "agenda-empty"),
        )
        harness.store.refresh(user, AgendaStore.Trigger.LAUNCH)
        harness.store.load(listOf(rangeEnd), user, AgendaStore.Trigger.NAVIGATION)
        assertEquals(14, harness.state.allItems.size)
        harness.now = harness.now.plusSeconds(300)

        harness.store.reloadAfterScheduleChange(user)
        assertEquals(
            "the agenda only: nothing changed on 42",
            listOf("POST /v1/me/sync", "GET /v1/me/agenda", "GET /v1/me/agenda", "GET /v1/me/agenda"),
            harness.server.paths,
        )
        assertEquals(mapOf("from" to "2026-09-27T15:00:00Z", "to" to "2026-11-01T15:00:00Z"), harness.server.query(3))
        assertEquals(5, harness.state.weeks.size)
        assertTrue("the classes the server has now, not the ones cached", harness.state.allItems.isEmpty())
        val cached = checkNotNull(harness.cache.load(user.id, mondays[1], Zones.seoul))
        assertTrue("the cache holds the new answer", cached.items.isEmpty())
        assertEquals("what the new answer says", SyncState.Synced(null), harness.state.syncState)
        assertTrue(AgendaStore.Trigger.SCHEDULE_CHANGED.discardsCache && AgendaStore.Trigger.SERVER_ZONE_CHANGED.discardsCache)
        assertFalse(AgendaStore.Trigger.NAVIGATION.discardsCache || AgendaStore.Trigger.PULL_TO_REFRESH.discardsCache)
    }

    @Test
    fun anotherAccountTakingTheSessionOverForgetsTheFirstUsersWeeksAndFilesThenLoadsItsOwn() = runTest {
        val harness = harness(
            json(202, "sync-not-requested"), json(200, "agenda"),
            json(202, "sync-not-requested"), json(200, "agenda-empty"),
        )
        harness.store.sessionUserChanged(null, user)
        assertEquals(14, harness.state.allItems.size)
        assertTrue(harness.cache.userFolder(user.id).isDirectory)

        harness.store.sessionUserChanged(user, Users.other)
        assertFalse("the switch goes through reset(): the first user's files are deleted", harness.cache.userFolder(user.id).exists())
        assertEquals(4, harness.state.weeks.size)
        assertTrue("nothing of the first user's agenda is left on screen", harness.state.allItems.isEmpty())
        assertTrue(harness.cache.userFolder(Users.other.id).isDirectory)
        assertEquals(
            "the second user's sync is asked for, whatever the first one's was a moment ago",
            listOf("POST /v1/me/sync", "GET /v1/me/agenda", "POST /v1/me/sync", "GET /v1/me/agenda"),
            harness.server.paths,
        )
        assertEquals(RefreshOutcome.Requested(false), harness.state.lastRefresh)
    }

    @Test
    fun aLoginLoadsTheAgendaTheSameUserWithANewProfileChangesNothingALogoutForgetsIt() = runTest {
        val harness = harness(json(202, "sync-not-requested"), json(200, "agenda"))
        harness.store.sessionUserChanged(null, user)
        assertEquals(4, harness.state.weeks.size)

        val moved = user.copy(displayName = "New Name", timeZoneId = "Europe/Paris", locale = ServerLocale.FR)
        harness.store.sessionUserChanged(user, moved)
        assertEquals("no request: the weeks are still this user's", 2, harness.server.recorded.size)
        assertEquals(4, harness.state.weeks.size)

        harness.store.sessionUserChanged(moved, null)
        assertTrue(harness.state.weeks.isEmpty())
        assertFalse(harness.cache.userFolder(user.id).exists())

        harness.store.sessionUserChanged(null, null)
        assertEquals(2, harness.server.recorded.size)
    }

    @Test
    fun aLoadAskedForBeforeAResetDoesNothingOnceItsTurnComes() = runTest {
        // Android: the generation is read when the load is asked for, not when it starts (app-android.md §6).
        val harness = harness(json(202, "sync-not-requested"), json(202, "sync-not-requested"), json(200, "agenda-empty"))
        harness.server.hold()
        val first = launch { harness.store.refresh(user, AgendaStore.Trigger.PULL_TO_REFRESH) }
        val queued = launch { harness.store.refresh(user, AgendaStore.Trigger.FOREGROUND) }
        runCurrent()
        harness.server.awaitRecorded(1)
        harness.store.reset()
        val other = launch { harness.store.refresh(Users.other, AgendaStore.Trigger.LAUNCH) }
        harness.server.open()
        first.join()
        queued.join()
        other.join()
        assertEquals(
            "the first user's running load stops at its answer, the queued one never starts, the second user's runs whole",
            listOf("POST /v1/me/sync", "POST /v1/me/sync", "GET /v1/me/agenda"),
            harness.server.paths,
        )
        assertTrue(harness.state.allItems.isEmpty())
        assertEquals(4, harness.state.weeks.size)
        assertFalse(harness.state.isLoading)
        assertFalse(harness.cache.userFolder(user.id).exists())
        assertNotNull(harness.cache.load(Users.other.id, mondays[1], Zones.seoul))
    }

    @Test
    fun consecutiveWeeksAreGroupedIntoRuns() {
        val m = mondays
        assertEquals(listOf(listOf(m[0], m[1], m[2], m[3])), AgendaStore.consecutiveRuns(listOf(m[2], m[0], m[1], m[3]), Zones.seoul))
        assertEquals(listOf(listOf(m[0]), listOf(m[2], m[3])), AgendaStore.consecutiveRuns(listOf(m[0], m[2], m[3]), Zones.seoul))
        assertEquals(listOf(listOf(m[1])), AgendaStore.consecutiveRuns(listOf(m[1], m[1]), Zones.seoul))
        assertTrue(AgendaStore.consecutiveRuns(emptyList(), Zones.seoul).isEmpty())
        assertEquals(mondays, AgendaStore.defaultWeekStarts(fixedNow, Zones.seoul))
        assertEquals(mondays[1], TimeRules.weekStart(fixedNow, Zones.seoul))
    }

    companion object {
        /** 2026-10-07T03:00:00Z. */
        val fixedNow: Instant = Users.fixedNow

        /** The agenda fixture's `last_sync_at`, 2026-10-07T02:55:00Z. */
        val fixtureLastSync: Instant = Instant.ofEpochSecond(1_791_341_700)

        /** Mondays 00:00 KST as instants: 09-28, 10-05, 10-12, 10-19 (and 10-26 as the end of the range). */
        val mondays: List<Instant> = listOf(1_790_521_200L, 1_791_126_000L, 1_791_730_800L, 1_792_335_600L).map(Instant::ofEpochSecond)
        val rangeEnd: Instant = Instant.ofEpochSecond(1_792_940_400)

        val user: User = Users.student
    }
}
