package com.slotremind.app

import android.app.Application
import android.os.Bundle

/** The fake server exists in Debug only (docs/app-android.md §3.2): a release build never runs against it. */
object UiTestMode {
    @Suppress("UNUSED_PARAMETER")
    fun make(application: Application, extras: Bundle?): AppDependencies? = null
}
