package com.slotremind.app.services

import com.slotremind.app.api.ApiResult
import com.slotremind.app.api.SlotRemindApi
import com.slotremind.app.api.apiCall
import com.slotremind.app.model.Agenda
import com.slotremind.app.model.AgendaItem
import com.slotremind.app.model.ApiFailure
import com.slotremind.app.model.InstantRange
import com.slotremind.app.model.RefreshOutcome
import com.slotremind.app.model.SyncState
import com.slotremind.app.model.SyncStatus
import com.slotremind.app.model.TimeRules
import com.slotremind.app.model.TimeZoneMismatch
import com.slotremind.app.model.User
import com.slotremind.app.model.WidgetSnapshot
import java.io.IOException
import java.time.DateTimeException
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The agenda as the screens see it (docs/app-ios.md §6): weeks keyed by their Monday 00:00 in the display zone,
 * loaded in one `getAgenda` call for last week, this week and the two after, shown from the disk cache first.
 *
 * Every refresh (launch, foreground, pull) asks the server for a 42 sync before reading the agenda (§5.2):
 * `requestSync`, and when the server says it moved the sync forward, `getSyncStatus` every two seconds until its
 * `last_success_at` has passed the one the request answered with — the worker has been through — or twenty
 * seconds are up; then `getAgenda`. Demo accounts have no sync. A sync requested less than a minute ago is not
 * repeated — the server would ignore it — and `getSyncStatus` is read instead, so a paused sync is still noticed.
 * Moving to another week in the grid only reads that week's agenda, and so does a push about the agenda; signing
 * in to 42 again reads the status and the agenda, and a change of the server's zone, of a timetable or of an
 * event reads the agenda again without the cache. 401s never reach this class: the interceptor signs the session
 * out and the call is simply abandoned.
 *
 * Loads run one after another (a mutex), never interleaved. [reset] bumps [generation]; a load that outlives it —
 * running, or still waiting its turn — drops its results.
 *
 * The home-screen widget follows the agenda on hand (docs/app-ios.md §4.1): after every read, from the cache or
 * the server, its snapshot is written beside the cache, and [reset] removes it.
 *
 * @param now the clock; tests pin it.
 * @param zone the display zone, read at every refresh; `ZoneId.systemDefault()` in the app.
 * @param widget where the widget's snapshot goes; null where there is no widget to feed (most tests).
 */
class AgendaStore(
    private val api: SlotRemindApi,
    private val cache: AgendaCache,
    private val now: () -> Instant = Instant::now,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
    private val widget: WidgetSnapshotStore? = null,
) {
    enum class Trigger {
        /** The session was just restored or created. */
        LAUNCH,

        /** The app came to the front. */
        FOREGROUND,

        /** The user pulled a list down; the sync is always requested. */
        PULL_TO_REFRESH,

        /** The user moved to another week in the grid: the agenda is read and the sync is left alone. */
        NAVIGATION,

        /**
         * The user signed in to 42 again from the paused-sync banner: the sync status and the agenda are read. No
         * sync is requested — the server put it back on its schedule itself when it took the login.
         */
        RELOGIN,

        /**
         * The server now schedules in another zone (`updateMe`): what was cached before is thrown away and the
         * agenda is read again; the sync is left alone.
         */
        SERVER_ZONE_CHANGED,

        /**
         * A timetable set, one of its classes or a personal event was written: the weeks it touches have other
         * items now, and the 42 items other conflicts. As after a change of zone, the cache goes and the agenda is
         * read again.
         */
        SCHEDULE_CHANGED,

        /**
         * A notification about the agenda arrived while the app was in front (docs/app-ios.md §5.3): the agenda is
         * read again and the sync is left alone — the server ran one to plan the notification.
         */
        PUSH,
        ;

        /** Whether what was cached before is no longer what the server would answer. */
        val discardsCache: Boolean
            get() = this == SERVER_ZONE_CHANGED || this == SCHEDULE_CHANGED
    }

    /**
     * What the screens read, as one value (app-android.md §6).
     *
     * @property weeks loaded weeks by Monday 00:00 in [zone]; items that cross a week boundary are in both weeks.
     * @property timeZoneMismatch set while the device and the server count time differently ([mismatch]); null
     *   when they agree or no user is loaded.
     * @property lastRefresh what the last refresh did about the sync; null before the first one.
     * @property zone the zone [weeks] is keyed in: the display zone as of the last refresh.
     */
    data class State(
        val weeks: Map<Instant, Agenda> = emptyMap(),
        val syncState: SyncState = SyncState.Unknown,
        val timeZoneMismatch: TimeZoneMismatch? = null,
        val lastRefresh: RefreshOutcome? = null,
        val isLoading: Boolean = false,
        val zone: ZoneId,
    ) {
        /**
         * Whether the first load of this session is over: something is on hand (from the cache or the server), or
         * the refresh ended empty-handed — the status line says why. What waits for the first agenda waits for
         * this (docs/app-ios.md §5.3): a tapped notification, and the one offer to turn notifications on.
         */
        val isFirstLoadOver: Boolean
            get() = weeks.isNotEmpty() || (!isLoading && lastRefresh != null)

        /** Every loaded item once, weeks in order and the server's order inside a week. */
        val allItems: List<AgendaItem>
            get() {
                val seen = HashSet<String>()
                return weeks.keys.sorted().flatMap { weeks.getValue(it).items }.filter { seen.add(it.key) }
            }
    }

    private val _state = MutableStateFlow(State(zone = zone()))
    val state: StateFlow<State> = _state.asStateFlow()

    private val loads = Mutex()
    private var userId: Long? = null
    private var lastSyncRequestAt: Instant? = null

    /** Bumped by [reset]; a load that outlives it drops its results. */
    private var generation = 0

    // ---------------------------------------------------------------- Reading

    /** Monday 00:00 of the week containing `now`, in the current display zone. */
    val currentWeekStart: Instant
        get() = TimeRules.weekStart(now(), state.value.zone)

    // ---------------------------------------------------------------- Loading

    /** The standard refresh: the four weeks around today. */
    suspend fun refresh(user: User, trigger: Trigger) {
        load(defaultWeekStarts(now(), zone()), user, trigger)
    }

    /**
     * Any Mondays (the week the user moved to in the grid, with [Trigger.NAVIGATION]), cache first, then one
     * `getAgenda` per run of consecutive weeks. Loads run one after another. A load that was asked for before a
     * [reset] does nothing once its turn comes: the person it was for is gone.
     */
    suspend fun load(weekStarts: List<Instant>, user: User, trigger: Trigger) {
        val generation = generation
        loads.withLock {
            if (this.generation != generation) return
            perform(weekStarts.sorted(), user, trigger, generation)
        }
    }

    /**
     * The server now expands this user's timetable in another zone (`updateMe`, docs/app-ios.md §2): every week on
     * hand is read again from the server, and nothing cached before the change is kept — its class occurrences
     * are at the old zone's times. When the server cannot be reached the weeks stay as they are and the state is
     * offline.
     */
    suspend fun reloadAfterServerZoneChange(user: User) {
        reloadDiscardingCache(user, Trigger.SERVER_ZONE_CHANGED)
    }

    /**
     * A timetable set, a class or a personal event was created, changed or deleted (docs/app-ios.md §6): classes
     * come and go in every week of their set's period, an event in the weeks it touches, and the server's
     * conflicts with them. The same reload as after a change of zone — nothing cached is kept, every week on hand
     * is read again — and no 42 sync is asked for: nothing changed on 42.
     */
    suspend fun reloadAfterScheduleChange(user: User) {
        reloadDiscardingCache(user, Trigger.SCHEDULE_CHANGED)
    }

    /** Every week on hand and the four around today, from the server. */
    private suspend fun reloadDiscardingCache(user: User, trigger: Trigger) {
        val weekStarts = (state.value.weeks.keys + defaultWeekStarts(now(), zone())).toList()
        load(weekStarts, user, trigger)
    }

    /**
     * The session's user changed (docs/app-ios.md §5.1): a login loads the agenda, a logout forgets it, and
     * another account taking over without a logout in between (signing in to 42 again as someone else) is both —
     * the first user's weeks and files go before the second user's are read. The same user with a refreshed
     * profile changes nothing.
     */
    suspend fun sessionUserChanged(previous: User?, current: User?) {
        when {
            previous == null && current != null -> refresh(current, Trigger.LAUNCH)
            previous != null && current == null -> reset()
            previous != null && current != null && previous.id != current.id -> {
                reset()
                refresh(current, Trigger.LAUNCH)
            }
        }
    }

    /** Signed out: forget the memory and the user's files. A load still running drops its results. */
    suspend fun reset() {
        generation += 1
        val departing = userId
        userId = null
        lastSyncRequestAt = null
        _state.update { State(zone = it.zone) }
        if (departing != null) cache.removeAll(departing)
        widget?.clear()
    }

    // ---------------------------------------------------------------- One load

    private suspend fun perform(weekStarts: List<Instant>, user: User, trigger: Trigger, generation: Int) {
        val zone = zone()
        _state.update { state ->
            var next = state
            if (zone != state.zone || userId != user.id) {
                // The keys changed meaning (or the person did): start over.
                next = State(zone = zone)
            }
            next.copy(timeZoneMismatch = mismatch(zone, user.timeZoneId, now()), isLoading = true)
        }
        if (userId != user.id) lastSyncRequestAt = null
        userId = user.id
        try {
            if (trigger.discardsCache) {
                cache.removeAll(user.id)
                if (this.generation != generation) return
            }
            restoreFromCache(weekStarts, user, zone, generation)
            if (this.generation != generation) return

            if (user.isDemo) {
                _state.update { it.copy(lastRefresh = RefreshOutcome.NotRequested) }
            } else {
                when (trigger) {
                    Trigger.LAUNCH, Trigger.FOREGROUND, Trigger.PULL_TO_REFRESH -> {
                        if (!requestSync(trigger, generation)) return
                    }
                    Trigger.RELOGIN -> {
                        _state.update { it.copy(lastRefresh = RefreshOutcome.NotRequested) }
                        if (readStatus(generation) == StatusRead.Abandoned) return
                    }
                    Trigger.NAVIGATION, Trigger.SERVER_ZONE_CHANGED, Trigger.SCHEDULE_CHANGED, Trigger.PUSH -> Unit
                }
            }

            for (run in consecutiveRuns(weekStarts, zone)) {
                if (!fetch(run, user, zone, generation)) return
            }
        } finally {
            if (this.generation == generation) _state.update { it.copy(isLoading = false) }
        }
    }

    /** The cached weeks go in together once they are all read: nothing sees half of them (`isFirstLoadOver`). */
    private suspend fun restoreFromCache(weekStarts: List<Instant>, user: User, zone: ZoneId, generation: Int) {
        val restored = linkedMapOf<Instant, Agenda>()
        for (start in weekStarts) {
            if (state.value.weeks.containsKey(start)) continue
            val cached = cache.load(user.id, start, zone) ?: continue
            if (this.generation != generation) return
            restored[start] = cached
        }
        if (restored.isEmpty()) return
        _state.update { state ->
            var syncState = state.syncState
            for (start in restored.keys.sorted()) {
                if (syncState == SyncState.Unknown) syncState = SyncState.Synced(restored.getValue(start).lastSyncAt)
            }
            state.copy(weeks = state.weeks + restored, syncState = syncState)
        }
        publishWidgetSnapshot()
    }

    /**
     * `requestSync`, or `getSyncStatus` when one was requested less than a minute ago. Returns false when the
     * session expired (or the store was reset) and nothing more should be done.
     */
    private suspend fun requestSync(trigger: Trigger, generation: Int): Boolean {
        val recentlyRequested = lastSyncRequestAt?.let { now().epochSecond - it.epochSecond < SYNC_REQUEST_INTERVAL_SECONDS } ?: false
        if (trigger != Trigger.PULL_TO_REFRESH && recentlyRequested) {
            _state.update { it.copy(lastRefresh = RefreshOutcome.NotRequested) }
            return readStatus(generation) != StatusRead.Abandoned
        }
        when (val result = apiCall { api.requestSync() }) {
            is ApiResult.Success -> {
                val status = result.value
                if (this.generation != generation) return false
                lastSyncRequestAt = now()
                _state.update { it.copy(lastRefresh = RefreshOutcome.Requested(status.requested)) }
                apply(status)
                AppLog.info("agenda", "sync requested=${status.requested} trigger=$trigger")
                if (status.requested && !waitForSync(status.lastSuccessAt, generation)) return false
            }
            is ApiResult.Failure -> {
                val failure = result.failure
                if (failure == ApiFailure.SessionExpired) return false
                if (this.generation != generation) return false
                _state.update { state ->
                    state.copy(
                        lastRefresh = RefreshOutcome.Failed(failure),
                        syncState = if (failure == ApiFailure.SyncPaused) SyncState.Paused(state.syncState.lastSyncAt) else state.syncState,
                    )
                }
                AppLog.info("agenda", if (failure == ApiFailure.SyncPaused) "sync paused (409)" else "sync request failed: $failure")
            }
        }
        return this.generation == generation
    }

    /**
     * A requested sync is running: `getSyncStatus` every [SYNC_POLL_INTERVAL_MILLIS] until its `last_success_at` is
     * past `previous` — the one the request answered with, from before the worker took it — or [SYNC_POLL_ATTEMPTS]
     * reads have gone by; the agenda is read after either. A paused status ends the wait at once (the banner says
     * so), and so does a status that cannot be read: the agenda call then says what the server is up to. Returns
     * false when the session expired and nothing more should be done.
     */
    private suspend fun waitForSync(previous: Instant?, generation: Int): Boolean {
        for (attempt in 1..SYNC_POLL_ATTEMPTS) {
            delay(SYNC_POLL_INTERVAL_MILLIS)
            if (this.generation != generation) return false
            when (val read = readStatus(generation)) {
                is StatusRead.Status -> {
                    if (read.status.pausedReason != null) {
                        AppLog.info("agenda", "sync paused while waiting (read $attempt)")
                        return true
                    }
                    val latest = read.status.lastSuccessAt
                    if (latest != null && (previous == null || latest.isAfter(previous))) {
                        AppLog.info("agenda", "sync finished (read $attempt)")
                        return true
                    }
                }
                StatusRead.Unavailable -> return true
                StatusRead.Abandoned -> return false
            }
        }
        AppLog.info("agenda", "sync still running after $SYNC_POLL_ATTEMPTS status reads")
        return true
    }

    private sealed interface StatusRead {
        data class Status(val status: SyncStatus) : StatusRead

        /** The demo 404, a transport failure, anything else: the agenda call decides the state. */
        data object Unavailable : StatusRead

        /** The session expired, or the store was reset meanwhile: nothing more should be done. */
        data object Abandoned : StatusRead
    }

    /** One `getSyncStatus`, applied to the state when it answers. */
    private suspend fun readStatus(generation: Int): StatusRead =
        when (val result = apiCall { api.getSyncStatus() }) {
            is ApiResult.Success -> {
                if (this.generation != generation) {
                    StatusRead.Abandoned
                } else {
                    apply(result.value)
                    StatusRead.Status(result.value)
                }
            }
            is ApiResult.Failure -> when {
                result.failure == ApiFailure.SessionExpired -> StatusRead.Abandoned
                this.generation != generation -> StatusRead.Abandoned
                else -> StatusRead.Unavailable
            }
        }

    /** A status from either sync call: paused when it says so, otherwise no longer paused. */
    private fun apply(status: SyncStatus) {
        _state.update { state ->
            when {
                status.pausedReason != null -> state.copy(syncState = SyncState.Paused(status.lastSuccessAt ?: state.syncState.lastSyncAt))
                state.syncState is SyncState.Paused -> state.copy(syncState = SyncState.Synced(status.lastSuccessAt ?: state.syncState.lastSyncAt))
                else -> state
            }
        }
    }

    /** One `getAgenda` for consecutive weeks, split into the weeks and cached. Returns false when the session expired. */
    private suspend fun fetch(run: List<Instant>, user: User, zone: ZoneId, generation: Int): Boolean {
        val first = run.firstOrNull() ?: return true
        val last = run.last()
        val from = first
        val to = TimeRules.weekRange(last, zone).end
        when (val result = apiCall { api.getAgenda(from, to) }) {
            is ApiResult.Success -> {
                val agenda = result.value
                if (this.generation != generation) return false
                // All the weeks of the answer at once, then the cache: nothing sees half of them.
                val slices = run.map { start -> start to slice(agenda, TimeRules.weekRange(start, zone)) }
                _state.update { state ->
                    val lastSyncAt = agenda.lastSyncAt
                    state.copy(
                        weeks = state.weeks + slices,
                        syncState = if (state.syncState is SyncState.Paused) SyncState.Paused(lastSyncAt) else SyncState.Synced(lastSyncAt),
                    )
                }
                publishWidgetSnapshot()
                if (this.generation != generation) return false
                for ((start, slice) in slices) {
                    try {
                        cache.save(slice, user.id, start, zone)
                    } catch (_: IOException) {
                        // The cache is a convenience: the screen has the weeks.
                    }
                    if (this.generation != generation) return false
                }
                cache.prune(user.id, currentWeekStart, zone)
                if (this.generation != generation) return false
                AppLog.info("agenda", "agenda loaded weeks=${run.size} items=${agenda.items.size}")
            }
            is ApiResult.Failure -> {
                val failure = result.failure
                if (failure == ApiFailure.SessionExpired) return false
                if (this.generation != generation) return false
                if (failure is ApiFailure.Validation) {
                    // Our own range was wrong: a programming error, not a state the user can act on.
                    AppLog.info("agenda", "agenda rejected the range (400)")
                } else {
                    markOffline(failure)
                }
            }
        }
        return true
    }

    // ---------------------------------------------------------------- The widget

    /**
     * The widget's snapshot of the agenda on hand (docs/app-ios.md §4.1): written after every read, from the cache or
     * the server; the store asks the widget to draw again. A write that fails is nothing to the app — the widget
     * keeps what it had.
     */
    private suspend fun publishWidgetSnapshot() {
        val widget = widget ?: return
        try {
            widget.write(WidgetSnapshot.of(state.value.allItems, now()))
        } catch (_: IOException) {
            // The widget keeps the snapshot it had.
        }
    }

    /** The agenda could not be loaded: keep what is shown and say so, unless the sync is paused (more actionable). */
    private fun markOffline(failure: ApiFailure) {
        _state.update { state ->
            if (state.syncState is SyncState.Paused) state else state.copy(syncState = SyncState.Offline(state.syncState.lastSyncAt))
        }
        AppLog.info("agenda", "agenda offline: $failure")
    }

    companion object {
        const val WEEKS_BEFORE = 1
        const val WEEKS_AFTER = 2

        /** How long a `requestSync` keeps the next refresh from requesting again. */
        const val SYNC_REQUEST_INTERVAL_SECONDS = 60L

        /**
         * How often the status is read while a requested sync runs, and how many reads at most (20 s): the worker
         * takes the request at its next tick (architecture.md §5.2: 3 s in production, 10 s by default) and a sync
         * takes a few seconds more, so an agenda read on a fixed delay mostly came back with the data from before it.
         */
        const val SYNC_POLL_INTERVAL_MILLIS = 2_000L
        const val SYNC_POLL_ATTEMPTS = 10

        /** The Mondays a refresh keeps warm around `now`: last week, this week and the two after (docs/app-ios.md §6). */
        fun defaultWeekStarts(now: Instant, zone: ZoneId): List<Instant> {
            val current = TimeRules.weekStart(now, zone)
            return (-WEEKS_BEFORE..WEEKS_AFTER).map { TimeRules.weekStart(current, it, zone) }
        }

        /**
         * Whether the device and the server count time differently right now (docs/app-ios.md §2): another zone,
         * and another offset from UTC at `now`. Seoul and Tokyo never differ; Phoenix and Denver do only while
         * Denver is on summer time. A server zone this device does not know is left alone.
         */
        fun mismatch(device: ZoneId, serverZoneId: String, now: Instant): TimeZoneMismatch? {
            val server = try {
                ZoneId.of(serverZoneId)
            } catch (_: DateTimeException) {
                return null
            }
            if (server.id == device.id) return null
            if (server.rules.getOffset(now) == device.rules.getOffset(now)) return null
            return TimeZoneMismatch(device = device, server = server)
        }

        /** Sorted Mondays grouped into runs where each week starts where the previous one ends. */
        fun consecutiveRuns(weekStarts: List<Instant>, zone: ZoneId): List<List<Instant>> {
            val runs = mutableListOf<MutableList<Instant>>()
            for (start in weekStarts.sorted()) {
                val last = runs.lastOrNull()?.last()
                when {
                    last != null && TimeRules.weekRange(last, zone).end == start -> runs.last().add(start)
                    last != start -> runs.add(mutableListOf(start))
                }
            }
            return runs
        }

        /** The part of a response that touches `range`, with `from`/`to` set to the range (what the cache checks). */
        fun slice(agenda: Agenda, range: InstantRange): Agenda = agenda.copy(
            from = range.start,
            to = range.end,
            items = agenda.items.filter { it.startsAt.isBefore(range.end) && it.endsAt.isAfter(range.start) },
        )
    }
}
