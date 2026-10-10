package com.slotremind.app.services

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.slotremind.app.Fixtures
import com.slotremind.app.model.User
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The profile cache (docs/app-ios.md §5.1): a round trip through DataStore, and nothing when there is no user. */
class UserProfileCacheTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val scopes = mutableListOf<CoroutineScope>()

    @After
    fun stop() {
        scopes.forEach { it.cancel() }
    }

    /** One DataStore per scope: two over one file at once is an error, so a second instance comes after the first's scope ends. */
    private fun cache(file: File = File(folder.root, "session.preferences_pb")): UserProfileCache {
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob()).also { scopes += it }
        return UserProfileCache(PreferenceDataStoreFactory.create(scope = scope) { file })
    }

    @Test
    fun roundTripsTheProfileAndForgetsIt() = runTest {
        val user: User = Fixtures.decode("me")
        val cache = cache()
        assertNull(cache.load())
        cache.save(user)
        assertEquals(user, cache.load())
        cache.save(null)
        assertNull(cache.load())
        cache.save(user)
        scopes.removeAt(scopes.lastIndex).cancel()
        assertEquals("the same file, another instance", user, cache().load())
    }

    @Test
    fun restoresTheProfileBlockingWhenTheVaultHasASessionAndForgetsItWhenItHasNot() = runTest {
        val cache = cache()
        val user: User = Fixtures.decode("me")
        cache.save(user)
        assertEquals(user, cache.restoreBlocking(SessionVault.Restored.Active(user.createdAt)))
        assertNull(cache.restoreBlocking(SessionVault.Restored.Expired))
        assertNull("the stale profile is gone", cache.load())
        cache.save(user)
        assertNull(cache.restoreBlocking(SessionVault.Restored.None))
        assertNull(cache.load())
    }
}
