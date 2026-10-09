package com.slotremind.app.model

import com.slotremind.app.R
import com.slotremind.app.text.Strings

/** Why a login attempt ended at the login screen (docs/app-ios.md §4, §5.5). */
sealed interface LoginError {
    /** `?error=access_denied`: the user refused on the 42 consent page. */
    data object AccessDenied : LoginError

    /** `?error=intra_denied`: 42 rejected the authorization code. */
    data object IntraDenied : LoginError

    /** `?error=intra_unavailable`: 42 could not be reached. */
    data object IntraUnavailable : LoginError

    /** `?error=internal`: the server failed while finishing the login. */
    data object ServerFailed : LoginError

    /** The callback URL carried neither a code nor a known error. */
    data object MalformedCallback : LoginError

    /** The in-app browser failed for a reason other than the user closing it. */
    data object BrowserFailed : LoginError

    /** `POST /auth/exchange` answered 401 or 400: the one-time code is unknown, expired or already used. */
    data object LoginCodeRejected : LoginError

    /** `POST /auth/demo` answered 401: the reviewer code is wrong. */
    data object DemoCodeRejected : LoginError

    /** The session could not be written to the `SecretStore` (iOS: the Keychain). */
    data object SecretStoreFailed : LoginError

    data class Api(val failure: ApiFailure) : LoginError

    fun message(strings: Strings): String = when (this) {
        AccessDenied -> strings.get(R.string.login_was_cancelled_on_the_42_consent_pa)
        IntraDenied -> strings.get(R.string._42_rejected_the_login_please_try_again)
        IntraUnavailable -> strings.get(R.string._42_intra_is_not_reachable_right_now_plea)
        ServerFailed -> strings.get(R.string.the_server_had_a_problem_during_login_pl)
        MalformedCallback -> strings.get(R.string.the_login_link_was_incomplete_please_try)
        BrowserFailed -> strings.get(R.string.the_login_browser_could_not_be_opened)
        LoginCodeRejected -> strings.get(R.string.the_login_code_expired_or_was_already_us)
        DemoCodeRejected -> strings.get(R.string.that_access_code_was_not_accepted)
        SecretStoreFailed -> strings.get(R.string.the_session_could_not_be_saved_on_this_d)
        is Api -> failure.message(strings)
    }

    companion object {
        /** The `error` query value of the callback, as listed in the server's architecture doc §5.1. */
        fun fromCallbackCode(code: String): LoginError? = when (code) {
            "access_denied" -> AccessDenied
            "intra_denied" -> IntraDenied
            "intra_unavailable" -> IntraUnavailable
            "internal" -> ServerFailed
            else -> null
        }
    }
}
