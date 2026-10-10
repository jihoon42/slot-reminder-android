package com.slotremind.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.time.Instant
import kotlinx.coroutines.delay

/**
 * The current time, updated on every minute while the screen is started: iOS's `TimelineView(.everyMinute)`. A
 * `State` rather than a value so that only what reads it — the current-time line, the status line, today's circle
 * — is redrawn each minute, not the seven columns of blocks (app-android.md §7).
 *
 * @param clock the source; previews pass a fixed moment.
 */
@Composable
fun rememberNow(clock: () -> Instant = Instant::now): State<Instant> {
    val now = remember { mutableStateOf(clock()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, clock) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val current = clock()
                now.value = current
                // Up to the next whole minute, and a little past it so the minute has turned when the clock is read.
                val millisIntoMinute = current.toEpochMilli() % MINUTE_MILLIS
                delay(MINUTE_MILLIS - millisIntoMinute + 50)
            }
        }
    }
    return now
}

private const val MINUTE_MILLIS = 60_000L
