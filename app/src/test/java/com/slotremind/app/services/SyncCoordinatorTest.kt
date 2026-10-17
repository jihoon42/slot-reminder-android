@file:OptIn(ExperimentalCoroutinesApi::class)

package com.slotremind.app.services

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.slotremind.app.AppDependencies
import com.slotremind.app.model.LoginLink
import com.slotremind.app.model.ReloginOutcome
import com.slotremind.app.model.SessionState
import com.slotremind.app.model.signedInUser
import com.slotremind.app.support.ScriptedServer
import com.slotremind.app.support.Users
import com.slotremind.app.support.Zones
import com.slotremind.app.support.eventually
import com.slotremind.app.support.json
import com.slotremind.app.support.status
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * What iOS's `RootView` does, as `SyncCoordinator` does it (docs/app-ios.md §5.1, §5.2): the foreground, the
 * background, a login, a logout, another account, and signing in again as the same account. The stores are the
 * real ones over a scripted server, assembled as the app assembles them.
 */
class SyncCoordinatorTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val dataStoreScopes = mutableListOf<CoroutineScope>()

    @After
    fun stop() {
        dataStoreScopes.forEach { it.cancel() }
    }

    private fun TestScope.dependencies(
        server: ScriptedServer,
        signedIn: Boolean,
        languages: List<String> = listOf("ko-KR"),
        widget: WidgetSnapshotStore? = null,
    ): AppDependencies {
        val secrets = InMemorySecretStore()
        if (signedIn) {
            SessionVault(secrets, Users.fixedNow).store(SessionVault.Credentials("fixture-session-token", Users.fixedNow.plusSeconds(86_400)))
        }
        val vault = SessionVault(secrets, Users.fixedNow)
        val dataStoreScope = CoroutineScope(Dispatchers.IO + SupervisorJob()).also { dataStoreScopes += it }
        val profiles = UserProfileCache(PreferenceDataStoreFactory.create(scope = dataStoreScope) { File(folder.root, "${UUID.randomUUID()}.preferences_pb") })
        return AppDependencies.assemble(
            vault = vault,
            api = ScriptedServer.api(server, { vault.token }, { vault.markExpired(it) }),
            sessionApi = { token -> ScriptedServer.api(server, { token }) },
            profiles = profiles,
            cache = AgendaCache(File(folder.root, UUID.randomUUID().toString())),
            widget = widget,
            baseUrl = ScriptedServer.BASE_URL,
            scope = backgroundScope,
            preferredLanguages = { languages },
            cachedProfile = if (signedIn) Users.student else null,
            now = { Users.fixedNow },
            zone = { Zones.seoul },
        )
    }

    @Test
    fun theForegroundRefreshesTheSessionTheLanguageAndTheAgenda() = runTest {
        val server = ScriptedServer()
            .on("GET", "/v1/me", json(200, "me-locale-en"))
            .on("PATCH", "/v1/me", json(200, "me"))
            .on("POST", "/v1/me/sync", json(202, "sync-not-requested"))
            .on("GET", "/v1/me/agenda", json(200, "agenda"))
        val dependencies = dependencies(server, signedIn = true, languages = listOf("fr-FR"))
        dependencies.coordinator.foregrounded()
        eventually { dependencies.agenda.state.value.weeks.size == 4 && server.recorded.size == 4 }
        eventually { dependencies.session.state.value.signedInUser?.timeZoneId == "Europe/Paris" }
        assertEquals(
            setOf("GET /v1/me", "PATCH /v1/me", "POST /v1/me/sync", "GET /v1/me/agenda"),
            server.paths.toSet(),
        )
        assertEquals("the device's language went up", """{"locale":"fr"}""", server.recorded.first { it.method == "PATCH" }.body)
        assertEquals(LoginLink.start(ScriptedServer.BASE_URL), "https://api.example.com/v1/auth/login?platform=android")
    }

    @Test
    fun theForegroundReadsTheHomeTabAgainOnceItHasBeenReadAndALogoutForgetsIt() = runTest {
        val server = ScriptedServer()
            .on("GET", "/v1/me", json(200, "me"), json(200, "me"))
            .on("POST", "/v1/me/sync", json(202, "sync-not-requested"), json(202, "sync-not-requested"))
            .on("GET", "/v1/me/agenda", json(200, "agenda"), json(200, "agenda"))
            .on("GET", "/v1/me/logtime", json(200, "logtime"), json(200, "logtime-no-cap"))
            .on("GET", "/v1/me/exams", json(200, "exams"), json(200, "exams-empty"))
            .on("POST", "/v1/auth/logout", status(204))
        val dependencies = dependencies(server, signedIn = true)
        // Not read yet: the foreground leaves the Home tab alone — it reads itself when it is entered.
        dependencies.coordinator.foregrounded()
        eventually { dependencies.agenda.state.value.weeks.size == 4 }
        assertEquals(LoadState.Idle, dependencies.home.state.value.loadState)
        assertTrue(server.paths.none { it == "GET /v1/me/logtime" })

        dependencies.home.load()
        assertEquals(listOf(7301L, 7302L), dependencies.home.examsOnHand.map { it.id })
        dependencies.coordinator.foregrounded()
        eventually { dependencies.home.state.value.exams?.items?.isEmpty() == true }
        assertEquals("the second read's month", null, dependencies.home.state.value.logtime?.dailyCapHours)
        assertEquals(2, server.paths.count { it == "GET /v1/me/logtime" })

        dependencies.session.logOut()
        eventually { dependencies.home.state.value.loadState == LoadState.Idle && dependencies.agenda.state.value.weeks.isEmpty() }
        assertTrue(dependencies.home.examsOnHand.isEmpty())
    }

    @Test
    fun theForegroundAndTheBackgroundHaveTheWidgetDrawnAgain() = runTest {
        var drawn = 0
        val widget = WidgetSnapshotStore(File(folder.root, UUID.randomUUID().toString()), refreshWidget = { drawn += 1 })
        val dependencies = dependencies(ScriptedServer(), signedIn = false, widget = widget)
        dependencies.coordinator.foregrounded()
        assertEquals("told the time, with or without a session", 1, drawn)
        dependencies.coordinator.backgrounded()
        assertEquals(2, drawn)
    }

    @Test
    fun signedOutTheForegroundDoesNothing() = runTest {
        val server = ScriptedServer()
        val dependencies = dependencies(server, signedIn = false)
        dependencies.coordinator.foregrounded()
        runCurrent()
        assertTrue(server.recorded.isEmpty())
        assertEquals(SessionState.SignedOut(null), dependencies.session.state.value)
    }

    @Test
    fun aLoginLoadsTheAgendaAndALogoutForgetsEverything() = runTest {
        val server = ScriptedServer()
            .on("POST", "/v1/auth/demo", json(200, "session-demo"))
            .on("GET", "/v1/me/agenda", json(200, "agenda-empty"))
            .on("GET", "/v1/me/timetables", json(200, "timetables"))
            .on("POST", "/v1/auth/logout", status(204))
        val dependencies = dependencies(server, signedIn = false)
        dependencies.session.logInDemo("review-code")
        eventually { dependencies.agenda.state.value.weeks.size == 4 }
        assertEquals("the demo account: no sync, no language", listOf("POST /v1/auth/demo", "GET /v1/me/agenda"), server.paths)
        val user = checkNotNull(dependencies.session.state.value.signedInUser)
        assertTrue(dependencies.agenda.state.value.isFirstLoadOver)
        val userFolder = File(folder.root, "")
        dependencies.timetables.load()
        assertEquals(2, dependencies.timetables.state.value.sets.size)

        dependencies.session.logOut()
        eventually { dependencies.agenda.state.value.weeks.isEmpty() && dependencies.timetables.state.value.sets.isEmpty() }
        assertEquals(LoadState.Idle, dependencies.timetables.state.value.loadState)
        assertFalse(userFolder.resolve("u${user.id}").exists())
        assertEquals(SessionState.SignedOut(null), dependencies.session.state.value)
    }

    @Test
    fun theSameAccountSigningInAgainReadsTheStatusAndTheAgendaAndAnotherAccountStartsTheStoresOver() = runTest {
        val server = ScriptedServer()
            .on("GET", "/v1/me", json(200, "me-locale-en"))
            .on("POST", "/v1/me/sync", json(202, "sync-not-requested"), json(202, "sync-not-requested"))
            .on("GET", "/v1/me/agenda", json(200, "agenda"), json(200, "agenda"), json(200, "agenda-empty"))
            .on("POST", "/v1/auth/exchange", json(200, "session-renewed"), json(200, "session-other"))
            .on("POST", "/v1/auth/logout", status(204), status(204))
            .on("GET", "/v1/me/sync", json(200, "sync-not-requested"))
        val dependencies = dependencies(server, signedIn = true, languages = listOf("en-US"))
        dependencies.coordinator.foregrounded()
        eventually { dependencies.agenda.state.value.allItems.size == 14 }

        // The same account answers the second login: the token changed, the status and the agenda are read (RELOGIN), no sync is asked for.
        assertTrue(dependencies.session.logInAgainWith42 { true })
        dependencies.session.handleCallback("slotreminder://auth?code=second-code")!!.join()
        eventually { dependencies.session.reloginOutcome.value is ReloginOutcome.Renewed }
        eventually { server.paths.count { it == "GET /v1/me/sync" } == 1 && server.paths.count { it == "GET /v1/me/agenda" } == 2 }
        assertEquals("no second sync request", 1, server.paths.count { it == "POST /v1/me/sync" })
        assertEquals(Users.student.id, dependencies.session.state.value.signedInUser?.id)

        // Another account answers the third: the first user's agenda goes, the second's is loaded with its own sync request.
        assertTrue(dependencies.session.logInAgainWith42 { true })
        dependencies.session.handleCallback("slotreminder://auth?code=third-code")!!.join()
        eventually {
            dependencies.session.state.value.signedInUser?.id == 654_321L &&
                dependencies.agenda.state.value.weeks.size == 4 && dependencies.agenda.state.value.allItems.isEmpty()
        }
        assertEquals(2, server.paths.count { it == "POST /v1/me/sync" })
        assertEquals(3, server.paths.count { it == "GET /v1/me/agenda" })
        assertEquals(ReloginOutcome.SwitchedAccount::class, dependencies.session.reloginOutcome.value!!::class)
    }

    @Test
    fun theBackgroundSendsASettingsChangeStillWaiting() = runTest {
        val server = ScriptedServer()
            .on("GET", "/v1/me/settings", json(200, "settings"))
            .on("PUT", "/v1/me/settings", json(200, "settings-saved"))
        val dependencies = dependencies(server, signedIn = true)
        dependencies.settings.load()
        dependencies.settings.update(SettingsStore.Section.KINDS) { it.copy(notifyConflict = false) }
        dependencies.coordinator.backgrounded()
        eventually { !dependencies.settings.state.value.isSaving }
        assertEquals(listOf("GET /v1/me/settings", "PUT /v1/me/settings"), server.paths)
    }
}
