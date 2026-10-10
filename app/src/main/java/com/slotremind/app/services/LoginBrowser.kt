package com.slotremind.app.services

/**
 * Opens the 42 login page (docs/app-android.md §5.1): a Custom Tab in the app, a stub in a test. The callback does
 * not come back through here — it arrives as an intent on `MainActivity`, which hands it to
 * `SessionStore.handleCallback`; a return without one is `SessionStore.browserReturned`.
 */
fun interface LoginBrowser {
    /** True when the browser was opened; false when there is none to open (the login then fails as `BrowserFailed`). */
    fun open(url: String): Boolean
}
