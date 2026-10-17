@file:OptIn(ExperimentalCoroutinesApi::class)

package com.slotremind.app.services

import com.slotremind.app.model.ApiFailure
import com.slotremind.app.model.NotificationSettings
import com.slotremind.app.model.QuietHours
import com.slotremind.app.support.ScriptedServer
import com.slotremind.app.support.Users
import com.slotremind.app.support.json
import com.slotremind.app.support.eventually
import com.slotremind.app.support.networkFailure
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * iOS `SettingsStoreTests`: the settings store (docs/app-ios.md §6) against a scripted server — the load, the saves
 * (one PUT with the whole object for the changes of half a second) and what a save that fails does to the screen.
 */
class SettingsStoreTest {
    inner class Harness(scope: TestScope, responses: List<ScriptedServer.Scripted>, saveDelayMillis: Long = 30) {
        val server = ScriptedServer(responses)
        val api = ScriptedServer.api(server, { "fixture-session-token" })
        val store = SettingsStore(api, scope.backgroundScope, saveDelayMillis)

        val state: SettingsStore.State
            get() = store.state.value

        /** Loaded, as every change test starts. */
        suspend fun loaded(): Harness {
            store.load()
            assertEquals(LoadState.Loaded, state.loadState)
            return this
        }
    }

    @Test
    fun theSettingsAreReadWithTheTokenAndConverted() = runTest {
        val harness = Harness(this, listOf(json(200, "settings")))
        assertEquals(LoadState.Idle, harness.state.loadState)
        assertNull(harness.state.settings)
        harness.store.load()
        assertEquals(LoadState.Loaded, harness.state.loadState)
        assertEquals(NotificationSettings.defaults, harness.state.settings)
        assertEquals(listOf("GET /v1/me/settings"), harness.server.paths)
        assertEquals("Bearer fixture-session-token", harness.server.recorded.first().authorization)
    }

    @Test
    fun aLoadThatFailsSaysSoAndKeepsWhatWasThere() = runTest {
        val harness = Harness(this, listOf(json(200, "settings"), networkFailure))
        harness.store.load()
        harness.store.load()
        assertEquals(LoadState.Failed(ApiFailure.Network), harness.state.loadState)
        assertEquals("the first load's settings stay", NotificationSettings.defaults, harness.state.settings)
    }

    @Test
    fun aChangeShowsAtOnceAndGoesOutAsOnePutWithTheWholeObjectTheServersAnswerIsWhatStays() = runTest {
        val harness = Harness(this, listOf(json(200, "settings"), json(200, "settings-saved"))).loaded()
        harness.store.update(SettingsStore.Section.KINDS) { it.copy(notifyEvaluationCreated = false) }
        assertEquals("shown before the server answers", false, harness.state.settings?.notifyEvaluationCreated)
        assertTrue(harness.state.isSaving)
        advanceTimeBy(200)
        eventually { !harness.state.isSaving }
        assertEquals(listOf("GET /v1/me/settings", "PUT /v1/me/settings"), harness.server.paths)
        val body = harness.server.body(1)
        assertEquals(
            "the whole object, with off things absent",
            setOf("eval_reminder_leads", "slot_reminder_leads", "notify_eval_created", "notify_eval_cancelled", "notify_conflict"),
            body.keys,
        )
        assertEquals("false", body["notify_eval_created"]!!.jsonPrimitive.content)
        assertEquals("true", body["notify_conflict"]!!.jsonPrimitive.content)
        assertEquals(listOf(1440, 60, 15), body["eval_reminder_leads"]!!.jsonArray.map { it.jsonPrimitive.content.toInt() })
        // The fixture's answer stands in for the canonical form the server stores.
        assertEquals(listOf(1440, 120, 60, 15), harness.state.settings?.evaluationLeads)
        assertEquals(480, harness.state.settings?.dailyDigestMinute)
        assertEquals(QuietHours(1380, 480), harness.state.settings?.quietHours)
        assertFalse(harness.state.isSaving)
        assertNull(harness.state.saveFailure)
    }

    @Test
    fun changesWithinTheDelayGoInOnePutLeadsAreSentDescendingAndUnique() = runTest {
        val harness = Harness(this, listOf(json(200, "settings"), json(200, "settings-saved"))).loaded()
        harness.store.update(SettingsStore.Section.EVALUATION_LEADS) { it.copy(evaluationLeads = listOf(15, 120, 1440, 60, 60)) }
        harness.store.update(SettingsStore.Section.KINDS) { it.copy(notifyEvaluationCreated = false) }
        harness.store.update(SettingsStore.Section.DAILY_DIGEST) { it.copy(dailyDigestMinute = 480) }
        assertEquals("normalized as it is shown", listOf(1440, 120, 60, 15), harness.state.settings?.evaluationLeads)
        advanceTimeBy(200)
        eventually { !harness.state.isSaving }
        assertEquals("one PUT for three changes", listOf("GET /v1/me/settings", "PUT /v1/me/settings"), harness.server.paths)
        val body = harness.server.body(1)
        assertEquals(listOf(1440, 120, 60, 15), body["eval_reminder_leads"]!!.jsonArray.map { it.jsonPrimitive.content.toInt() })
        assertEquals("false", body["notify_eval_created"]!!.jsonPrimitive.content)
        assertEquals("480", body["daily_digest_minute"]!!.jsonPrimitive.content)
    }

    @Test
    fun flushSendsWhatIsWaitingWithoutTheDelay() = runTest {
        val harness = Harness(this, listOf(json(200, "settings"), json(200, "settings-saved")), saveDelayMillis = 10_000).loaded()
        harness.store.update(SettingsStore.Section.QUIET_HOURS) { it.copy(quietHours = QuietHours.STANDARD) }
        harness.store.flush()
        assertEquals(listOf("GET /v1/me/settings", "PUT /v1/me/settings"), harness.server.paths)
        assertEquals("1380", harness.server.body(1)["quiet_hours"]!!.jsonObject["start_minute"]!!.jsonPrimitive.content)
        assertFalse(harness.state.isSaving)
        harness.store.flush()
        assertEquals("nothing waiting: nothing sent", 2, harness.server.recorded.size)
    }

    @Test
    fun a400PutsTheLastSavedValuesBackAndIsSaidUnderTheSectionItCameFrom() = runTest {
        val harness = Harness(this, listOf(json(200, "settings"), json(400, "error-settings-validation"))).loaded()
        harness.store.update(SettingsStore.Section.QUIET_HOURS) { it.copy(quietHours = QuietHours(600, 600)) }
        harness.store.flush()
        assertEquals("back to what the server has", NotificationSettings.defaults, harness.state.settings)
        assertEquals(setOf(SettingsStore.Section.QUIET_HOURS), harness.state.saveFailure?.sections)
        assertEquals(
            ApiFailure.Validation(mapOf("quiet_hours" to "start and end must differ (omit quiet_hours to turn it off)")),
            harness.state.saveFailure?.failure,
        )
        assertFalse(harness.state.isSaving)
    }

    @Test
    fun offlineTheChangeIsNotKeptEitherAndTheLineSaysOffline() = runTest {
        val harness = Harness(this, listOf(json(200, "settings"), networkFailure)).loaded()
        harness.store.update(SettingsStore.Section.KINDS) { it.copy(notifyConflict = false) }
        harness.store.update(SettingsStore.Section.SLOT_LEADS) { it.copy(slotLeads = emptyList()) }
        harness.store.flush()
        assertEquals(NotificationSettings.defaults, harness.state.settings)
        assertEquals(
            SettingsStore.SaveFailure(ApiFailure.Network, setOf(SettingsStore.Section.KINDS, SettingsStore.Section.SLOT_LEADS)),
            harness.state.saveFailure,
        )
        // The next change clears the line.
        harness.store.update(SettingsStore.Section.KINDS) { it.copy(notifyConflict = false) }
        assertNull(harness.state.saveFailure)
    }

    @Test
    fun aChangeMadeWhileASaveIsOutIsKeptAndGoesWithTheNextSave() = runTest {
        val harness = Harness(this, listOf(json(200, "settings"), json(200, "settings-saved"), json(200, "settings-saved")), saveDelayMillis = 10_000).loaded()
        harness.server.hold()
        harness.store.update(SettingsStore.Section.KINDS) { it.copy(notifyEvaluationCreated = false) }
        val saving = launch { harness.store.flush() }
        runCurrent()
        harness.server.awaitRecorded(2)
        // While the first save is out: shown at once, and a save of its own is scheduled.
        harness.store.update(SettingsStore.Section.KINDS) { it.copy(notifyConflict = false) }
        assertEquals(false, harness.state.settings?.notifyConflict)
        // The first save's answer comes in; the second save stays held. `runTest` skips the delay whenever the test
        // waits for the server's thread, so that save may be sent at any point from here on — the server deciding
        // which answers arrive is what keeps the test the same on a slow runner.
        harness.server.openUpTo(2)
        saving.join()
        assertEquals("not overwritten by the first save's answer", false, harness.state.settings?.notifyConflict)
        assertTrue("the second change is still to be saved", harness.state.isSaving)
        harness.server.open()
        harness.store.flush()
        assertEquals("the fixture's canonical answer, once it is the last word", true, harness.state.settings?.notifyConflict)
        assertEquals("one PUT per save", listOf("GET /v1/me/settings", "PUT /v1/me/settings", "PUT /v1/me/settings"), harness.server.paths)
        assertFalse(harness.state.isSaving)
    }

    @Test
    fun aLogoutForgetsEverythingAndDropsASaveStillOutTheSameUsersNewProfileForgetsNothing() = runTest {
        val harness = Harness(this, listOf(json(200, "settings")), saveDelayMillis = 10_000).loaded()
        harness.store.update(SettingsStore.Section.KINDS) { it.copy(notifyConflict = false) }
        harness.store.sessionUserChanged(Users.student, Users.student)
        assertNotNull(harness.state.settings)
        harness.store.sessionUserChanged(Users.student, null)
        assertNull(harness.state.settings)
        assertEquals(LoadState.Idle, harness.state.loadState)
        assertFalse(harness.state.isSaving)
        advanceTimeBy(20_000)
        runCurrent()
        assertEquals("the scheduled save was dropped", listOf("GET /v1/me/settings"), harness.server.paths)
        harness.store.update(SettingsStore.Section.KINDS) { it.copy(notifyConflict = false) }
        assertNull("nothing to change before a load", harness.state.settings)
    }
}
