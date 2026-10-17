package com.slotremind.app.services

import com.slotremind.app.api.ApiResult
import com.slotremind.app.api.SlotRemindApi
import com.slotremind.app.api.apiCall
import com.slotremind.app.model.AgendaItem
import com.slotremind.app.model.ApiFailure
import com.slotremind.app.model.Evaluation
import com.slotremind.app.model.Exam
import com.slotremind.app.model.PushRoute
import com.slotremind.app.model.SlotWindow
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/**
 * Where a deep link leads (docs/app-ios.md §4, §12-1). A notification names an evaluation by id and nothing more —
 * a row of the history, a push in step 5 — and there is no call for one evaluation, so it is looked for in the
 * agenda on hand first and then on the server, in the month after the notification was due (the evaluation it
 * announces is ahead of it, and 42 books at most a few weeks out). Cancelled evaluations are asked for too: the
 * notification of a cancellation should open the evaluation it is about, which the agenda no longer has. A slot
 * reminder names its window by the range it had when the reminder was planned; the window overlapping that range
 * is opened from the agenda on hand only, as what remains of it now (`SlotWindow.remaining`). An exam (1.1) is
 * looked for among the exams the Home tab has on hand, then on the server the same way as an evaluation. [resolve]
 * is the one path for all of them: a route (`PushRoute`) in, what to show out.
 *
 * @param examsOnHand the exams the Home tab has loaded (`HomeStore.examsOnHand`), looked in before the server.
 * @param now the clock, for what remains of a slot window; tests pin it.
 * @param zone the display zone, where the quarter hours of the cut are; `ZoneId.systemDefault()` in the app.
 */
class Router(
    private val api: SlotRemindApi,
    private val agenda: AgendaStore,
    private val examsOnHand: () -> List<Exam> = { emptyList() },
    private val now: () -> Instant = Instant::now,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) {
    /** What a route leads to (docs/app-ios.md §5.3). */
    sealed interface Resolution {
        /** The item's detail sheet, in its week. */
        data class Item(val item: AgendaItem) : Resolution

        /** The exam's detail sheet, on the Home tab (1.1). */
        data class Exam(val exam: com.slotremind.app.model.Exam) : Resolution

        /** The evaluation or exam is not on the server any more (or never was in the month after the notification). */
        data object NotFound : Resolution

        data class Failed(val failure: ApiFailure) : Resolution

        /** A window the agenda no longer has, or nothing of which can be booked: the week of the time, scrolled to it. */
        data class Time(val instant: Instant) : Resolution

        /** The week with the day in it, at the first scroll position. */
        data class Week(val dayStart: Instant) : Resolution

        /** Sign in to 42 again, as from the paused-sync banner. */
        data object Login : Resolution

        /** Nothing beyond the Week tab. */
        data object WeekTab : Resolution
    }

    /**
     * Where a route leads: the one path a tapped push and a tapped history row take (docs/app-ios.md §4, §5.3).
     * `anchor` is when the notification was due — now for a push, `scheduled_for` for a row — and bounds the
     * server lookup of an evaluation.
     */
    suspend fun resolve(route: PushRoute, anchor: Instant): Resolution = when (route) {
        is PushRoute.Evaluation -> when (val result = evaluation(route.id, anchor)) {
            is ApiResult.Success -> Resolution.Item(result.value)
            is ApiResult.Failure -> if (result.failure == ApiFailure.NotFound) Resolution.NotFound else Resolution.Failed(result.failure)
        }
        is PushRoute.SlotWindow -> slotWindow(route.begin, route.end)?.let { Resolution.Item(it) } ?: Resolution.Time(route.begin)
        is PushRoute.Exam -> when (val result = exam(route.id, anchor)) {
            is ApiResult.Success -> Resolution.Exam(result.value)
            is ApiResult.Failure -> if (result.failure == ApiFailure.NotFound) Resolution.NotFound else Resolution.Failed(result.failure)
        }
        is PushRoute.Day -> Resolution.Week(route.date.atStartOfDay(zone()).toInstant())
        PushRoute.Login -> Resolution.Login
        PushRoute.Week -> Resolution.WeekTab
    }

    /** The evaluation a notification is about. [ApiFailure.NotFound] when the server has no such evaluation in the window. */
    suspend fun evaluation(id: Long, anchor: Instant): ApiResult<Evaluation> {
        evaluation(id, agenda.state.value.allItems)?.let { return ApiResult.Success(it, 0) }
        return when (val result = apiCall { api.listEvaluations(anchor.minus(LOOK_BEHIND), anchor.plus(LOOK_AHEAD), includeCancelled = true) }) {
            is ApiResult.Success -> result.value.firstOrNull { it.id == id }?.let { ApiResult.Success(it, result.status) }
                ?: ApiResult.Failure(ApiFailure.NotFound)
            is ApiResult.Failure -> result
        }
    }

    /**
     * The exam a notification is about (1.1): among the exams on hand, else on the server in the same window as an
     * evaluation — the exam it announces is ahead of it. [ApiFailure.NotFound] when the server has no such exam there.
     */
    suspend fun exam(id: Long, anchor: Instant): ApiResult<Exam> {
        examsOnHand().firstOrNull { it.id == id }?.let { return ApiResult.Success(it, 0) }
        return when (val result = apiCall { api.listExams(anchor.minus(LOOK_BEHIND), anchor.plus(LOOK_AHEAD)) }) {
            is ApiResult.Success -> result.value.items.firstOrNull { it.id == id }?.let { ApiResult.Success(it, result.status) }
                ?: ApiResult.Failure(ApiFailure.NotFound)
            is ApiResult.Failure -> result
        }
    }

    /**
     * What remains now of the open slot window a slot reminder is about — the one in the agenda on hand that
     * overlaps the reminder's `[begin, end)`. null when the agenda has no such window (it was booked or closed) or
     * nothing of it can still be booked. Nothing is asked of the server.
     */
    fun slotWindow(begin: Instant, end: Instant?): SlotWindow? =
        remainingSlotWindow(begin, end, agenda.state.value.allItems, now(), zone())

    companion object {
        /** How far around the notification's time the server is asked, when the agenda does not have the evaluation. */
        val LOOK_BEHIND: Duration = Duration.ofDays(1)
        val LOOK_AHEAD: Duration = Duration.ofDays(30)

        /** [slotWindow] cut to what remains of it at `now` (`SlotWindow.remaining`). */
        fun remainingSlotWindow(begin: Instant, end: Instant?, items: List<AgendaItem>, now: Instant, zone: ZoneId): SlotWindow? =
            slotWindow(begin, end, items)?.remaining(now, zone)

        /**
         * The slot window among `items` that overlaps `[begin, end)` — the range a reminder carries — and starts
         * first when several do. A window is matched by overlap, not by its start: the agenda's copy may begin
         * later than the reminder's (a chunk that has begun is cut away, or the intra shortened it) or have been
         * merged with a neighbour. Without `end` the range is the reminder's first chunk.
         */
        fun slotWindow(begin: Instant, end: Instant?, items: List<AgendaItem>): SlotWindow? {
            val rangeEnd = end ?: begin.plusSeconds(SlotWindow.CHUNK_SECONDS.toLong())
            var found: SlotWindow? = null
            for (item in items) {
                if (item !is SlotWindow) continue
                if (!item.beginAt.isBefore(rangeEnd) || !item.endAt.isAfter(begin)) continue
                val earlier = found
                if (earlier != null && !earlier.beginAt.isAfter(item.beginAt)) continue
                found = item
            }
            return found
        }

        /** The evaluation with `id` among agenda items, if it is there. */
        fun evaluation(id: Long, items: List<AgendaItem>): Evaluation? =
            items.firstOrNull { it is Evaluation && it.id == id } as Evaluation?
    }
}
