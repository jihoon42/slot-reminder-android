package com.slotremind.app.services

import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.slotremind.app.model.ReloginOutcome
import com.slotremind.app.model.User
import com.slotremind.app.model.signedInUser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * What iOS does in `RootView` (docs/app-ios.md §5.1, §5.2), without a view: every return to the foreground
 * refreshes the session, brings the server's language in line with the device's (§8), refreshes the agenda and
 * reads the Home tab again once it has been read; leaving for the background sends a settings change that is still
 * waiting; a login that completes loads the agenda, a logout forgets the agenda, the timetables, the settings, the
 * feeds, the history, the Home tab and a running event write, and another account taking the session over is both.
 * Signing in to 42 again as the same account reads the sync status and the agenda (`RELOGIN`). The screens only
 * draw.
 *
 * It listens to `ProcessLifecycleOwner` ([attach]): `ON_START` is the foreground, `ON_STOP` the background
 * (app-android.md §3.2). The Custom Tab of a login is another activity, so the app goes through both while the
 * user is on the 42 page; the stores are built for that (`SessionStore`). Both hooks also have the home-screen
 * widget drawn again (app-android.md §4 "위젯"): it has no timeline, so the moments the user is about to see it —
 * leaving the app — and may have left it stale — coming back — are when it is told the time.
 *
 * @param widget the widget's snapshot store, drawn again at the foreground and the background; null in most tests.
 */
class SyncCoordinator(
    private val session: SessionStore,
    private val agenda: AgendaStore,
    private val timetables: TimetableStore,
    private val events: EventStore,
    private val settings: SettingsStore,
    private val feeds: FeedStore,
    private val notifications: NotificationHistoryStore,
    private val home: HomeStore,
    private val widget: WidgetSnapshotStore?,
    private val scope: CoroutineScope,
) : DefaultLifecycleObserver {
    init {
        scope.launch {
            var previous: User? = session.state.value.signedInUser
            session.state.map { it.signedInUser }.distinctUntilChanged().drop(1).collect { current ->
                userChanged(previous, current)
                previous = current
            }
        }
        scope.launch {
            session.reloginOutcome.collect { outcome ->
                if (outcome is ReloginOutcome.Renewed) agenda.refresh(outcome.user, AgendaStore.Trigger.RELOGIN)
            }
        }
    }

    fun attach(lifecycle: Lifecycle) {
        lifecycle.addObserver(this)
    }

    override fun onStart(owner: LifecycleOwner) {
        foregrounded()
    }

    override fun onStop(owner: LifecycleOwner) {
        backgrounded()
    }

    /** The app came to the front (or was started): the widget, the session, the language, the agenda, and the Home tab if it has been read. */
    fun foregrounded() {
        widget?.refresh()
        scope.launch {
            session.refresh()
            session.syncLocale()
        }
        // The cached profile is enough to start loading; `refresh()` only confirms it.
        session.state.value.signedInUser?.let { user ->
            scope.launch { agenda.refresh(user, AgendaStore.Trigger.FOREGROUND) }
            // The Home tab reads itself when it is entered; once it has, every return to the front reads it again.
            if (home.state.value.loadState != LoadState.Idle) scope.launch { home.load() }
        }
    }

    /** The app left the front: a settings change still waiting goes out now, and the widget is drawn for this moment. */
    fun backgrounded() {
        widget?.refresh()
        scope.launch { settings.flush() }
    }

    private fun userChanged(previous: User?, current: User?) {
        timetables.sessionUserChanged(previous, current)
        events.sessionUserChanged(previous, current)
        settings.sessionUserChanged(previous, current)
        feeds.sessionUserChanged(previous, current)
        notifications.sessionUserChanged(previous, current)
        home.sessionUserChanged(previous, current)
        scope.launch { agenda.sessionUserChanged(previous, current) }
        // A login, or another account: the server's language follows this device's (§8).
        if (current != null && previous?.id != current.id) {
            scope.launch { session.syncLocale() }
        }
    }
}
