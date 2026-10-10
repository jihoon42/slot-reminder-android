package com.slotremind.app.services

import android.content.ActivityNotFoundException
import android.content.Context
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.net.toUri

/**
 * The 42 login page in a Custom Tab (docs/app-android.md §2, §5.1), from the activity's context so that the tab
 * sits in the app's task — the `slotreminder://auth` redirect then lands on the same `MainActivity`. No browser at
 * all (a profile without one) is a `BrowserFailed` login.
 */
class CustomTabsBrowser(private val context: Context) : LoginBrowser {
    override fun open(url: String): Boolean =
        try {
            CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(context, url.toUri())
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
}
