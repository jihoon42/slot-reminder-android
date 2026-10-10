package com.slotremind.app.services

import android.os.Bundle

/**
 * How the app runs under the fake server (docs/app-ios.md §9, app-android.md §3.2), read from the launch intent's
 * extras: `adb shell am start … --ez uiTesting true --ez uiTestSignedIn true --es uiTestScenario paused`, and the
 * instrumented smoke test's intent.
 */
data class UiTestOptions(
    /** Start as after an earlier 42 login, so the tabs are reached without anyone tapping through a login. */
    val startsSignedIn: Boolean = false,
    val scenario: Scenario? = null,
    /** Make the one-time offer to turn notifications on (step 5); without it the fake install counts as asked. */
    val showsPushPrompt: Boolean = false,
    /** Start as if a notification of that kind had been tapped (step 5). */
    val openPush: String? = null,
) {
    /**
     * What the fake server does to the account of a 42 login: the states the Week tab's status line and banners
     * exist for, which nothing else can produce without a real server.
     */
    enum class Scenario(val wire: String) {
        /** The 42 sync is paused: asking for one is refused with 409 and its status says `token_invalid`. */
        PAUSED("paused"),

        /** The account's zone on the server is not the device's, and at another offset. */
        TIME_ZONE("timezone"),

        /** The server answers the first agenda and cannot be reached after that. */
        OFFLINE("offline"),
        ;

        companion object {
            fun fromWire(value: String?): Scenario? = entries.firstOrNull { it.wire == value }
        }
    }

    companion object {
        const val UI_TESTING = "uiTesting"
        const val SIGNED_IN = "uiTestSignedIn"
        const val SCENARIO = "uiTestScenario"
        const val PUSH_PROMPT = "uiTestPushPrompt"
        const val OPEN_PUSH = "uiTestOpenPush"

        /** The options of a launch intent; null when it does not ask for the fake server. */
        fun from(extras: Bundle?): UiTestOptions? {
            if (extras?.getBoolean(UI_TESTING, false) != true) return null
            return parse(
                signedIn = extras.getBoolean(SIGNED_IN, false),
                scenario = extras.getString(SCENARIO),
                pushPrompt = extras.getBoolean(PUSH_PROMPT, false),
                openPush = extras.getString(OPEN_PUSH),
            )
        }

        /** The options from their raw values (pure; what a JVM test checks). */
        fun parse(signedIn: Boolean, scenario: String?, pushPrompt: Boolean, openPush: String?): UiTestOptions =
            UiTestOptions(
                startsSignedIn = signedIn,
                scenario = Scenario.fromWire(scenario),
                showsPushPrompt = pushPrompt,
                openPush = openPush?.takeIf { it.isNotEmpty() },
            )
    }
}
