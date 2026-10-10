package com.slotremind.app.services

import android.util.Log

/**
 * The app's log (docs/app-android.md §9): tag `SlotRemind/<category>`, so `adb logcat -s SlotRemind` shows it all.
 * Nothing secret goes in — a token is named by its last four characters at most (CLAUDE.md). The sink can be
 * replaced; the default writes to logcat and, in a plain JVM where `android.util.Log` is a stub, to standard out.
 */
object AppLog {
    const val TAG = "SlotRemind"

    @Volatile
    var sink: (tag: String, message: String) -> Unit = { tag, message ->
        try {
            Log.i(tag, message)
        } catch (_: RuntimeException) {
            println("$tag: $message")
        }
    }

    fun info(category: String, message: String) {
        sink("$TAG/$category", message)
    }

    /** The last four characters of a token, the most a log ever says of one. */
    fun tail(token: String?): String = token?.takeLast(4)?.let { "…$it" } ?: "none"
}
