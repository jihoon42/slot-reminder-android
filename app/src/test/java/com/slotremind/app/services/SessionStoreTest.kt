@file:OptIn(ExperimentalCoroutinesApi::class)

package com.slotremind.app.services

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.slotremind.app.api.ApiResult
import com.slotremind.app.api.apiCall
import com.slotremind.app.model.ApiFailure
import com.slotremind.app.model.LoginError
import com.slotremind.app.model.LoginLink
import com.slotremind.app.model.ReloginOutcome
import com.slotremind.app.model.ServerLocale
import com.slotremind.app.model.SessionState
import com.slotremind.app.model.SignedOutReason
import com.slotremind.app.model.User
import com.slotremind.app.model.signedInUser
import com.slotremind.app.support.ScriptedServer
import com.slotremind.app.support.Users
import com.slotremind.app.support.json
import com.slotremind.app.support.networkFailure
import com.slotremind.app.support.status
import java.io.File
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import com.slotremind.app.support.eventually
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * iOS `SessionStoreTests` and `SessionAccountTests`: the state transitions of docs/app-ios.md §5.1 against a
 * scripted server, an in-memory secret store and a throwaway DataStore. The real `AuthInterceptor` sits in the
 * client, so 401 handling runs end to end. The browser is a stub; the callback and the return without one are
 * what `MainActivity` would send (app-android.md §5.1), and the cases Android adds — a callback nobody asked for,
 * the process dying between the tab and the callback — are at the end.
 */
class SessionStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val dataStoreScopes = mutableListOf<CoroutineScope>()

    @After
    fun stop() {
        dataStoreScopes.forEach { it.cancel() }
    }

    inner class Harness(
        scope: TestScope,
        responses: List<ScriptedServer.Scripted>,
        val secrets: InMemorySecretStore = InMemorySecretStore(),
        cachedUser: User? = null,
    ) {
        val server = ScriptedServer(responses)
        val vault = SessionVault(secrets, fixedNow)
        val profiles: UserProfileCache
        var now: Instant = fixedNow
        val api = ScriptedServer.api(server, { vault.token }, { vault.markExpired(it) })
        val store: SessionStore

        init {
            val dataStoreScope = CoroutineScope(Dispatchers.IO + SupervisorJob()).also { dataStoreScopes += it }
            val file = File(folder.root, "${UUID.randomUUID()}.preferences_pb")
            profiles = UserProfileCache(PreferenceDataStoreFactory.create(scope = dataStoreScope) { file })
            runBlocking { profiles.save(cachedUser) }
            val restored = profiles.restoreBlocking(vault.restored)
            store = SessionStore(
                vault = vault,
                api = api,
                profiles = profiles,
                loginUrl = LoginLink.start(ScriptedServer.BASE_URL),
                scope = scope.backgroundScope,
                cachedProfile = restored,
                // A replaced session is revoked by a client of its own: its 401 ends nothing.
                sessionApi = { token -> ScriptedServer.api(server, { token }) },
                now = { now },
            )
        }

        val state: SessionState
            get() = store.state.value

        /** The requests so far, as "METHOD /path · <token>|none". */
        fun requests(): List<String> = server.recorded.map { "${it.method} ${it.path} · ${it.authorization?.removePrefix("Bearer ") ?: "none"}" }

        suspend fun profile(): User? = profiles.load()
    }

    private val callback = "slotreminder://auth?code=second-code"

    /** A secret store that already holds a session, as after a previous run of the app. */
    private fun seededSecrets(expiresAt: Instant = fixtureExpiry): InMemorySecretStore =
        InMemorySecretStore().also { SessionVault(it, fixedNow).store(SessionVault.Credentials(fixtureToken, expiresAt)) }

    /** A store with a session in use, as the paused-sync banner finds it. */
    private fun TestScope.signedIn(responses: List<ScriptedServer.Scripted>) =
        Harness(this, responses, seededSecrets(), cachedUser).also { assertEquals(SessionState.SignedIn(cachedUser), it.state) }

    // ---------------------------------------------------------------- Fresh install and login

    @Test
    fun aFreshInstallStartsSignedOutWithAStableInstallId() = runTest {
        val harness = Harness(this, emptyList())
        assertEquals(SessionState.SignedOut(null), harness.state)
        val installId = harness.store.installId
        assertNotNull(UUID.fromString(installId))
        assertEquals(installId, harness.secrets.snapshot[SessionVault.INSTALL_ID_KEY])
        assertEquals(installId, SessionVault(harness.secrets).installId)
    }

    @Test
    fun loggingInWith42OpensTheLoginPageExchangesTheCallbackCodeAndSignsIn() = runTest {
        val harness = Harness(this, listOf(json(200, "session")))
        var opened: String? = null
        harness.store.logInWith42 { url ->
            opened = url
            true
        }
        assertEquals(SessionState.Authenticating, harness.state)
        assertEquals("https://api.example.com/v1/auth/login?platform=android", opened)
        harness.store.handleCallback("slotreminder://auth?code=one-time-code")!!.join()

        val user = checkNotNull(harness.state.signedInUser)
        assertEquals("student", user.login)
        assertEquals("Student Name", user.displayName)
        assertEquals(78, user.campusId)
        assertEquals(ServerLocale.KO, user.locale)
        assertFalse(user.isDemo)
        assertEquals(fixtureToken, harness.vault.token)
        assertEquals(Instant.parse("2026-10-18T11:33:20.123456Z"), harness.vault.expiresAt)
        assertEquals(user, harness.profile())
        assertNull("the round trip is over", harness.vault.pendingLogin)

        val request = harness.server.recorded.single()
        assertEquals("POST", request.method)
        assertEquals("/v1/auth/exchange", request.path)
        assertNull(request.authorization)
        assertEquals("one-time-code", harness.server.body(0)["code"]!!.jsonPrimitive.content)
    }

    @Test
    fun closingTheBrowserGoesBackToTheLoginScreenWithoutAMessage() = runTest {
        val harness = Harness(this, emptyList())
        harness.store.logInWith42 { true }
        harness.store.browserReturned()
        assertEquals(SessionState.SignedOut(null), harness.state)
        assertTrue(harness.server.recorded.isEmpty())
        assertNull(harness.vault.pendingLogin)
    }

    @Test
    fun anyOtherBrowserFailureIsReported() = runTest {
        val harness = Harness(this, emptyList())
        harness.store.logInWith42 { false }
        assertEquals(SessionState.SignedOut(SignedOutReason.LoginFailed(LoginError.BrowserFailed)), harness.state)
        assertNull(harness.vault.pendingLogin)
    }

    @Test
    fun callbackErrorsFromTheServerLandOnTheLoginScreenWithoutARequest() = runTest {
        val cases = listOf(
            "slotreminder://auth?error=access_denied" to LoginError.AccessDenied,
            "slotreminder://auth?error=intra_unavailable" to LoginError.IntraUnavailable,
            "slotreminder://auth" to LoginError.MalformedCallback,
        )
        for ((text, expected) in cases) {
            val harness = Harness(this, emptyList())
            harness.store.logInWith42 { true }
            harness.store.handleCallback(text)!!.join()
            assertEquals(text, SessionState.SignedOut(SignedOutReason.LoginFailed(expected)), harness.state)
            assertTrue(text, harness.server.recorded.isEmpty())
        }
    }

    @Test
    fun aRejectedOrUnreachableExchangeLeavesNothingBehind() = runTest {
        val cases = listOf(
            json(401, "error-unauthorized") to LoginError.LoginCodeRejected,
            json(400, "error-validation") to LoginError.LoginCodeRejected,
            networkFailure to LoginError.Api(ApiFailure.Network),
            // iOS says `.unexpectedResponse(503)` here; Android reads every undocumented status in one place.
            status(503) to LoginError.Api(ApiFailure.ServiceUnavailable),
        )
        for ((response, expected) in cases) {
            val harness = Harness(this, listOf(response))
            harness.store.logIn("one-time-code")
            assertEquals("$response", SessionState.SignedOut(SignedOutReason.LoginFailed(expected)), harness.state)
            assertNull(harness.vault.token)
            assertNull(harness.profile())
        }
    }

    @Test
    fun theReviewerCodeOpensTheDemoSession() = runTest {
        val harness = Harness(this, listOf(json(200, "session-demo")))
        harness.store.logInDemo("review-code")
        val user = checkNotNull(harness.state.signedInUser)
        assertTrue(user.isDemo)
        assertEquals("demo", user.login)
        assertNull(user.campusId)
        val request = harness.server.recorded.single()
        assertEquals("/v1/auth/demo", request.path)
        assertNull(request.authorization)
    }

    @Test
    fun demoLoginFailures() = runTest {
        val cases = listOf(
            json(401, "error-unauthorized") to LoginError.DemoCodeRejected,
            json(404, "error-demo-disabled") to LoginError.Api(ApiFailure.DemoDisabled),
            status(404) to LoginError.Api(ApiFailure.DemoDisabled),
        )
        for ((response, expected) in cases) {
            val harness = Harness(this, listOf(response))
            harness.store.logInDemo("wrong")
            assertEquals("$response", SessionState.SignedOut(SignedOutReason.LoginFailed(expected)), harness.state)
            assertNull(harness.vault.token)
        }
    }

    // ---------------------------------------------------------------- Relaunch, refresh, expiry

    @Test
    fun aRelaunchShowsTheCachedProfileAtOnceThenRefreshesItWithGetMe() = runTest {
        val harness = Harness(this, listOf(json(200, "me")), seededSecrets(), cachedUser)
        assertEquals(SessionState.SignedIn(cachedUser), harness.state)
        assertTrue(harness.server.recorded.isEmpty())

        harness.store.refresh()
        val refreshed = checkNotNull(harness.state.signedInUser)
        assertEquals("Student N.", refreshed.displayName)
        assertEquals("Europe/Paris", refreshed.timeZoneId)
        assertEquals(ServerLocale.FR, refreshed.locale)
        assertEquals(refreshed, harness.profile())
        assertEquals(listOf("GET /v1/me · $fixtureToken"), harness.requests())
    }

    @Test
    fun aRelaunchWithoutACachedProfileFetchesItBeforeShowingTheApp() = runTest {
        val harness = Harness(this, listOf(json(200, "me")), seededSecrets())
        assertEquals(SessionState.Authenticating, harness.state)
        harness.store.refresh()
        assertEquals("student", harness.state.signedInUser?.login)
    }

    @Test
    fun aRelaunchWithoutACachedProfileGivesUpWhenTheServerIsUnreachable() = runTest {
        val harness = Harness(this, listOf(networkFailure), seededSecrets())
        harness.store.refresh()
        assertEquals(SessionState.SignedOut(SignedOutReason.LoginFailed(LoginError.Api(ApiFailure.Network))), harness.state)
        assertNull(harness.vault.token)
    }

    @Test
    fun aNetworkFailureDuringRefreshKeepsTheCachedSession() = runTest {
        val harness = Harness(this, listOf(networkFailure), seededSecrets(), cachedUser)
        harness.store.refresh()
        assertEquals(SessionState.SignedIn(cachedUser), harness.state)
        assertEquals(fixtureToken, harness.vault.token)
    }

    @Test
    fun anExpiredTokenIsDroppedAtLaunch() = runTest {
        val secrets = seededSecrets(expiresAt = fixedNow.minusSeconds(60))
        val harness = Harness(this, emptyList(), secrets, cachedUser)
        assertEquals(SessionState.SignedOut(SignedOutReason.Expired), harness.state)
        assertNull(secrets.snapshot[SessionVault.SESSION_KEY])
        assertNull("the stale profile went with the token", harness.profile())
    }

    @Test
    fun aTokenThatExpiresWhileTheAppIsOpenIsDroppedOnTheNextRefreshWithoutARequest() = runTest {
        val harness = Harness(this, emptyList(), seededSecrets(expiresAt = fixedNow.plusSeconds(30)), cachedUser)
        assertEquals(SessionState.SignedIn(cachedUser), harness.state)
        harness.now = fixedNow.plusSeconds(60)
        harness.store.refresh()
        assertEquals(SessionState.SignedOut(SignedOutReason.Expired), harness.state)
        assertNull(harness.vault.token)
        assertTrue(harness.server.recorded.isEmpty())
    }

    @Test
    fun a401OnRefreshSignsOutAndForgetsTheToken() = runTest {
        val harness = Harness(this, listOf(json(401, "error-unauthorized")), seededSecrets(), cachedUser)
        harness.store.refresh()
        assertEquals(SessionState.SignedOut(SignedOutReason.Expired), harness.state)
        assertNull(harness.vault.token)
        // The interceptor's signal and the refresh's own failure race to sign out; whichever got there clears the profile.
        eventually { harness.profile() == null }
    }

    @Test
    fun a401OnAnyAuthenticatedCallReachesTheStoreThroughTheInterceptorAlone() = runTest {
        val harness = Harness(this, listOf(json(401, "error-unauthorized")), seededSecrets(), cachedUser)
        // Not through the store: the kind of call the agenda store makes.
        assertEquals(ApiResult.Failure(ApiFailure.SessionExpired), apiCall { harness.api.getMe() })
        eventually { harness.state == SessionState.SignedOut(SignedOutReason.Expired) }
        assertNull(harness.vault.token)
        eventually { harness.profile() == null }
    }

    // ---------------------------------------------------------------- Signing in again

    @Test
    fun signingInTo42AgainWithTheSameAccountReplacesTheTokenAndRevokesTheSessionItReplaced() = runTest {
        val harness = signedIn(listOf(json(200, "session-renewed"), status(204)))
        var opened: String? = null
        assertTrue(harness.store.logInAgainWith42 { url -> opened = url; true })
        assertEquals("https://api.example.com/v1/auth/login?platform=android", opened)
        assertEquals("the app stays as it is while the tab is up", SessionState.SignedIn(cachedUser), harness.state)
        harness.store.handleCallback(callback)!!.join()

        val user = checkNotNull(harness.state.signedInUser)
        assertEquals(ReloginOutcome.Renewed(user), harness.store.reloginOutcome.value)
        assertEquals(cachedUser.id, user.id)
        assertEquals("fixture-renewed-session-token", harness.vault.token)
        assertEquals(user, harness.profile())
        assertEquals(
            "the code goes without the old token; the old session is revoked with it",
            listOf("POST /v1/auth/exchange · none", "POST /v1/auth/logout · $fixtureToken"),
            harness.requests(),
        )
        assertEquals("second-code", harness.server.body(0)["code"]!!.jsonPrimitive.content)
    }

    @Test
    fun anotherAccountAnsweringTheSecondLoginBecomesTheSessionsUserAfterTheFirstsSessionGoes() = runTest {
        // iOS also sends DELETE /me/devices/{installId} with the old token first: that is the push registrar's, step 5.
        val harness = signedIn(listOf(json(200, "session-other"), status(204)))
        harness.store.logInAgainWith42 { true }
        harness.store.handleCallback(callback)!!.join()

        val user = checkNotNull(harness.state.signedInUser)
        assertEquals(ReloginOutcome.SwitchedAccount(user), harness.store.reloginOutcome.value)
        assertEquals(654_321L, user.id)
        assertEquals("student2", user.login)
        assertEquals("fixture-other-session-token", harness.vault.token)
        assertEquals(user, harness.profile())
        assertEquals(listOf("POST /v1/auth/exchange · none", "POST /v1/auth/logout · $fixtureToken"), harness.requests())
    }

    @Test
    fun aRevocationThatIsRefusedOrUnreachableDoesNotTouchTheNewSession() = runTest {
        for (response in listOf(json(401, "error-unauthorized"), networkFailure)) {
            val harness = signedIn(listOf(json(200, "session-other"), response))
            harness.store.logInAgainWith42 { true }
            harness.store.handleCallback(callback)!!.join()
            val user = checkNotNull(harness.state.signedInUser)
            assertEquals(ReloginOutcome.SwitchedAccount(user), harness.store.reloginOutcome.value)
            assertEquals(654_321L, user.id)
            assertEquals("fixture-other-session-token", harness.vault.token)
            runCurrent()
            assertEquals("a 401 on the old token is not an expired session", SessionState.SignedIn(user), harness.state)
        }
    }

    @Test
    fun a401OnARequestThatCarriedTheReplacedTokenIsIgnoredOneOnTheTokenInUseIsNot() = runTest {
        val harness = signedIn(emptyList())
        harness.vault.markExpired("some-older-token")
        runCurrent()
        assertEquals(SessionState.SignedIn(cachedUser), harness.state)
        assertEquals(fixtureToken, harness.vault.token)
        harness.vault.markExpired(fixtureToken)
        eventually { harness.state == SessionState.SignedOut(SignedOutReason.Expired) }
        assertNull(harness.vault.token)
    }

    @Test
    fun closingTheBrowserWhileSigningInAgainChangesNothing() = runTest {
        val harness = signedIn(emptyList())
        assertTrue(harness.store.logInAgainWith42 { true })
        harness.store.browserReturned()
        assertEquals(ReloginOutcome.Cancelled, harness.store.reloginOutcome.value)
        assertEquals(SessionState.SignedIn(cachedUser), harness.state)
        assertEquals(fixtureToken, harness.vault.token)
        assertTrue(harness.server.recorded.isEmpty())
        harness.store.clearReloginOutcome()
        assertNull(harness.store.reloginOutcome.value)
    }

    @Test
    fun aBrowserThatFailsWhileSigningInAgainIsReportedAndChangesNothing() = runTest {
        val harness = signedIn(emptyList())
        assertFalse(harness.store.logInAgainWith42 { false })
        assertEquals(ReloginOutcome.Failed(LoginError.BrowserFailed), harness.store.reloginOutcome.value)
        assertEquals(SessionState.SignedIn(cachedUser), harness.state)
        assertTrue(harness.server.recorded.isEmpty())
        assertNull(harness.vault.pendingLogin)
    }

    @Test
    fun aCallbackWithoutACodeWhileSigningInAgainIsReportedAndChangesNothing() = runTest {
        val cases = listOf(
            "slotreminder://auth?error=access_denied" to LoginError.AccessDenied,
            "slotreminder://auth?error=intra_unavailable" to LoginError.IntraUnavailable,
            "slotreminder://auth" to LoginError.MalformedCallback,
        )
        for ((text, expected) in cases) {
            val harness = signedIn(emptyList())
            harness.store.logInAgainWith42 { true }
            harness.store.handleCallback(text)!!.join()
            assertEquals(text, ReloginOutcome.Failed(expected), harness.store.reloginOutcome.value)
            assertEquals(SessionState.SignedIn(cachedUser), harness.state)
            assertTrue(harness.server.recorded.isEmpty())
        }
    }

    @Test
    fun aRejectedOrUnreachableExchangeWhileSigningInAgainKeepsTheSessionThatWasInUse() = runTest {
        val cases = listOf(
            json(401, "error-unauthorized") to LoginError.LoginCodeRejected,
            json(400, "error-validation") to LoginError.LoginCodeRejected,
            networkFailure to LoginError.Api(ApiFailure.Network),
            status(503) to LoginError.Api(ApiFailure.ServiceUnavailable),
        )
        for ((response, expected) in cases) {
            val harness = signedIn(listOf(response))
            harness.store.logInAgainWith42 { true }
            harness.store.handleCallback(callback)!!.join()
            assertEquals("$response", ReloginOutcome.Failed(expected), harness.store.reloginOutcome.value)
            // A 401 here is the code being refused, not the session ending: the app stays signed in.
            runCurrent()
            assertEquals(SessionState.SignedIn(cachedUser), harness.state)
            assertEquals(fixtureToken, harness.vault.token)
            assertEquals(cachedUser, harness.profile())
        }
    }

    @Test
    fun thereIsNothingToSignInToAgainWhenNobodyIsSignedIn() = runTest {
        val harness = Harness(this, emptyList())
        var opened = false
        assertFalse(harness.store.logInAgainWith42 { opened = true; true })
        assertFalse(opened)
        assertNull(harness.store.reloginOutcome.value)
        assertEquals(SessionState.SignedOut(null), harness.state)
    }

    // ---------------------------------------------------------------- Android: the tab, the callback, the process

    @Test
    fun aCallbackNobodyAskedForIsIgnored() = runTest {
        val harness = Harness(this, emptyList())
        assertNull(harness.store.handleCallback("slotreminder://auth?code=stray"))
        assertEquals(SessionState.SignedOut(null), harness.state)
        assertTrue(harness.server.recorded.isEmpty())

        val signedIn = signedIn(emptyList())
        assertNull("while signed in: nobody signs in to 42 again without asking", signedIn.store.handleCallback(callback))
        assertEquals(SessionState.SignedIn(cachedUser), signedIn.state)
        assertTrue(signedIn.server.recorded.isEmpty())
    }

    @Test
    fun aCallbackAfterTheProcessDiedInTheTabStillSignsIn() = runTest {
        val secrets = InMemorySecretStore()
        val before = Harness(this, emptyList(), secrets)
        before.store.logInWith42 { true }
        assertEquals(SessionVault.PendingLogin.LOGIN, secrets.snapshot[SessionVault.PENDING_LOGIN_KEY]?.let(SessionVault.PendingLogin::valueOf))

        // The process is gone: a new store over the same secrets, started by the callback intent.
        val after = Harness(this, listOf(json(200, "session")), secrets)
        assertEquals(SessionState.SignedOut(null), after.state)
        after.store.handleCallback("slotreminder://auth?code=one-time-code")!!.join()
        assertEquals("student", after.state.signedInUser?.login)
        after.store.browserReturned()
        assertEquals("the resume that follows the callback changes nothing", "student", after.state.signedInUser?.login)
    }

    @Test
    fun aReturnWithoutACallbackAfterTheProcessDiedForgetsTheRoundTrip() = runTest {
        val secrets = InMemorySecretStore()
        Harness(this, emptyList(), secrets).store.logInWith42 { true }
        val after = Harness(this, emptyList(), secrets)
        assertEquals(SessionVault.PendingLogin.LOGIN, after.vault.pendingLogin)
        after.store.browserReturned()
        assertNull(after.vault.pendingLogin)
        assertEquals(SessionState.SignedOut(null), after.state)
        assertNull("a callback that comes later is nobody's", after.store.handleCallback(callback))
    }

    @Test
    fun signingInAgainCompletesAfterTheProcessDiedInTheTab() = runTest {
        val secrets = seededSecrets()
        Harness(this, emptyList(), secrets, cachedUser).store.logInAgainWith42 { true }
        val after = Harness(this, listOf(json(200, "session-renewed"), status(204)), secrets, cachedUser)
        assertEquals(SessionState.SignedIn(cachedUser), after.state)
        after.store.handleCallback(callback)!!.join()
        assertEquals("fixture-renewed-session-token", after.vault.token)
        assertEquals(ReloginOutcome.Renewed(checkNotNull(after.state.signedInUser)), after.store.reloginOutcome.value)
        assertEquals(listOf("POST /v1/auth/exchange · none", "POST /v1/auth/logout · $fixtureToken"), after.requests())
    }

    @Test
    fun aCallbackForSigningInAgainAfterTheSessionEndedIsALogin() = runTest {
        val harness = signedIn(listOf(json(200, "session")))
        harness.store.logInAgainWith42 { true }
        harness.vault.markExpired(fixtureToken)
        eventually { harness.state == SessionState.SignedOut(SignedOutReason.Expired) }
        harness.store.handleCallback(callback)!!.join()
        assertEquals("student", harness.state.signedInUser?.login)
        assertEquals(fixtureToken, harness.vault.token)
    }

    @Test
    fun aProfileThatArrivesAfterALogoutIsNotApplied() = runTest {
        // iOS applies it (`refresh()` has no guard); Android's foreground hook makes the race likely (app-android.md §5.1).
        val harness = signedIn(listOf(json(200, "me"), status(204)))
        harness.server.holdNext(1)
        val refreshing = launch { harness.store.refresh() }
        runCurrent()
        harness.server.awaitRecorded(1)
        harness.store.logOut()
        assertEquals(SessionState.SignedOut(null), harness.state)
        harness.server.open()
        refreshing.join()
        assertEquals("the profile that arrived after the logout was not applied", SessionState.SignedOut(null), harness.state)
        assertNull(harness.vault.token)
        assertNull(harness.profile())
    }

    // ---------------------------------------------------------------- Time zone

    @Test
    fun changingTheTimeZoneSendsItToTheServerAndAdoptsTheProfileItAnswersWith() = runTest {
        val harness = signedIn(listOf(json(200, "me")))
        val result = harness.store.updateTimeZone("Europe/Paris")
        val user = checkNotNull(harness.state.signedInUser)
        assertEquals(user, (result as ApiResult.Success).value)
        assertEquals("Europe/Paris", user.timeZoneId)
        assertEquals(user, harness.profile())
        val request = harness.server.recorded.single()
        assertEquals("PATCH", request.method)
        assertEquals("/v1/me", request.path)
        assertEquals("Bearer $fixtureToken", request.authorization)
        assertEquals("the locale is not sent along", """{"timezone":"Europe/Paris"}""", request.body)
    }

    @Test
    fun aRefusedOrUnreachableTimeZoneChangeLeavesTheProfileAsItWas() = runTest {
        val cases = listOf(
            json(400, "error-timezone") to ApiFailure.Validation(mapOf("timezone" to "unknown")),
            networkFailure to ApiFailure.Network,
            status(500) to ApiFailure.UnexpectedResponse(500),
        )
        for ((response, expected) in cases) {
            val harness = signedIn(listOf(response))
            assertEquals("$response", ApiResult.Failure(expected), harness.store.updateTimeZone("Mars/Olympus_Mons"))
            assertEquals(SessionState.SignedIn(cachedUser), harness.state)
            assertEquals(cachedUser, harness.profile())
            assertEquals(fixtureToken, harness.vault.token)
        }
    }

    @Test
    fun aTimeZoneCannotBeChangedWhenNobodyIsSignedIn() = runTest {
        val harness = Harness(this, emptyList())
        assertEquals(ApiResult.Failure(ApiFailure.Unauthorized), harness.store.updateTimeZone("Europe/Paris"))
        assertTrue(harness.server.recorded.isEmpty())
    }

    // ---------------------------------------------------------------- Logout

    @Test
    fun loggingOutRevokesTheSessionAndForgetsItLocally() = runTest {
        // iOS removes the install's device first (DELETE /me/devices/{installId}): the push registrar's, step 5.
        val harness = Harness(this, listOf(status(204)), seededSecrets(), cachedUser)
        harness.store.logOut()
        assertEquals(SessionState.SignedOut(null), harness.state)
        assertNull(harness.vault.token)
        assertNull(harness.profile())
        assertEquals(listOf("POST /v1/auth/logout · $fixtureToken"), harness.requests())
    }

    @Test
    fun loggingOutStillClearsLocallyWhenTheServerRefusesOrIsUnreachable() = runTest {
        for (response in listOf(json(401, "error-unauthorized"), networkFailure)) {
            val harness = Harness(this, listOf(response), seededSecrets(), cachedUser)
            harness.store.logOut()
            runCurrent()
            assertEquals("$response", SessionState.SignedOut(null), harness.state)
            assertNull(harness.vault.token)
            assertNull(harness.profile())
            assertEquals(1, harness.server.recorded.size)
        }
    }

    // ---------------------------------------------------------------- Deleting the account

    @Test
    fun deletingTheAccountSendsDeleteMeThenForgetsTheSessionAndTheProfile() = runTest {
        val harness = signedIn(listOf(status(204)))
        assertNull(harness.store.deleteAccount())
        assertEquals(SessionState.SignedOut(null), harness.state)
        assertNull(harness.vault.token)
        assertNull(harness.profile())
        assertEquals(listOf("DELETE /v1/me · $fixtureToken"), harness.requests())
    }

    @Test
    fun aDeletionThatFailsChangesNothingAndSaysWhy() = runTest {
        val cases = listOf(
            networkFailure to ApiFailure.Network,
            status(500) to ApiFailure.UnexpectedResponse(500),
            status(503) to ApiFailure.ServiceUnavailable,
        )
        for ((response, expected) in cases) {
            val harness = signedIn(listOf(response))
            assertEquals("$response", expected, harness.store.deleteAccount())
            assertEquals(SessionState.SignedIn(cachedUser), harness.state)
            assertEquals(fixtureToken, harness.vault.token)
            assertEquals(listOf("DELETE /v1/me"), harness.server.paths)
        }
    }

    @Test
    fun a401OnTheDeletionSignsOutThroughTheInterceptorAsEverywhere() = runTest {
        val harness = signedIn(listOf(json(401, "error-unauthorized")))
        assertEquals(ApiFailure.SessionExpired, harness.store.deleteAccount())
        eventually { harness.state == SessionState.SignedOut(SignedOutReason.Expired) }
        assertEquals(1, harness.server.recorded.size)
    }

    @Test
    fun signedOutThereIsNothingToDelete() = runTest {
        val harness = Harness(this, emptyList())
        assertEquals(ApiFailure.Unauthorized, harness.store.deleteAccount())
    }

    // ---------------------------------------------------------------- The language

    @Test
    fun aDeviceLanguageTheServerHasOtherThanTheUsersIsSentWithUpdateMeAndBecomesTheProfile() = runTest {
        val harness = signedIn(listOf(json(200, "me-locale-en")))
        harness.store.syncLocale(listOf("en-US", "ko-KR"))
        assertEquals(ServerLocale.EN, harness.state.signedInUser?.locale)
        assertEquals(ServerLocale.EN, harness.profile()?.locale)
        assertEquals(listOf("PATCH /v1/me"), harness.server.paths)
        assertEquals("the zone is not touched", """{"locale":"en"}""", harness.server.recorded.single().body)
    }

    @Test
    fun nothingIsSentWhenTheLanguageIsTheUsersAlreadyOrOneTheServerDoesNotHave() = runTest {
        for (languages in listOf(listOf("ko-KR"), listOf("de-DE"), emptyList())) {
            val harness = signedIn(emptyList())
            harness.store.syncLocale(languages)
            assertEquals(ServerLocale.KO, harness.state.signedInUser?.locale)
            assertTrue("$languages", harness.server.recorded.isEmpty())
        }
    }

    @Test
    fun aFailureLeavesTheProfileAsItIsAndTheDemoAccountKeepsItsLanguage() = runTest {
        val harness = signedIn(listOf(networkFailure))
        harness.store.syncLocale(listOf("fr-FR"))
        assertEquals(ServerLocale.KO, harness.state.signedInUser?.locale)

        val demo = Harness(this, emptyList(), seededSecrets(), Users.demo)
        demo.store.syncLocale(listOf("fr-FR"))
        assertTrue(demo.server.recorded.isEmpty())
    }

    companion object {
        /** 2026-09-18T11:33:20Z, the tests' "now". */
        val fixedNow: Instant = Instant.ofEpochSecond(1_789_731_200)

        /** 2026-10-18T11:33:20Z, the `expires_at` of the fixtures (without their fraction). */
        val fixtureExpiry: Instant = Instant.ofEpochSecond(1_792_323_200)
        const val fixtureToken = "fixture-session-token"

        val cachedUser = User(
            id = 123_456, login = "student", displayName = "Student Name", imageUrl = null, campusId = 78,
            timeZoneId = "Asia/Seoul", locale = ServerLocale.KO, isDemo = false, createdAt = fixedNow,
        )
    }
}
