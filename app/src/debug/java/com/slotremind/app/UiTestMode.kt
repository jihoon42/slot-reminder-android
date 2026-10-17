package com.slotremind.app

import android.app.Application
import android.os.Bundle
import com.slotremind.app.model.User
import com.slotremind.app.services.AgendaCache
import com.slotremind.app.services.AppLog
import com.slotremind.app.services.FakeServerInterceptor
import com.slotremind.app.services.InMemorySecretStore
import com.slotremind.app.services.SessionVault
import com.slotremind.app.services.UiTestOptions
import com.slotremind.app.services.UserProfileCache
import com.slotremind.app.services.WidgetSnapshotStore
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.CoroutineScope

/** The stores over the fake server, and the server itself for the tests that look at it. */
class UiTestDependencies(val dependencies: AppDependencies, val server: FakeServerInterceptor)

/**
 * The app against the fake server (docs/app-ios.md §9, app-android.md §3.2): nothing persists and nothing leaves
 * the process. The secret store is in memory, the profile in a throwaway DataStore file, the agenda cache in a
 * throwaway folder; `FakeServerInterceptor` answers every request. `uiTestSignedIn` starts with the student's
 * session and profile, as an earlier 42 login would have left them. Previews use it too.
 */
object UiTestMode {
    /** The launch intent's extras ask for the fake server; null when they do not. */
    fun make(application: Application, extras: Bundle?): AppDependencies? {
        val options = UiTestOptions.from(extras) ?: return null
        AppLog.info("uitest", "fake server: $options")
        return makeUiTesting(application.cacheDir, options, preferredLanguages = { AppDependencies.languageTags(application) }).dependencies
    }

    /**
     * @param cacheDir where the throwaway files go.
     * @param scope where the stores run; the app's main scope, a test's own.
     * @param now the fake server's start, and the stores' clock; tests pin it.
     */
    @Suppress("LongParameterList")
    fun makeUiTesting(
        cacheDir: File,
        options: UiTestOptions = UiTestOptions(),
        scope: CoroutineScope = AppDependencies.mainScope(),
        preferredLanguages: () -> List<String> = { listOf("en-US") },
        now: () -> Instant = Instant::now,
        zone: () -> ZoneId = ZoneId::systemDefault,
    ): UiTestDependencies {
        val server = FakeServerInterceptor(options, now(), zone(), clock = now)
        val secrets = InMemorySecretStore()
        var cachedProfile: User? = null
        if (options.startsSignedIn) {
            // As an earlier 42 login left things: the session in the secret store, the profile in the cache.
            secrets.write(
                SessionVault.SESSION_KEY,
                SessionVault.encoded(SessionVault.Credentials(FakeServerInterceptor.SESSION_TOKEN, FakeServerInterceptor.SESSION_EXPIRY)),
            )
            cachedProfile = server.student
        }
        val vault = SessionVault(secrets, now())
        val baseUrl = FakeServerInterceptor.BASE_URL
        val run = UUID.randomUUID().toString()
        val dependencies = AppDependencies.assemble(
            vault = vault,
            api = AppDependencies.apiOver(baseUrl, { vault.token }, { vault.markExpired(it) }, listOf(server)),
            // The one a replaced session is revoked with does not sign out on a 401.
            sessionApi = { token -> AppDependencies.apiOver(baseUrl, { token }, {}, listOf(server)) },
            profiles = UserProfileCache(AppDependencies.throwawayDataStore(File(cacheDir, "uitesting-$run.preferences_pb"))),
            cache = AgendaCache(File(cacheDir, "agenda-uitesting-$run")),
            // The widget's snapshot goes to a throwaway folder too, and no widget is drawn: nothing of a test or a
            // screenshot run reaches the home screen (docs/app-ios.md §4.1).
            widget = WidgetSnapshotStore(File(cacheDir, "widget-uitesting-$run"), refreshWidget = {}),
            baseUrl = baseUrl,
            scope = scope,
            preferredLanguages = preferredLanguages,
            cachedProfile = cachedProfile,
            now = now,
            zone = zone,
        )
        return UiTestDependencies(dependencies, server)
    }
}
