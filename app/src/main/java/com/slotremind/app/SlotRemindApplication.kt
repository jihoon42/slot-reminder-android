package com.slotremind.app

import android.app.Application
import android.content.Intent
import androidx.lifecycle.ProcessLifecycleOwner

/**
 * Owns the one [AppDependencies] for the process (docs/app-android.md §2, §6). They are made when the first
 * activity asks for them, with that activity's launch intent: under Debug, the `uiTesting` extras put the fake
 * server in place of the network (`UiTestMode`, app-android.md §3.2). From then on every activity gets the same set.
 */
class SlotRemindApplication : Application() {
    private var dependencies: AppDependencies? = null

    @Synchronized
    fun dependencies(launchIntent: Intent?): AppDependencies =
        dependencies ?: create(launchIntent).also { dependencies = it }

    private fun create(launchIntent: Intent?): AppDependencies {
        val made = UiTestMode.make(this, launchIntent?.extras) ?: AppDependencies.make(this)
        made.coordinator.attach(ProcessLifecycleOwner.get().lifecycle)
        return made
    }
}
