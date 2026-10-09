package com.slotremind.app.model

import com.slotremind.app.R
import com.slotremind.app.text.Strings

/** The session state machine of docs/app-ios.md §5.1, as the screens see it. */
sealed interface SessionState {
    /** No session. The reason, when there is one, is shown on the login screen. */
    data class SignedOut(val reason: SignedOutReason?) : SessionState

    /** The in-app browser is up, a code is being exchanged, or a restored session is fetching its profile. */
    data object Authenticating : SessionState

    data class SignedIn(val user: User) : SessionState
}

/** The signed-in user, or null in any other state. */
val SessionState.signedInUser: User?
    get() = (this as? SessionState.SignedIn)?.user

/** Why the app is at the login screen. */
sealed interface SignedOutReason {
    /** A 401 on an authenticated call, or `expires_at` in the past. */
    data object Expired : SignedOutReason

    data class LoginFailed(val error: LoginError) : SignedOutReason

    fun message(strings: Strings): String = when (this) {
        Expired -> strings.get(R.string.your_session_has_expired_please_log_in_a)
        is LoginFailed -> error.message(strings)
    }
}

/** What signing in to 42 again, while signed in, came to (docs/app-ios.md §5.1). */
sealed interface ReloginOutcome {
    /** The same account answered: only the session token was replaced. */
    data class Renewed(val user: User) : ReloginOutcome

    /** Another 42 account answered: the app is that user's from here on, as after a logout and a login. */
    data class SwitchedAccount(val user: User) : ReloginOutcome

    /** The user closed the browser. Nothing changed. */
    data object Cancelled : ReloginOutcome

    /** Nothing changed: the session from before is still the one in use. */
    data class Failed(val error: LoginError) : ReloginOutcome
}
