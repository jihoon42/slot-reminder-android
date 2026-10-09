package com.slotremind.app.model

import com.slotremind.app.api.ApiInstant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** `exchangeLoginCode` and `demoLogin`'s answer: the bearer token, when it dies, and whose it is. */
@Serializable
data class Session(
    @SerialName("session_token")
    val sessionToken: String,
    @SerialName("expires_at")
    val expiresAt: ApiInstant,
    val user: User,
) {
    /** The token never goes into a log whole (CLAUDE.md): its last four characters stand for it. */
    override fun toString(): String =
        "Session(sessionToken=…${sessionToken.takeLast(4)}, expiresAt=$expiresAt, user=$user)"
}
