package com.slotremind.app.features.widget

import com.slotremind.app.R
import com.slotremind.app.model.TimeRules
import com.slotremind.app.model.WidgetSnapshot
import com.slotremind.app.text.Formatters
import com.slotremind.app.text.Skeletons
import com.slotremind.app.text.Strings
import java.time.Instant
import java.time.ZoneId

/** The symbol at the head of the widget (design.md §4.4): the evaluation's, the slot window's, or the signed-out one. */
enum class WidgetSymbol { EVALUATION, SLOT_WINDOW, SIGNED_OUT }

/**
 * Everything the widget shows for one state, as words (docs/app-ios.md §4.1): the head's symbol and label, the
 * title, the detail line, and the day line over it when the detail is a time of day and the day is said apart.
 *
 * @property day the day on its own line over [detail] — "Oct 14" — for an evaluation a week or more away; null
 *   when the detail says the day itself ("Thu 2:00 PM · Eval") or has none.
 * @property hasConflict whether the conflict badge follows the detail.
 * @property detailDescription what a screen reader says for the detail line when the badge is there — the line and
 *   the badge's word, "Thu 2:00 PM · Eval, Conflict" (iOS's VoiceOver label "Conflict" on the badge); null when the
 *   line says it all.
 * @property link what a tap opens (`WidgetLink`).
 */
data class WidgetContent(
    val symbol: WidgetSymbol,
    val label: String,
    val title: String,
    val day: String?,
    val detail: String,
    val hasConflict: Boolean,
    val detailDescription: String?,
    val link: String,
)

/**
 * The widget's words (docs/app-ios.md §4.1, design.md §4.2): the times as the platform formats them in the display
 * zone, and the sentences of the three states. Nothing is put together by hand (app-ios.md §5.4, §8).
 */
object WidgetText {
    /** How far ahead a weekday alone names the day. From a week on the date is said: next Thursday is not "Thu". */
    const val WEEKDAY_DAYS = 7

    /**
     * When an evaluation begins: "Thu 2:00 PM" within the week, "Oct 14, 9:30 AM" beyond it. Where the latter is
     * too wide for the widget's line, [day] goes over [clock] (app-android.md §4 "위젯").
     */
    fun time(evaluation: WidgetSnapshot.Evaluation, now: Instant, zone: ZoneId, formatters: Formatters): String =
        if (isWithinWeek(evaluation, now, zone)) {
            formatters.date(Skeletons.WEEKDAY_SHORT_TIME, evaluation.beginAt, zone)
        } else {
            formatters.date(Skeletons.MONTH_DAY_TIME, evaluation.beginAt, zone)
        }

    /** The day of [time] alone: "Thu" within the week, "Oct 14" beyond it. */
    fun day(evaluation: WidgetSnapshot.Evaluation, now: Instant, zone: ZoneId, formatters: Formatters): String =
        if (isWithinWeek(evaluation, now, zone)) {
            formatters.date(Skeletons.WEEKDAY_SHORT, evaluation.beginAt, zone)
        } else {
            formatters.date(Skeletons.MONTH_DAY, evaluation.beginAt, zone)
        }

    /** The time of day of [time] alone: "2:00 PM". */
    fun clock(evaluation: WidgetSnapshot.Evaluation, zone: ZoneId, formatters: Formatters): String =
        formatters.date(Skeletons.TIME, evaluation.beginAt, zone)

    /** Whether `evaluation` begins before [WEEKDAY_DAYS] days from the start of today in `zone`. */
    fun isWithinWeek(evaluation: WidgetSnapshot.Evaluation, now: Instant, zone: ZoneId): Boolean {
        val today = TimeRules.startOfDay(now, zone)
        return evaluation.beginAt.isBefore(TimeRules.day(today, WEEKDAY_DAYS, zone))
    }

    /** An open window as a range: "Thu, 2:00 – 4:00 PM". Windows are within two days, so the weekday says it all. */
    fun range(window: WidgetSnapshot.SlotWindow, zone: ZoneId, formatters: Formatters): String =
        formatters.interval(Skeletons.WEEKDAY_SHORT_TIME, window.beginAt, window.endAt, zone)

    /** The grid's abbreviations (design.md §5.2): the detail line has no room for the whole word beside the time. */
    fun roleName(role: WidgetSnapshot.Role, strings: Strings): String = when (role) {
        WidgetSnapshot.Role.CORRECTOR -> strings.get(R.string.eval)
        WidgetSnapshot.Role.CORRECTED -> strings.get(R.string.def)
    }

    /**
     * What the widget shows for `state` at `now` (docs/app-ios.md §4.1): the next evaluation's project (or
     * "Evaluation") over "{when} · {role}" — "Now" once it has begun, the weekday and time within the week, and
     * beyond it the date on a line of its own over the time, since "Oct 14, 9:30 AM · Def" does not fit a small
     * widget's line in every language; the open windows as "{N} open slots" over the nearest one's range, or
     * "All clear" over why; or the invitation to sign in.
     */
    fun content(state: WidgetState, now: Instant, zone: ZoneId, strings: Strings, formatters: Formatters): WidgetContent {
        val link = WidgetLink.url(state, zone)
        return when (state) {
            WidgetState.SignedOut -> WidgetContent(
                symbol = WidgetSymbol.SIGNED_OUT,
                label = strings.get(R.string.not_signed_in),
                title = strings.get(R.string.sign_in),
                day = null,
                detail = strings.get(R.string.open_the_app_to_sign_in),
                hasConflict = false,
                detailDescription = null,
                link = link,
            )
            is WidgetState.Evaluation -> {
                val evaluation = state.evaluation
                val role = roleName(evaluation.role, strings)
                val day: String?
                val detail: String
                when {
                    state.isUnderWay -> {
                        day = null
                        detail = strings.get(R.string.two_apart, strings.get(R.string.now), role)
                    }
                    isWithinWeek(evaluation, now, zone) -> {
                        day = null
                        detail = strings.get(R.string.two_apart, time(evaluation, now, zone, formatters), role)
                    }
                    else -> {
                        day = day(evaluation, now, zone, formatters)
                        detail = strings.get(R.string.two_apart, clock(evaluation, zone, formatters), role)
                    }
                }
                WidgetContent(
                    symbol = WidgetSymbol.EVALUATION,
                    label = strings.get(R.string.next_evaluation),
                    title = evaluation.projectName ?: strings.get(R.string.evaluation),
                    day = day,
                    detail = detail,
                    hasConflict = evaluation.hasConflict,
                    detailDescription = if (evaluation.hasConflict) formatters.list(listOf(detail, strings.get(R.string.conflict))) else null,
                    link = link,
                )
            }
            is WidgetState.OpenSlots -> WidgetContent(
                symbol = WidgetSymbol.SLOT_WINDOW,
                label = strings.get(R.string.no_evaluation),
                title = if (state.count > 0) strings.plural(R.plurals.open_slots, state.count, state.count) else strings.get(R.string.all_clear),
                day = null,
                detail = state.next?.let { range(it, zone, formatters) } ?: strings.get(R.string.no_open_slots_in_the_next_two_days),
                hasConflict = false,
                detailDescription = null,
                link = link,
            )
        }
    }
}
