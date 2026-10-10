package com.slotremind.app.services

import com.slotremind.app.api.ApiResult
import com.slotremind.app.api.LoginCodeBody
import com.slotremind.app.api.SlotRemindApi
import com.slotremind.app.api.UserPatch
import com.slotremind.app.api.apiCall
import com.slotremind.app.api.apiCallNoBody
import com.slotremind.app.model.ApiFailure
import com.slotremind.app.model.LoginCallback
import com.slotremind.app.model.LoginError
import com.slotremind.app.model.LoginLink
import com.slotremind.app.model.ReloginOutcome
import com.slotremind.app.model.Session
import com.slotremind.app.model.SessionState
import com.slotremind.app.model.SignedOutReason
import com.slotremind.app.model.User
import com.slotremind.app.model.signedInUser
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The session state machine of docs/app-ios.md §5.1 (app-android.md §5.1). Screens read [state]; every transition
 * happens here.
 *
 * The token itself lives in [SessionVault] (the Keystore-encrypted secret store); this class only knows whether
 * there is one. A 401 on any authenticated call reaches [sessionExpired] through the vault's `expirations` flow,
 * so no screen looks at 401 responses.
 *
 * The 42 round trip is a Custom Tab, another activity: [logInWith42] opens it and returns; the callback arrives
 * later as an intent on `MainActivity` ([handleCallback]), or the user comes back without one
 * ([browserReturned]). The vault remembers which round trip is under way, so a callback is taken only for a login
 * this install began — and still after the process died in between, which no in-app sheet has to cope with.
 *
 * A session that is replaced by signing in to 42 again is revoked with its own token (§12-7) once the new one has
 * been adopted: the foreground hook runs with the old token the moment the app comes back, and a 401 on a token
 * that is no longer the one in use ends nothing.
 *
 * @param cachedProfile what [UserProfileCache] restored at start-up (`restoreBlocking`, once, by `AppDependencies`):
 *   the profile when the vault has a session, else nothing.
 * @param sessionApi a client that speaks with the given session token and whose 401 ends nothing — what a session
 *   being replaced is revoked with.
 * @param pushRegistrar the server's record of this install, removed before a logout; null where there is none (until step 5).
 * @param preferredLanguages the device's languages, for [syncLocale]; a parameter so that tests pin them.
 * @param now the clock, replaceable in tests.
 */
class SessionStore(
    private val vault: SessionVault,
    private val api: SlotRemindApi,
    private val profiles: UserProfileCache,
    private val loginUrl: String,
    private val scope: CoroutineScope,
    cachedProfile: User?,
    private val sessionApi: (token: String) -> SlotRemindApi,
    private val pushRegistrar: PushRegistrar? = null,
    private val preferredLanguages: () -> List<String> = { emptyList() },
    private val now: () -> Instant = Instant::now,
) {
    private val _state: MutableStateFlow<SessionState>
    val state: StateFlow<SessionState>

    /** What the last attempt to sign in to 42 again came to; the Week tab's banner shows a failure and clears it. */
    private val _reloginOutcome = MutableStateFlow<ReloginOutcome?>(null)
    val reloginOutcome: StateFlow<ReloginOutcome?> = _reloginOutcome.asStateFlow()

    /** Stable per-install id for `registerDevice`. */
    val installId: String
        get() = vault.installId

    init {
        val initial = when (val restored = vault.restored) {
            SessionVault.Restored.None -> SessionState.SignedOut(null)
            SessionVault.Restored.Expired -> SessionState.SignedOut(SignedOutReason.Expired)
            // A cached profile shows the app at once; `refresh()` then confirms it with `getMe`.
            is SessionVault.Restored.Active -> cachedProfile?.let(SessionState::SignedIn) ?: SessionState.Authenticating
        }
        _state = MutableStateFlow(initial)
        state = _state.asStateFlow()
        scope.launch {
            vault.expirations.collect { sessionExpired() }
        }
    }

    // ---------------------------------------------------------------- Login

    /**
     * The 42 round trip: open `/auth/login?platform=android` in the Custom Tab and wait for the callback
     * ([handleCallback]) or the user's return without one ([browserReturned]).
     */
    fun logInWith42(browser: LoginBrowser) {
        if (state.value !is SessionState.SignedOut) return
        _state.value = SessionState.Authenticating
        vault.beginLogin(SessionVault.PendingLogin.LOGIN)
        if (!browser.open(loginUrl)) {
            vault.endLogin()
            _state.value = SessionState.SignedOut(SignedOutReason.LoginFailed(LoginError.BrowserFailed))
        }
    }

    /**
     * `slotreminder://auth?code=…` (or `?error=`) arrived on `MainActivity`. Taken only when a round trip is under
     * way — begun by [logInWith42] or [logInAgainWith42], in this process or one that died since — and that round
     * trip is then over. Returns the work it started, for tests to wait on; null for a link that is nobody's.
     */
    fun handleCallback(url: String): Job? {
        val pending = vault.endLogin() ?: return null
        val callback = LoginLink.parse(url)
        return scope.launch {
            when (pending) {
                SessionVault.PendingLogin.LOGIN -> completeLogin(callback)
                SessionVault.PendingLogin.RELOGIN -> completeRelogin(callback)
            }
        }
    }

    /**
     * The activity came to the front without a callback since the round trip began: the user closed the tab
     * (app-android.md §5.1). A login goes back to the login screen without a message; signing in again changes
     * nothing. With no round trip under way, nothing.
     */
    fun browserReturned() {
        when (vault.endLogin()) {
            SessionVault.PendingLogin.LOGIN -> if (state.value is SessionState.Authenticating) {
                _state.value = SessionState.SignedOut(null)
            }
            SessionVault.PendingLogin.RELOGIN -> _reloginOutcome.value = ReloginOutcome.Cancelled
            null -> Unit
        }
    }

    private suspend fun completeLogin(callback: LoginCallback) {
        if (state.value is SessionState.SignedIn) return
        when (callback) {
            is LoginCallback.Code -> logIn(callback.code)
            is LoginCallback.Failure -> _state.value = SessionState.SignedOut(SignedOutReason.LoginFailed(callback.error))
        }
    }

    /** `POST /auth/exchange` with the one-time code. */
    suspend fun logIn(code: String) {
        _state.value = SessionState.Authenticating
        attempt(exchange(code))
    }

    private suspend fun exchange(code: String): ApiResult<Session> = apiCall { api.exchangeLoginCode(LoginCodeBody(code)) }

    /** How a refused code exchange is said: a 401 or a 400 is the code, not the session (docs/app-ios.md §4). */
    private fun exchangeError(failure: ApiFailure): LoginError = when (failure) {
        ApiFailure.Unauthorized, is ApiFailure.Validation -> LoginError.LoginCodeRejected
        else -> LoginError.Api(failure)
    }

    /** `POST /auth/demo` with the reviewer code (docs/app-ios.md §4). */
    suspend fun logInDemo(code: String) {
        _state.value = SessionState.Authenticating
        val result = apiCall { api.demoLogin(LoginCodeBody(code)) }
        attempt(
            when (result) {
                is ApiResult.Success -> result
                is ApiResult.Failure -> ApiResult.Failure(result.failure)
            },
        ) { failure ->
            when (failure) {
                ApiFailure.Unauthorized -> LoginError.DemoCodeRejected
                ApiFailure.NotFound, ApiFailure.DemoDisabled -> LoginError.Api(ApiFailure.DemoDisabled)
                else -> LoginError.Api(failure)
            }
        }
    }

    /** Applies one login call's outcome: the session is adopted, or the reason is on the login screen. */
    private suspend fun attempt(result: ApiResult<Session>, error: (ApiFailure) -> LoginError = ::exchangeError) {
        when (result) {
            is ApiResult.Success -> {
                if (adopt(result.value) == null) {
                    _state.value = SessionState.SignedOut(SignedOutReason.LoginFailed(LoginError.SecretStoreFailed))
                }
            }
            is ApiResult.Failure -> _state.value = SessionState.SignedOut(SignedOutReason.LoginFailed(error(result.failure)))
        }
    }

    /** A session the server issued: token to the vault, profile to the cache, state to `signedIn`; null when the vault refused. */
    private suspend fun adopt(session: Session): User? {
        try {
            withContext(Dispatchers.IO) {
                vault.store(SessionVault.Credentials(session.sessionToken, session.expiresAt))
            }
        } catch (_: SecretStoreException) {
            return null
        }
        profiles.save(session.user)
        _state.value = SessionState.SignedIn(session.user)
        return session.user
    }

    // ---------------------------------------------------------------- Signing in again, changing the zone

    /**
     * The 42 round trip once more while signed in (docs/app-ios.md §5.1): "Sign in" on the paused-sync banner. The
     * app stays as it is while the tab is up. When the same account comes back only the session token is replaced;
     * when another one does, the app is that user's from here on — `SyncCoordinator` sees the user change and
     * starts over, as after a logout and a login. A closed tab or a failure changes nothing. What it came to is
     * [reloginOutcome]. Returns false when nothing was started: nobody is signed in, or there is no browser.
     */
    fun logInAgainWith42(browser: LoginBrowser): Boolean {
        if (state.value !is SessionState.SignedIn) return false
        _reloginOutcome.value = null
        vault.beginLogin(SessionVault.PendingLogin.RELOGIN)
        if (!browser.open(loginUrl)) {
            vault.endLogin()
            _reloginOutcome.value = ReloginOutcome.Failed(LoginError.BrowserFailed)
            return false
        }
        return true
    }

    fun clearReloginOutcome() {
        _reloginOutcome.value = null
    }

    private suspend fun completeRelogin(callback: LoginCallback) {
        val previous = state.value.signedInUser
        if (previous == null) {
            // The session ended while the tab was up (a 401, an expiry): the user did log in, so take it as a login.
            completeLogin(callback)
            return
        }
        val code = when (callback) {
            is LoginCallback.Code -> callback.code
            is LoginCallback.Failure -> {
                _reloginOutcome.value = ReloginOutcome.Failed(callback.error)
                return
            }
        }
        when (val result = exchange(code)) {
            is ApiResult.Failure -> _reloginOutcome.value = ReloginOutcome.Failed(exchangeError(result.failure))
            is ApiResult.Success -> {
                val session = result.value
                val replacedToken = vault.token
                val switched = session.user.id != previous.id
                val user = adopt(session)
                if (user == null) {
                    _reloginOutcome.value = ReloginOutcome.Failed(LoginError.SecretStoreFailed)
                    return
                }
                revokeReplacedSession(replacedToken, unregisteringDevice = switched)
                _reloginOutcome.value = if (switched) ReloginOutcome.SwitchedAccount(user) else ReloginOutcome.Renewed(user)
            }
        }
    }

    /**
     * `logout` with the token that was in use, sent by a client of its own so that a 401 on it means nothing to
     * the session store; before it, when asked, `unregisterDevice` with the same token (docs/app-ios.md §5.1).
     * Both best effort.
     */
    private suspend fun revokeReplacedSession(token: String?, unregisteringDevice: Boolean) {
        if (token == null) return
        val replaced = sessionApi(token)
        if (unregisteringDevice) pushRegistrar?.unregister(replaced)
        apiCallNoBody { replaced.logout() }
        AppLog.info("session", "replaced session revoked token=${AppLog.tail(token)}")
    }

    /**
     * `PATCH /me` with a time zone (docs/app-ios.md §2): the server then expands the timetable and times the
     * notifications in it. The profile becomes the server's answer; a failure changes nothing.
     */
    suspend fun updateTimeZone(zoneId: String): ApiResult<User> {
        val current = state.value.signedInUser ?: return ApiResult.Failure(ApiFailure.Unauthorized)
        val result = apiCall { api.updateMe(UserPatch(timezone = zoneId)) }
        if (result is ApiResult.Success) {
            // Signed out, or another account in, while the call was under way: that answer is nobody's now.
            if (state.value.signedInUser?.id != current.id || result.value.id != current.id) {
                return ApiResult.Failure(ApiFailure.SessionExpired)
            }
            profiles.save(result.value)
            _state.value = SessionState.SignedIn(result.value)
        }
        return result
    }

    /**
     * `PATCH /me` with the device's language when the server has it and uses another (docs/app-ios.md §8): at
     * login and on every return to the foreground. Best effort — a failure changes nothing and nobody is told; the
     * next foreground tries again. The shared demo account keeps its language.
     */
    suspend fun syncLocale(languages: List<String> = preferredLanguages()) {
        val current = state.value.signedInUser ?: return
        if (current.isDemo) return
        val wanted = LocaleSync.wanted(current, languages) ?: return
        val result = apiCall { api.updateMe(UserPatch(locale = wanted)) }
        if (result !is ApiResult.Success) return
        if (state.value.signedInUser?.id != current.id || result.value.id != current.id) return
        profiles.save(result.value)
        _state.value = SessionState.SignedIn(result.value)
    }

    /**
     * `DELETE /me` (docs/app-ios.md §4): the account and everything it owns on the server; nothing on 42. This
     * install's device record goes first (§5.3). Then, as after a logout, the session and the profile go and the
     * app is at the login screen; `SyncCoordinator` sees the user change and the other stores forget their data. A
     * failure leaves everything as it is — the device is registered again — and is returned.
     */
    suspend fun deleteAccount(): ApiFailure? {
        if (state.value !is SessionState.SignedIn) return ApiFailure.Unauthorized
        pushRegistrar?.unregister()
        val failure = apiCallNoBody { api.deleteMe() }.failureOrNull
        if (failure != null) {
            if (failure != ApiFailure.SessionExpired) pushRegistrar?.sessionStarted()
            return failure
        }
        forgetSession()
        _state.value = SessionState.SignedOut(null)
        return null
    }

    // ---------------------------------------------------------------- Session upkeep

    /**
     * Launch and every return to the foreground: drop an expired session, otherwise refresh the profile with
     * `getMe`. An answer that arrives after the session changed hands — a logout, another account signing in while
     * the call was out — is not applied (app-android.md §5.1).
     */
    suspend fun refresh() {
        val started = state.value
        if (started is SessionState.SignedOut) return
        val expiresAt = vault.expiresAt ?: return // a login is in progress; there is nothing to refresh yet
        if (!expiresAt.isAfter(now())) {
            forgetSession()
            sessionExpired()
            return
        }
        val startedWith = started.signedInUser
        when (val result = apiCall { api.getMe() }) {
            is ApiResult.Success -> {
                val user = result.value
                val stillCurrent = state.value.signedInUser?.id == startedWith?.id && (startedWith == null || user.id == startedWith.id)
                if (!stillCurrent) return
                profiles.save(user)
                _state.value = SessionState.SignedIn(user)
            }
            is ApiResult.Failure -> when (result.failure) {
                ApiFailure.SessionExpired -> sessionExpired() // the vault has already forgotten the token
                ApiFailure.Unauthorized -> {
                    forgetSession()
                    sessionExpired()
                }
                else -> giveUpWithoutProfile(result.failure)
            }
        }
    }

    /**
     * `unregisterDevice` and `POST /auth/logout` (both best effort), then forget the session locally whatever the
     * server said.
     */
    suspend fun logOut() {
        pushRegistrar?.unregister()
        apiCallNoBody { api.logout() }
        forgetSession()
        _state.value = SessionState.SignedOut(null)
    }

    /**
     * A restored session without a cached profile (reinstall: the secret store kept, the preferences gone) has
     * nothing to show when `getMe` fails. Back to the login screen rather than an endless spinner.
     */
    private suspend fun giveUpWithoutProfile(failure: ApiFailure) {
        if (state.value !is SessionState.Authenticating) return
        forgetSession()
        _state.value = SessionState.SignedOut(SignedOutReason.LoginFailed(LoginError.Api(failure)))
    }

    private suspend fun forgetSession() {
        withContext(Dispatchers.IO) { vault.clear() }
        profiles.save(null)
    }

    /** The vault saw a 401 (through `AuthInterceptor`), or [refresh] found `expires_at` in the past. */
    private suspend fun sessionExpired() {
        if (state.value is SessionState.SignedOut) return // a manual logout got there first; keep its reason
        _state.value = SessionState.SignedOut(SignedOutReason.Expired)
        AppLog.info("session", "session expired")
        profiles.save(null)
    }
}
