package com.slotremind.app.services

import com.slotremind.app.api.SlotRemindApi
import com.slotremind.app.api.apiCall
import com.slotremind.app.model.ApiFailure
import com.slotremind.app.model.Exam
import com.slotremind.app.model.ExamList
import com.slotremind.app.model.LogtimeMonth
import com.slotremind.app.model.TimeRules
import com.slotremind.app.model.User
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * What the Home tab shows (docs/app-ios.md §4 "Home", §6): this month's logtime and the exams the user is registered
 * for, read together when the tab is entered, pulled down, brought back to the foreground, or a push about an exam
 * arrives. The two calls go out at once and are waited for together; one failing does not take the other's answer
 * away, and what was loaded before stays through a failure. Nothing is kept on disk. 401s never reach this class:
 * the interceptor signs the session out and the call is simply abandoned.
 *
 * @param now the clock; tests pin it.
 * @param zone the display zone, where today begins for the exam range; `ZoneId.systemDefault()` in the app.
 */
class HomeStore(
    private val api: SlotRemindApi,
    private val now: () -> Instant = Instant::now,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) {
    /**
     * @property loadState [LoadState.Failed] when one of the two reads failed; [logtime] and [exams] are what was
     *   loaded, before or now.
     */
    data class State(
        val logtime: LogtimeMonth? = null,
        val exams: ExamList? = null,
        val loadState: LoadState = LoadState.Idle,
    ) {
        /**
         * The first load of this session is over, with or without an answer: a tapped exam notification waits for
         * this before it is resolved (docs/app-ios.md §5.3).
         */
        val isFirstLoadOver: Boolean
            get() = loadState is LoadState.Loaded || loadState is LoadState.Failed

        /** The exams read so far: what `Router` looks in before asking the server. */
        val examsOnHand: List<Exam>
            get() = exams?.items.orEmpty()
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    /** Bumped by [reset]; a load that outlives it drops its results. */
    private var generation = 0

    /** The exams read so far (`State.examsOnHand`), for the router. */
    val examsOnHand: List<Exam>
        get() = state.value.examsOnHand

    /** Both reads at once. A failure keeps what was loaded before; the session having expired leaves [LoadState.Idle]. */
    suspend fun load() {
        val generation = generation
        _state.update { it.copy(loadState = LoadState.Loading) }
        val (from, to) = examRange(now(), zone())
        val (logtime, exams) = coroutineScope {
            val logtime = async { apiCall { api.getLogtime() } }
            val exams = async { apiCall { api.listExams(from, to) } }
            logtime.await() to exams.await()
        }
        if (this.generation != generation) return
        // The logtime's failure is the one said when both fail: it was sent first.
        val failures = listOfNotNull(logtime.failureOrNull, exams.failureOrNull)
        _state.update { state ->
            state.copy(
                logtime = logtime.valueOrNull ?: state.logtime,
                exams = exams.valueOrNull ?: state.exams,
                loadState = when {
                    ApiFailure.SessionExpired in failures -> LoadState.Idle
                    failures.isNotEmpty() -> LoadState.Failed(failures.first())
                    else -> LoadState.Loaded
                },
            )
        }
    }

    /** The session's user changed (docs/app-ios.md §5.1): a logout or another account forgets what was loaded. */
    fun sessionUserChanged(previous: User?, current: User?) {
        if (previous != null && previous.id != current?.id) reset()
    }

    /** Signed out: forget everything. A load still running drops its results. */
    fun reset() {
        generation += 1
        _state.value = State()
    }

    companion object {
        /** How far ahead exams are asked for: as far as the server's mirror reaches (60 days), under the range cap. */
        const val EXAM_DAYS = 60

        /** `[today 00:00, +60 days)` in the display zone: the exams asked for. */
        fun examRange(now: Instant, zone: ZoneId): Pair<Instant, Instant> {
            val from = TimeRules.startOfDay(now, zone)
            return from to TimeRules.day(from, EXAM_DAYS, zone)
        }
    }
}
