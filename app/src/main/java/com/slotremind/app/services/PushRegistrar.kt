package com.slotremind.app.services

import com.slotremind.app.api.SlotRemindApi
import com.slotremind.app.model.ApiFailure

/**
 * The server's record of this install (docs/app-ios.md §5.3, app-android.md §5.3), as the session store needs it:
 * removed before a logout or the account's deletion, and with the session being replaced when another account
 * takes over. The implementation — `registerDevice` with the FCM token, the one-hour rule — is step 5; until then
 * nothing is registered and the session store runs without one.
 */
interface PushRegistrar {
    /** A session was created or restored: the server is told about this install. */
    suspend fun sessionStarted()

    /** `unregisterDevice` with the session in use; the failure, when it failed. The next session registers again. */
    suspend fun unregister(): ApiFailure?

    /** `unregisterDevice` through another client: the one that still speaks with a session being replaced. */
    suspend fun unregister(api: SlotRemindApi): ApiFailure?
}
