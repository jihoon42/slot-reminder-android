package com.slotremind.app.features.settings

import com.slotremind.app.R
import com.slotremind.app.model.ApiFailure
import com.slotremind.app.model.LeadMinutes
import com.slotremind.app.model.ServerLocale
import com.slotremind.app.model.User
import com.slotremind.app.text.DurationUnit
import com.slotremind.app.text.DurationWidth
import com.slotremind.app.text.Formatters
import com.slotremind.app.text.Strings
import java.util.Locale

/**
 * The Settings tab's words (docs/app-ios.md §4, §8): how leads, languages and failed saves are said. Durations go
 * through [Formatters], sentences through [Strings]; nothing is put together by hand.
 */
object SettingsText {
    private val leadUnits = setOf(DurationUnit.DAYS, DurationUnit.HOURS, DurationUnit.MINUTES)

    /** "1 day", "2 hours", "15 minutes": one lead, as the picker's rows name it. */
    fun leadName(minutes: Int, formatters: Formatters): String =
        formatters.duration(minutes * 60L, leadUnits, DurationWidth.WIDE)

    /** "1 day, 1 hr, 15 min": the leads a settings row sums up, descending; "Off" when there are none. */
    fun leadsSummary(leads: List<Int>, strings: Strings, formatters: Formatters): String {
        if (leads.isEmpty()) return strings.get(R.string.off)
        val names = LeadMinutes.normalized(leads).map { formatters.duration(it * 60L, leadUnits, DurationWidth.ABBREVIATED) }
        return formatters.list(names)
    }

    /** Why a number of minutes could not be added, under the custom field. */
    fun inputIssueMessage(issue: LeadMinutes.InputIssue, strings: Strings): String = when (issue) {
        LeadMinutes.InputIssue.NOT_A_NUMBER -> strings.get(R.string.enter_a_number_of_minutes)
        LeadMinutes.InputIssue.OUT_OF_RANGE -> strings.get(R.string.between_1_and_10_080_minutes_a_week)
        LeadMinutes.InputIssue.ALREADY_THERE -> strings.get(R.string.this_reminder_is_already_on)
        LeadMinutes.InputIssue.TOO_MANY -> strings.get(R.string.at_most_10_reminders)
    }

    /**
     * The Campus row's value — the 42 campus id, all the spec carries of the campus — or null for an account without
     * one, whose row is left out: `campus_id` is optional in the spec's `User`, and `/me` leaves it out for the demo
     * account, whose campus is the seed's synthetic one and no 42 campus (server 054ef9f, 2026-10-17).
     */
    fun campus(user: User): String? = user.campusId?.toString()

    /** "Korean", "한국어": the language the server renders notifications in, named in the app's language. */
    fun languageName(locale: ServerLocale, displayLocale: Locale): String =
        Locale.forLanguageTag(locale.code).getDisplayLanguage(displayLocale).ifEmpty { locale.code }

    /** One line under a section whose change did not get through. */
    fun saveFailureMessage(failure: ApiFailure, strings: Strings): String = when (failure) {
        ApiFailure.Network -> strings.get(R.string.offline_this_change_was_not_saved)
        is ApiFailure.Validation -> strings.get(R.string.the_server_did_not_accept_this_change)
        else -> failure.message(strings)
    }
}
