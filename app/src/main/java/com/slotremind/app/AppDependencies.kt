package com.slotremind.app

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import com.slotremind.app.api.ApiClientFactory
import com.slotremind.app.api.AuthInterceptor
import com.slotremind.app.api.SlotRemindApi
import com.slotremind.app.model.LoginLink
import com.slotremind.app.model.User
import com.slotremind.app.services.AgendaCache
import com.slotremind.app.services.AgendaStore
import com.slotremind.app.services.AndroidKeyProvider
import com.slotremind.app.services.AppConfiguration
import com.slotremind.app.services.BannerDismissals
import com.slotremind.app.services.EncryptedFileSecretStore
import com.slotremind.app.services.EventStore
import com.slotremind.app.services.FeedStore
import com.slotremind.app.services.HomeStore
import com.slotremind.app.services.NotificationHistoryStore
import com.slotremind.app.services.PushCoordinator
import com.slotremind.app.services.Router
import com.slotremind.app.services.SessionStore
import com.slotremind.app.services.SessionVault
import com.slotremind.app.services.SettingsStore
import com.slotremind.app.services.SyncCoordinator
import com.slotremind.app.services.TimetableStore
import com.slotremind.app.services.UserProfileCache
import com.slotremind.app.services.WidgetSnapshotStore
import com.slotremind.app.widget.SlotRemindWidget
import java.io.File
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.Interceptor

/**
 * The stores wired together (docs/app-android.md §2, §6): one of each, made once by [SlotRemindApplication] and
 * handed to the screens through `LocalDependencies`. Everything talks to the same API client; the coordinator
 * ties the session to the rest and to the process lifecycle.
 *
 * [make] is the live app: the server from `BuildConfig`, the Keystore-encrypted secret store, DataStore, the agenda
 * cache and the widget's snapshot in `filesDir`. The Debug fake server builds its own set with [assemble] (`UiTestMode`).
 *
 * @property apiBaseUrl what the Settings tab shows as the server.
 */
class AppDependencies(
    val session: SessionStore,
    val agenda: AgendaStore,
    val timetables: TimetableStore,
    val events: EventStore,
    val settings: SettingsStore,
    val feeds: FeedStore,
    val notifications: NotificationHistoryStore,
    val home: HomeStore,
    val router: Router,
    /** Where a deep link — the widget's, a notification's in step 5 — waits for its tab. */
    val push: PushCoordinator,
    val banners: BannerDismissals,
    val coordinator: SyncCoordinator,
    val scope: CoroutineScope,
    val apiBaseUrl: String,
) {
    companion object {
        /** The scope the stores run in: the main thread, one failure not ending the others. */
        fun mainScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

        /** The live app, against `API_BASE_URL`. */
        fun make(context: Context, scope: CoroutineScope = mainScope()): AppDependencies {
            val baseUrl = AppConfiguration.apiBaseUrl
            val secrets = EncryptedFileSecretStore(File(context.filesDir, "secrets"), AndroidKeyProvider())
            val vault = SessionVault(secrets)
            val dataStore = PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + SupervisorJob())) {
                context.preferencesDataStoreFile("session")
            }
            return assemble(
                vault = vault,
                api = ApiClientFactory.make(baseUrl, AuthInterceptor({ vault.token }, { vault.markExpired(it) })),
                sessionApi = { token -> ApiClientFactory.make(baseUrl, AuthInterceptor({ token }, {})) },
                profiles = UserProfileCache(dataStore),
                cache = AgendaCache.inFilesDir(context.filesDir),
                // The widget is drawn again after every write (app-android.md §4 "위젯").
                widget = WidgetSnapshotStore.inFilesDir(context.filesDir) { SlotRemindWidget.refresh(context) },
                baseUrl = baseUrl,
                scope = scope,
                preferredLanguages = { languageTags(context) },
            )
        }

        /**
         * The stores around a vault, a client and the two caches. The profile is restored here, once, blocking —
         * before anything is drawn, so that a relaunch shows the signed-in app at once (docs/app-ios.md §5.1).
         *
         * @param widget where the agenda store leaves the widget's snapshot; null where there is no widget to feed.
         */
        @Suppress("LongParameterList")
        fun assemble(
            vault: SessionVault,
            api: SlotRemindApi,
            sessionApi: (token: String) -> SlotRemindApi,
            profiles: UserProfileCache,
            cache: AgendaCache,
            widget: WidgetSnapshotStore? = null,
            baseUrl: String,
            scope: CoroutineScope,
            preferredLanguages: () -> List<String>,
            cachedProfile: User? = profiles.restoreBlocking(vault.restored),
            now: () -> Instant = Instant::now,
            zone: () -> ZoneId = ZoneId::systemDefault,
        ): AppDependencies {
            val session = SessionStore(
                vault = vault,
                api = api,
                profiles = profiles,
                loginUrl = LoginLink.start(baseUrl),
                scope = scope,
                cachedProfile = cachedProfile,
                sessionApi = sessionApi,
                preferredLanguages = preferredLanguages,
                now = now,
            )
            val agenda = AgendaStore(api, cache, now, zone, widget)
            val timetables = TimetableStore(api, agenda, scope)
            val events = EventStore(api, agenda, scope)
            val settings = SettingsStore(api, scope)
            val feeds = FeedStore(api)
            val notifications = NotificationHistoryStore(api)
            val home = HomeStore(api, now, zone)
            val coordinator = SyncCoordinator(session, agenda, timetables, events, settings, feeds, notifications, home, widget, scope)
            return AppDependencies(
                session = session,
                agenda = agenda,
                timetables = timetables,
                events = events,
                settings = settings,
                feeds = feeds,
                notifications = notifications,
                home = home,
                router = Router(api, agenda, examsOnHand = { home.examsOnHand }, now = now, zone = zone),
                push = PushCoordinator(),
                banners = BannerDismissals(),
                coordinator = coordinator,
                scope = scope,
                apiBaseUrl = baseUrl,
            )
        }

        /** The app's languages as tags, first preferred first (the per-app language on Android 13+ included). */
        fun languageTags(context: Context): List<String> {
            val locales = context.resources.configuration.locales
            return (0 until locales.size()).map { locales[it].toLanguageTag() }
        }

        /** A DataStore over a throwaway file, for the debug fake server. */
        fun throwawayDataStore(file: File): DataStore<Preferences> {
            file.delete()
            return PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + SupervisorJob())) { file }
        }

        /** The live client over `interceptors`, when the debug fake server stands in for the network. */
        fun apiOver(baseUrl: String, token: () -> String?, onUnauthorized: (String) -> Unit, interceptors: List<Interceptor>): SlotRemindApi =
            ApiClientFactory.make(baseUrl, AuthInterceptor(token, onUnauthorized), interceptors)
    }
}
