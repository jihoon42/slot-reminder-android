package com.slotremind.app.widget

import com.slotremind.app.features.widget.WidgetState
import com.slotremind.app.model.TimeRules
import com.slotremind.app.model.WidgetSnapshot
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * The widget's states with made-up content (iOS `WidgetSamples`, design.md §6): what `WidgetRenderTest` draws for
 * each state in light and dark, since a `RemoteViews` layout has no `@Preview`. Times hang on the hour after `now`,
 * so a picture is always ahead of the clock and at round times.
 */
object WidgetSamples {
    /** The user evaluates Philosophers in two hours, with nothing overlapping it. */
    fun evaluation(now: Instant, zone: ZoneId): WidgetState {
        val begin = hour(now, 2, zone)
        return WidgetState.Evaluation(
            WidgetSnapshot.Evaluation(1, "Philosophers", WidgetSnapshot.Role.CORRECTOR, begin, begin.plusSeconds(1800), hasConflict = false),
            isUnderWay = false,
        )
    }

    /** The user's minishell is being evaluated right now, over an event the server found. */
    fun evaluationUnderWay(now: Instant): WidgetState = WidgetState.Evaluation(
        WidgetSnapshot.Evaluation(2, "minishell", WidgetSnapshot.Role.CORRECTED, now.minusSeconds(600), now.plusSeconds(2100), hasConflict = true),
        isUnderWay = true,
    )

    /** The user's ft_transcendence is evaluated eight days on at half past nine: the date on a line over the time. */
    fun evaluationAWeekOn(now: Instant, zone: ZoneId): WidgetState {
        val begin = morning(now, 8, zone)
        return WidgetState.Evaluation(
            WidgetSnapshot.Evaluation(3, "ft_transcendence", WidgetSnapshot.Role.CORRECTED, begin, begin.plusSeconds(1800), hasConflict = false),
            isUnderWay = false,
        )
    }

    /** No evaluation; two windows left open, the nearer one in three hours. */
    fun openSlots(now: Instant, zone: ZoneId): WidgetState =
        WidgetState.OpenSlots(count = 2, next = WidgetSnapshot.SlotWindow(hour(now, 3, zone), hour(now, 5, zone)))

    /** No evaluation and nothing open: the reassuring state (design.md §1.4). */
    val noOpenSlots: WidgetState = WidgetState.OpenSlots(count = 0, next = null)

    val signedOut: WidgetState = WidgetState.SignedOut

    /** Every sample by the name its picture carries. */
    fun all(now: Instant, zone: ZoneId): List<Pair<String, WidgetState>> = listOf(
        "evaluation" to evaluation(now, zone),
        "evaluation-under-way" to evaluationUnderWay(now),
        "evaluation-a-week-on" to evaluationAWeekOn(now, zone),
        "open-slots" to openSlots(now, zone),
        "all-clear" to noOpenSlots,
        "signed-out" to signedOut,
    )

    /** Half past nine in the morning `daysOn` days after today, in the display zone. */
    private fun morning(now: Instant, daysOn: Int, zone: ZoneId): Instant =
        TimeRules.day(TimeRules.startOfDay(now, zone), daysOn, zone).atZone(zone).withHour(9).withMinute(30).toInstant()

    /** The start of the hour `offset` hours after the one `now` is in, in the display zone. */
    private fun hour(now: Instant, offset: Int, zone: ZoneId): Instant =
        now.atZone(zone).truncatedTo(ChronoUnit.HOURS).plusHours(offset.toLong()).toInstant()
}
