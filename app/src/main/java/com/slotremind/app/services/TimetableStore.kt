package com.slotremind.app.services

import com.slotremind.app.api.ApiResult
import com.slotremind.app.api.SlotRemindApi
import com.slotremind.app.api.apiCall
import com.slotremind.app.api.apiCallNoBody
import com.slotremind.app.model.ApiFailure
import com.slotremind.app.model.Timetable
import com.slotremind.app.model.TimetableInput
import com.slotremind.app.model.TimetableItem
import com.slotremind.app.model.TimetableItemInput
import com.slotremind.app.model.User
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Where a list stands against the server: the shape every list store has (docs/app-ios.md §6). */
sealed interface LoadState {
    /** Nothing has been asked for yet. */
    data object Idle : LoadState

    data object Loading : LoadState

    data object Loaded : LoadState

    /** The last load failed; what was loaded before, if anything, is still on hand. */
    data class Failed(val failure: ApiFailure) : LoadState
}

/**
 * The timetable sets and their classes as the Timetable tab shows and edits them (docs/app-ios.md §6).
 *
 * Nothing is kept on disk: the list is read from the server when the tab is entered and when it is pulled down.
 * A write answers as soon as the server has, with what the server stored, and the list changes with it. Classes
 * are in every week of their set's period, so a write that changes any also has the agenda read again, behind the
 * screen — the editor does not wait for it. A 404 means the list was out of date: it is read again.
 * 401s never reach this class: the interceptor signs the session out and the call is simply abandoned.
 *
 * @param agenda the store whose weeks show the classes; it reloads after a write.
 * @param scope where the agenda reload runs (the app's main scope).
 */
class TimetableStore(
    private val api: SlotRemindApi,
    private val agenda: AgendaStore,
    private val scope: CoroutineScope,
) {
    /** @property sets in the server's order: by first day, then by id. */
    data class State(
        val sets: List<Timetable> = emptyList(),
        val loadState: LoadState = LoadState.Idle,
    ) {
        fun set(id: Long): Timetable? = sets.firstOrNull { it.id == id }
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    /** The agenda reload the last write started. The screens do not wait for it; tests do. */
    var agendaReload: Job? = null
        private set

    /** Bumped by [reset]; a call that outlives it drops its result. */
    private var generation = 0

    // ---------------------------------------------------------------- Loading

    /** `listTimetables`: every set with its classes. A failure keeps what was loaded before. */
    suspend fun load() {
        val generation = generation
        _state.update { it.copy(loadState = LoadState.Loading) }
        val result = apiCall { api.listTimetables() }
        if (this.generation != generation) return
        _state.update { state ->
            when (result) {
                is ApiResult.Success -> state.copy(sets = result.value, loadState = LoadState.Loaded)
                is ApiResult.Failure -> state.copy(loadState = loadFailure(result.failure))
            }
        }
    }

    /**
     * The session's user changed (docs/app-ios.md §5.1): a logout or another account forgets the list. Nothing is
     * loaded here — the tab reads the list when it is entered.
     */
    fun sessionUserChanged(previous: User?, current: User?) {
        if (previous != null && previous.id != current?.id) reset()
    }

    /** Signed out: forget the list. A call still running drops its result. */
    fun reset() {
        generation += 1
        _state.value = State()
    }

    // ---------------------------------------------------------------- Sets

    /** `createTimetable`. A new set has no classes, so no week changes and the agenda is left alone. */
    suspend fun createSet(input: TimetableInput): ApiResult<Timetable> =
        write(reloadingAgendaFor = null, call = { apiCall { api.createTimetable(input) } }, apply = ::upsert)

    /** `updateTimetable`: the name and the period, all three every time (the server replaces them all). */
    suspend fun updateSet(id: Long, input: TimetableInput, user: User): ApiResult<Timetable> =
        write(reloadingAgendaFor = user, call = { apiCall { api.updateTimetable(id, input) } }, apply = ::upsert)

    /**
     * `deleteTimetable`: the set and its classes. null when it is gone — also when the server no longer had it,
     * which is what was asked for; the list is read again then.
     */
    suspend fun deleteSet(id: Long, user: User): ApiFailure? {
        val result = write(
            reloadingAgendaFor = user,
            call = { apiCallNoBody { api.deleteTimetable(id) }.map { id } },
            apply = { gone -> _state.update { state -> state.copy(sets = state.sets.filter { it.id != gone }) } },
        )
        return deletionFailure(result)
    }

    // ---------------------------------------------------------------- Classes

    /**
     * `createTimetableItem` when `id` is null, `replaceTimetableItem` otherwise: the whole class with all its
     * cells either way. [ApiFailure.Overlap] names the cell the server could not place.
     */
    suspend fun saveItem(input: TimetableItemInput, id: Long?, timetableId: Long, user: User): ApiResult<TimetableItem> =
        write(
            reloadingAgendaFor = user,
            call = {
                if (id == null) {
                    apiCall { api.createTimetableItem(timetableId, input) }
                } else {
                    apiCall { api.replaceTimetableItem(timetableId, id, input) }
                }
            },
            apply = { item -> upsert(item, replacing = id) },
        )

    /** `deleteTimetableItem`. null when the class is gone, as for [deleteSet]. */
    suspend fun deleteItem(id: Long, timetableId: Long, user: User): ApiFailure? {
        val result = write(
            reloadingAgendaFor = user,
            call = { apiCallNoBody { api.deleteTimetableItem(timetableId, id) }.map { id } },
            apply = { gone -> updateItems(timetableId) { items -> items.filter { it.id != gone } } },
        )
        return deletionFailure(result)
    }

    // ---------------------------------------------------------------- One write

    /**
     * Runs a write and applies what it came to: the list takes the server's answer, and the agenda is read again
     * when `user` is given. A 404 means the list no longer matched the server, so both are read again. A write
     * that outlives a logout changes nothing and answers [ApiFailure.SessionExpired].
     */
    private suspend fun <T> write(
        reloadingAgendaFor: User?,
        call: suspend () -> ApiResult<T>,
        apply: (T) -> Unit,
    ): ApiResult<T> {
        val generation = generation
        val result = call()
        if (this.generation != generation) return ApiResult.Failure(ApiFailure.SessionExpired)
        when (result) {
            is ApiResult.Success -> {
                apply(result.value)
                reloadAgenda(reloadingAgendaFor)
            }
            is ApiResult.Failure -> if (result.failure == ApiFailure.NotFound) {
                load()
                reloadAgenda(reloadingAgendaFor)
            }
        }
        return result
    }

    /** A deletion that found nothing to delete has nothing left to do either. */
    private fun deletionFailure(result: ApiResult<Long>): ApiFailure? = when (result) {
        is ApiResult.Success -> null
        is ApiResult.Failure -> result.failure.takeUnless { it == ApiFailure.NotFound }
    }

    private fun reloadAgenda(user: User?) {
        if (user == null) return
        agendaReload = scope.launch { agenda.reloadAfterScheduleChange(user) }
    }

    // ---------------------------------------------------------------- The list after a write

    private fun upsert(set: Timetable) {
        _state.update { state ->
            state.copy(sets = (state.sets.filter { it.id != set.id } + set).sortedWith(compareBy({ it.validFrom }, { it.id })))
        }
    }

    /** The class the server answered with takes the place of the one that was sent, if one was. */
    private fun upsert(item: TimetableItem, replacing: Long?) {
        updateItems(item.timetableId) { items ->
            (items.filter { it.id != item.id && it.id != replacing } + item).sortedBy { it.id }
        }
    }

    private fun updateItems(timetableId: Long, change: (List<TimetableItem>) -> List<TimetableItem>) {
        _state.update { state ->
            state.copy(sets = state.sets.map { set -> if (set.id == timetableId) set.copy(items = change(set.items)) else set })
        }
    }

    companion object {
        /** A 401 is the interceptor's: the store changes nothing and goes back to idle (`reset()` is on its way). */
        fun loadFailure(failure: ApiFailure): LoadState =
            if (failure == ApiFailure.SessionExpired) LoadState.Idle else LoadState.Failed(failure)
    }
}
