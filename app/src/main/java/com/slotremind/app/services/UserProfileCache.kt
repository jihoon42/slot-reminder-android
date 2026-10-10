package com.slotremind.app.services

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.slotremind.app.api.ApiJson
import com.slotremind.app.model.User
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.SerializationException

/**
 * The last profile the server gave us, so a relaunch shows the signed-in app before `getMe` answers
 * (docs/app-ios.md §5.1). Not a secret — login, time zone, locale; the token stays in the `SecretStore`. A
 * `DataStore<Preferences>` (app-android.md §2), one key, the `User` as JSON.
 */
class UserProfileCache(private val store: DataStore<Preferences>) {
    suspend fun load(): User? =
        store.data.first()[KEY]?.let { text ->
            try {
                ApiJson.decodeFromString(User.serializer(), text)
            } catch (_: SerializationException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            }
        }

    /**
     * The one read at start-up, before anything is drawn (`AppDependencies`): the profile when the vault restored a
     * session, and nothing — the stale profile gone — when it did not (docs/app-ios.md §5.1). A small file, once.
     */
    fun restoreBlocking(restored: SessionVault.Restored): User? = runBlocking {
        if (restored is SessionVault.Restored.Active) {
            load()
        } else {
            save(null)
            null
        }
    }

    suspend fun save(user: User?) {
        store.edit { preferences ->
            if (user == null) preferences.remove(KEY) else preferences[KEY] = ApiJson.encodeToString(User.serializer(), user)
        }
    }

    companion object {
        val KEY = stringPreferencesKey("session.user")
    }
}
