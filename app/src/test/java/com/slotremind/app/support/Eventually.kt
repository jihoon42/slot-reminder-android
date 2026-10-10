@file:OptIn(ExperimentalCoroutinesApi::class)

package com.slotremind.app.support

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.withContext

/**
 * Polls `condition` until it holds (iOS `eventually`): for state that arrives through a flow or a file written on
 * another thread. Runs what the test scheduler has at the current moment between polls — `advanceUntilIdle` stops
 * at background work, and the stores run in `backgroundScope` — and waits real time for the IO threads.
 */
suspend fun TestScope.eventually(timeoutMillis: Long = 2_000, condition: suspend () -> Boolean) {
    val deadline = System.currentTimeMillis() + timeoutMillis
    while (true) {
        runCurrent()
        if (condition()) return
        check(System.currentTimeMillis() < deadline) { "the condition did not hold within $timeoutMillis ms" }
        withContext(Dispatchers.IO) { Thread.sleep(5) }
    }
}
