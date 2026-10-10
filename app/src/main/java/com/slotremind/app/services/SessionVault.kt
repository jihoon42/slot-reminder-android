package com.slotremind.app.services

import com.slotremind.app.api.ApiInstant
import com.slotremind.app.api.ApiJson
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable

/**
 * Keeps the session credentials, the install id and the login under way in the secret store (docs/app-ios.md
 * §5.1, app-android.md §5.1).
 *
 * `AuthInterceptor` reads the token here, on OkHttp's thread. A 401 lands here first ([markExpired]) and reaches
 * `SessionStore` through [expirations], which is how "401 is handled in one place" works without the store and the
 * client referencing each other at construction.
 *
 * The login under way ([pendingLogin]) is what makes the Custom Tab round trip safe on Android (§5.1): the tab is
 * another activity, the callback arrives as an intent whenever it arrives, and the process may die in between. A
 * callback is honoured only for a login this install began and has not since come back from without one.
 */
class SessionVault(private val secrets: SecretStore, now: Instant = Instant.now()) {
    @Serializable
    data class Credentials(
        val token: String,
        @kotlinx.serialization.SerialName("expires_at")
        val expiresAt: ApiInstant,
    ) {
        override fun toString(): String = "Credentials(token=${AppLog.tail(token)}, expiresAt=$expiresAt)"
    }

    /** What the secret store held when the vault was created. */
    sealed interface Restored {
        data object None : Restored

        /** There was a session but `expiresAt` had passed; it has been deleted. */
        data object Expired : Restored

        data class Active(val expiresAt: Instant) : Restored
    }

    /** A 42 round trip this install began and has not finished. */
    enum class PendingLogin {
        /** From the login screen: a session is to be made. */
        LOGIN,

        /** While signed in (the paused-sync banner): the session is to be replaced. */
        RELOGIN,
    }

    /** Stable per-install id for `registerDevice`; survives as long as the secret store does. */
    val installId: String
    val restored: Restored

    private val expirationSignals = MutableSharedFlow<Unit>(replay = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** One element per 401 that `AuthInterceptor` reported on the token in use; `SessionStore` listens. The last one is kept for a listener that comes later (iOS: `bufferingNewest(1)`). */
    val expirations: SharedFlow<Unit> = expirationSignals

    @Volatile
    private var credentials: Credentials? = null

    @Volatile
    private var pending: PendingLogin? = null

    init {
        val existing = secrets.read(INSTALL_ID_KEY)
        installId = if (!existing.isNullOrEmpty()) {
            existing
        } else {
            UUID.randomUUID().toString().lowercase().also { fresh -> runCatching { secrets.write(INSTALL_ID_KEY, fresh) } }
        }

        val stored = secrets.read(SESSION_KEY)?.let(::decoded)
        restored = when {
            stored == null -> {
                if (secrets.read(SESSION_KEY) != null) secrets.delete(SESSION_KEY) // unreadable: as good as none
                Restored.None
            }
            stored.expiresAt.isAfter(now) -> {
                credentials = stored
                Restored.Active(stored.expiresAt)
            }
            else -> {
                secrets.delete(SESSION_KEY)
                Restored.Expired
            }
        }
        pending = secrets.read(PENDING_LOGIN_KEY)?.let { value -> PendingLogin.entries.firstOrNull { it.name == value } }
    }

    val token: String?
        get() = credentials?.token

    val expiresAt: Instant?
        get() = credentials?.expiresAt

    /** The login under way, if any. */
    val pendingLogin: PendingLogin?
        get() = pending

    /** @throws SecretStoreException when the session could not be written; nothing changes then. */
    fun store(credentials: Credentials) {
        secrets.write(SESSION_KEY, encoded(credentials))
        this.credentials = credentials
    }

    fun clear() {
        credentials = null
        secrets.delete(SESSION_KEY)
    }

    /** A 42 round trip begins: remembered across a process death, so its callback is still taken. */
    fun beginLogin(kind: PendingLogin) {
        pending = kind
        runCatching { secrets.write(PENDING_LOGIN_KEY, kind.name) }
    }

    /** The round trip ended — with a callback, or without one: what was pending, now forgotten. */
    fun endLogin(): PendingLogin? {
        val was = pending
        pending = null
        if (was != null) secrets.delete(PENDING_LOGIN_KEY)
        return was
    }

    /**
     * `AuthInterceptor`'s 401 handler: forget the token, then wake the store. A 401 on a request that carried
     * another token — the session it belonged to was replaced by signing in to 42 again, and revoked — says nothing
     * about the session in use and is ignored.
     */
    fun markExpired(token: String) {
        if (credentials?.token != token) return
        credentials = null
        secrets.delete(SESSION_KEY)
        expirationSignals.tryEmit(Unit)
    }

    companion object {
        const val SESSION_KEY = "session"
        const val INSTALL_ID_KEY = "install_id"
        const val PENDING_LOGIN_KEY = "pending_login"

        /** A session as it is kept under [SESSION_KEY]; the Debug fake server writes one to start signed in. */
        fun encoded(credentials: Credentials): String = ApiJson.encodeToString(Credentials.serializer(), credentials)

        private fun decoded(text: String): Credentials? =
            try {
                ApiJson.decodeFromString(Credentials.serializer(), text)
            } catch (_: SerializationException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            }
    }
}
