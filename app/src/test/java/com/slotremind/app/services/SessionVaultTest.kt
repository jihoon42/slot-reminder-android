package com.slotremind.app.services

import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The vault (docs/app-ios.md §5.1): what it restores, the install id, the 401 signal, and the login under way (app-android.md §5.1). */
class SessionVaultTest {
    /** 2026-09-18T11:33:20Z, the tests' "now". */
    private val now: Instant = Instant.ofEpochSecond(1_789_731_200)
    private val expiry: Instant = Instant.parse("2026-10-18T11:33:20.123456Z")
    private val credentials = SessionVault.Credentials("fixture-session-token", expiry)

    @Test
    fun aFreshInstallHasNoSessionAndAStableInstallId() {
        val secrets = InMemorySecretStore()
        val vault = SessionVault(secrets, now)
        assertEquals(SessionVault.Restored.None, vault.restored)
        assertNull(vault.token)
        assertNotNull(UUID.fromString(vault.installId))
        assertEquals(vault.installId, vault.installId.lowercase())
        assertEquals(vault.installId, secrets.snapshot[SessionVault.INSTALL_ID_KEY])
        assertEquals(vault.installId, SessionVault(secrets, now).installId)
        assertNull(vault.pendingLogin)
    }

    @Test
    fun aStoredSessionIsRestoredExactToTheFractionOfASecond() {
        val secrets = InMemorySecretStore()
        SessionVault(secrets, now).store(credentials)
        val vault = SessionVault(secrets, now)
        assertEquals(SessionVault.Restored.Active(expiry), vault.restored)
        assertEquals("fixture-session-token", vault.token)
        assertEquals(expiry, vault.expiresAt)
        assertEquals(credentials, vault.let { SessionVault.Credentials(it.token!!, it.expiresAt!!) })
    }

    @Test
    fun anExpiredSessionIsDroppedAtConstruction() {
        val secrets = InMemorySecretStore()
        SessionVault(secrets, now).store(SessionVault.Credentials("old", now.minusSeconds(60)))
        val vault = SessionVault(secrets, now)
        assertEquals(SessionVault.Restored.Expired, vault.restored)
        assertNull(vault.token)
        assertNull(secrets.snapshot[SessionVault.SESSION_KEY])
    }

    @Test
    fun anUnreadableSessionIsAsGoodAsNone() {
        val secrets = InMemorySecretStore(mapOf(SessionVault.SESSION_KEY to "not json"))
        val vault = SessionVault(secrets, now)
        assertEquals(SessionVault.Restored.None, vault.restored)
        assertNull(secrets.snapshot[SessionVault.SESSION_KEY])
    }

    @Test
    fun clearForgetsTheSession() {
        val secrets = InMemorySecretStore()
        val vault = SessionVault(secrets, now)
        vault.store(credentials)
        vault.clear()
        assertNull(vault.token)
        assertNull(secrets.snapshot[SessionVault.SESSION_KEY])
        assertEquals(SessionVault.Restored.None, SessionVault(secrets, now).restored)
    }

    @Test
    fun a401OnTheTokenInUseForgetsItAndSignalsOnAnotherTokenItIsIgnored() = runTest {
        val secrets = InMemorySecretStore()
        val vault = SessionVault(secrets, now)
        vault.store(credentials)
        vault.markExpired("some-older-token")
        assertEquals("fixture-session-token", vault.token)
        assertNull(withTimeoutOrNull(100) { vault.expirations.first() })

        vault.markExpired("fixture-session-token")
        assertNull(vault.token)
        assertNull(secrets.snapshot[SessionVault.SESSION_KEY])
        assertEquals(Unit, withTimeoutOrNull(1_000) { vault.expirations.first() })
    }

    @Test
    fun theLoginUnderWaySurvivesAProcessDeathAndEndsOnce() {
        val secrets = InMemorySecretStore()
        val vault = SessionVault(secrets, now)
        vault.beginLogin(SessionVault.PendingLogin.LOGIN)
        assertEquals(SessionVault.PendingLogin.LOGIN, vault.pendingLogin)
        assertEquals(SessionVault.PendingLogin.LOGIN, SessionVault(secrets, now).pendingLogin)
        assertEquals(SessionVault.PendingLogin.LOGIN, vault.endLogin())
        assertNull(vault.pendingLogin)
        assertNull(vault.endLogin())
        assertNull(SessionVault(secrets, now).pendingLogin)
        vault.beginLogin(SessionVault.PendingLogin.RELOGIN)
        assertEquals(SessionVault.PendingLogin.RELOGIN, SessionVault(secrets, now).pendingLogin)
        assertTrue(secrets.snapshot.containsKey(SessionVault.PENDING_LOGIN_KEY))
    }

    @Test
    fun theEncodingNamesNoTokenWhenPrinted() {
        assertEquals("Credentials(token=…oken, expiresAt=$expiry)", credentials.toString())
        assertTrue(SessionVault.encoded(credentials).contains("fixture-session-token"))
    }
}
