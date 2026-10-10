package com.slotremind.app.services

import com.slotremind.app.api.ApiResult
import com.slotremind.app.api.SlotRemindApi
import com.slotremind.app.api.apiCall
import com.slotremind.app.api.apiCallNoBody
import com.slotremind.app.model.ApiFailure
import com.slotremind.app.model.PersonalEvent
import com.slotremind.app.model.PersonalEventInput
import com.slotremind.app.model.User
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Writes personal events (docs/app-ios.md §6). Events live in the agenda and nowhere else, so nothing is kept
 * here: a write goes to the server and, when it has answered, the agenda is read again behind the screen — the
 * editor does not wait for it. A 404 on a change means the event is gone: the agenda is read again so that the
 * grid drops it. 401s never reach this class: the interceptor signs the session out and the call is abandoned.
 *
 * @param agenda the store whose weeks show the events; it reloads after a write.
 */
class EventStore(
    private val api: SlotRemindApi,
    private val agenda: AgendaStore,
    private val scope: CoroutineScope,
) {
    /** The agenda reload the last write started. The screens do not wait for it; tests do. */
    var agendaReload: Job? = null
        private set

    /** Bumped by [reset]; a write that outlives it changes nothing. */
    private var generation = 0

    /** `createEvent`: the whole event, answered with what the server stored. */
    suspend fun create(input: PersonalEventInput, user: User): ApiResult<PersonalEvent> =
        write(user) { apiCall { api.createEvent(input) } }

    /** `updateEvent`: the whole event again — the server replaces every field. */
    suspend fun update(id: Long, input: PersonalEventInput, user: User): ApiResult<PersonalEvent> =
        write(user) { apiCall { api.updateEvent(id, input) } }

    /** `deleteEvent`. null when the event is gone — also when the server no longer had it, which is what was asked for. */
    suspend fun delete(id: Long, user: User): ApiFailure? =
        when (val result = write(user) { apiCallNoBody { api.deleteEvent(id) } }) {
            is ApiResult.Success -> null
            is ApiResult.Failure -> result.failure.takeUnless { it == ApiFailure.NotFound }
        }

    /**
     * The session's user changed (docs/app-ios.md §5.1): a logout or another account drops what a running write
     * would do. There is no list to forget.
     */
    fun sessionUserChanged(previous: User?, current: User?) {
        if (previous != null && previous.id != current?.id) reset()
    }

    /** Signed out: a write still running changes nothing when it comes back. */
    fun reset() {
        generation += 1
    }

    /**
     * Runs a write; the agenda is read again when the server stored the change, and when it answered that the
     * event is gone. A write that outlives a logout changes nothing and answers [ApiFailure.SessionExpired].
     */
    private suspend fun <T> write(user: User, call: suspend () -> ApiResult<T>): ApiResult<T> {
        val generation = generation
        val result = call()
        if (this.generation != generation) return ApiResult.Failure(ApiFailure.SessionExpired)
        val reload = result is ApiResult.Success || (result as ApiResult.Failure).failure == ApiFailure.NotFound
        if (reload) agendaReload = scope.launch { agenda.reloadAfterScheduleChange(user) }
        return result
    }
}
