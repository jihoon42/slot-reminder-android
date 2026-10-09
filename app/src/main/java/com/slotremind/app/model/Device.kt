package com.slotremind.app.model

import com.slotremind.app.api.ApiInstant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The spec's `Platform`. */
@Serializable
enum class Platform {
    @SerialName("ios")
    IOS,

    @SerialName("android")
    ANDROID,
}

/** The spec's `push_env`: which APNs gateway a token belongs to. iOS only — Android never sends it (app-android.md §5.3). */
@Serializable
enum class PushEnvironment {
    @SerialName("sandbox")
    SANDBOX,

    @SerialName("production")
    PRODUCTION,
}

/** What `registerDevice` takes (docs/app-ios.md §5.3): this install's token and permission state. Sent by `PushRegistrar` only (step 5). */
@Serializable
data class DeviceInput(
    val platform: Platform,
    /** The FCM registration token; null while there is none. */
    @SerialName("push_token")
    val pushToken: String? = null,
    @SerialName("push_env")
    val pushEnv: PushEnvironment? = null,
    /** Whether the OS lets the app show notifications. */
    @SerialName("push_enabled")
    val pushEnabled: Boolean,
    @SerialName("app_version")
    val appVersion: String? = null,
    @SerialName("os_version")
    val osVersion: String? = null,
    /** The device's zone, so the server can notice drift from the user's zone. */
    val timezone: String? = null,
) {
    /** The token never goes into a log whole (CLAUDE.md). */
    override fun toString(): String =
        "DeviceInput(platform=$platform, pushToken=${pushToken?.let { "…" + it.takeLast(4) }}, pushEnv=$pushEnv, " +
            "pushEnabled=$pushEnabled, appVersion=$appVersion, osVersion=$osVersion, timezone=$timezone)"
}

/** `registerDevice`'s answer: the install as the server has it. */
@Serializable
data class Device(
    val id: Long,
    @SerialName("install_id")
    val installId: String,
    val platform: Platform,
    @SerialName("push_token")
    val pushToken: String? = null,
    @SerialName("push_env")
    val pushEnv: PushEnvironment? = null,
    @SerialName("push_enabled")
    val pushEnabled: Boolean,
    @SerialName("app_version")
    val appVersion: String? = null,
    @SerialName("os_version")
    val osVersion: String? = null,
    val timezone: String? = null,
    @SerialName("last_seen_at")
    val lastSeenAt: ApiInstant,
    @SerialName("invalidated_at")
    val invalidatedAt: ApiInstant? = null,
) {
    override fun toString(): String =
        "Device(id=$id, installId=$installId, platform=$platform, pushToken=${pushToken?.let { "…" + it.takeLast(4) }}, " +
            "pushEnabled=$pushEnabled, lastSeenAt=$lastSeenAt, invalidatedAt=$invalidatedAt)"
}
