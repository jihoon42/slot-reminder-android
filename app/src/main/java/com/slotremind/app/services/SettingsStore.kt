package com.slotremind.app.services

import com.slotremind.app.api.ApiResult
import com.slotremind.app.api.SlotRemindApi
import com.slotremind.app.api.apiCall
import com.slotremind.app.model.ApiFailure
import com.slotremind.app.model.NotificationSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The notification settings as the Settings tab shows and changes them (docs/app-ios.md §4, §6).
 *
 * A change is applied to the screen at once and sent shortly after — changes made within half a second go in one
 * PUT, and every PUT carries the whole object, because the server replaces the row and reads a missing boolean as
 * false. The server's answer, the canonical form (leads descending, unique), becomes what is shown. A save that
 * fails puts the last saved values back and says what went wrong under the sections the change came from; with no
 * network the same, with its own line. 401s never reach this class: the interceptor signs the session out.
 *
 * @param saveDelayMillis how long changes are collected before one PUT; tests shorten it.
 */
class SettingsStore(
    private val api: SlotRemindApi,
    private val scope: CoroutineScope,
    private val saveDelayMillis: Long = SAVE_DELAY_MILLIS,
) {
    /** The parts of the screen a change can come from; a failed save is reported under them. */
    enum class Section { EVALUATION_LEADS, SLOT_LEADS, KINDS, DAILY_DIGEST, QUIET_HOURS }

    /** A save that did not get through: what went wrong, and the sections whose changes it carried. */
    data class SaveFailure(val failure: ApiFailure, val sections: Set<Section>)

    /**
     * @property settings what the screen shows: the server's settings with the user's latest changes applied; null
     *   until loaded.
     * @property isSaving a change is waiting to be sent or on its way.
     */
    data class State(
        val settings: NotificationSettings? = null,
        val loadState: LoadState = LoadState.Idle,
        val isSaving: Boolean = false,
        val saveFailure: SaveFailure? = null,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    /** What the server last confirmed: where a failed save goes back to. */
    private var lastSaved: NotificationSettings? = null

    /** The sections changed since the last save was sent. */
    private var pendingSections: Set<Section> = emptySet()
    private var scheduledSave: Job? = null
    private val saves = Mutex()

    /** Bumped by [reset]; a call that outlives it drops its result. */
    private var generation = 0

    // ---------------------------------------------------------------- Loading

    /** `getNotificationSettings`. What the user changed but has not saved yet is not overwritten. */
    suspend fun load() {
        val generation = generation
        _state.update { it.copy(loadState = LoadState.Loading) }
        val result = apiCall { api.getNotificationSettings() }
        if (this.generation != generation) return
        when (result) {
            is ApiResult.Success -> {
                lastSaved = result.value
                _state.update { state ->
                    state.copy(settings = if (pendingSections.isEmpty()) result.value else state.settings, loadState = LoadState.Loaded)
                }
            }
            is ApiResult.Failure -> _state.update { it.copy(loadState = TimetableStore.loadFailure(result.failure)) }
        }
    }

    // ---------------------------------------------------------------- Changing

    /**
     * One change from the screen: shown at once, saved after the delay together with whatever else changes in that
     * time. Nothing happens before the settings are loaded.
     */
    fun update(section: Section, change: (NotificationSettings) -> NotificationSettings) {
        val current = state.value.settings ?: return
        pendingSections = pendingSections + section
        _state.update { it.copy(settings = change(current).normalized, saveFailure = null, isSaving = true) }
        scheduledSave?.cancel()
        val generation = generation
        scheduledSave = scope.launch {
            delay(saveDelayMillis)
            if (this@SettingsStore.generation == generation) save()
        }
    }

    /**
     * Sends what is unsaved without waiting for the delay (the screen is left, the app goes to the background), and
     * returns once nothing is on its way. The scheduled save is left to run its course: a save already under way
     * must not lose its answer, and one whose delay ends later finds nothing left to send.
     */
    suspend fun flush() {
        save()
    }

    /** One PUT with the whole object, after any save still running. Saves never interleave. */
    private suspend fun save() {
        saves.withLock { performSave() }
    }

    private suspend fun performSave() {
        val sent = state.value.settings
        if (sent == null || pendingSections.isEmpty()) {
            _state.update { it.copy(isSaving = false) }
            return
        }
        val sections = pendingSections
        pendingSections = emptySet()
        val generation = generation
        val result = apiCall { api.updateNotificationSettings(sent) }
        if (this.generation != generation) return
        when (result) {
            is ApiResult.Success -> {
                lastSaved = result.value
                _state.update { state ->
                    // A change made while the save was out is kept and goes with the next one.
                    state.copy(settings = if (pendingSections.isEmpty()) result.value else state.settings, saveFailure = null)
                }
            }
            is ApiResult.Failure -> if (result.failure != ApiFailure.SessionExpired) {
                _state.update { state ->
                    state.copy(
                        saveFailure = SaveFailure(result.failure, sections),
                        settings = if (pendingSections.isEmpty()) lastSaved ?: state.settings else state.settings,
                    )
                }
            }
        }
        _state.update { it.copy(isSaving = pendingSections.isNotEmpty()) }
    }

    // ---------------------------------------------------------------- Session

    /**
     * The session's user changed (docs/app-ios.md §5.1): a logout or another account forgets the settings. Nothing
     * is loaded here — the tab reads them when it is entered.
     */
    fun sessionUserChanged(previous: com.slotremind.app.model.User?, current: com.slotremind.app.model.User?) {
        if (previous != null && previous.id != current?.id) reset()
    }

    /** Signed out: forget everything. A call still running drops its result. */
    fun reset() {
        generation += 1
        scheduledSave?.cancel()
        scheduledSave = null
        lastSaved = null
        pendingSections = emptySet()
        _state.value = State()
    }

    companion object {
        /** How long after the last change the save goes out. */
        const val SAVE_DELAY_MILLIS = 500L
    }
}
