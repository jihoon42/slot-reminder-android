package com.slotremind.app.model

import org.junit.Assert.assertEquals
import org.junit.Test

/** iOS `LoginLinkTests`. The browser URL names this platform (`platform=android`, app-android.md §2). */
class LoginLinkTest {
    @Test
    fun theBrowserOpensAuthLoginUnderTheApiBaseUrl() {
        assertEquals("https://api.example.com/v1/auth/login?platform=android", LoginLink.start("https://api.example.com/v1"))
        assertEquals("https://api.example.com/v1/auth/login?platform=android", LoginLink.start("https://api.example.com/v1/"))
    }

    @Test
    fun parsesTheCallbackIntoACodeOrALoginError() {
        val malformed = LoginCallback.Failure(LoginError.MalformedCallback)
        val cases = listOf(
            "slotreminder://auth?code=abc123" to LoginCallback.Code("abc123"),
            "SLOTREMINDER://AUTH?code=abc" to LoginCallback.Code("abc"),
            "slotreminder://auth?code=abc&error=access_denied" to LoginCallback.Code("abc"),
            "slotreminder://auth?error=access_denied" to LoginCallback.Failure(LoginError.AccessDenied),
            "slotreminder://auth?error=intra_denied" to LoginCallback.Failure(LoginError.IntraDenied),
            "slotreminder://auth?error=intra_unavailable" to LoginCallback.Failure(LoginError.IntraUnavailable),
            "slotreminder://auth?error=internal" to LoginCallback.Failure(LoginError.ServerFailed),
            "slotreminder://auth?error=something_else" to malformed,
            "slotreminder://auth" to malformed,
            "slotreminder://auth?code=" to malformed,
            "slotreminder://other?code=abc" to malformed,
            "https://api.example.com/auth?code=abc" to malformed,
            "not a url at all" to malformed,
        )
        for ((text, expected) in cases) {
            assertEquals(text, expected, LoginLink.parse(text))
        }
    }
}
