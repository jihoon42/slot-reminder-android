package com.slotremind.app.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/**
 * The user's notification settings (docs/app-ios.md §4): the spec's `NotificationSettings`. The server replaces
 * the whole row on every PUT and reads a missing boolean as false, so this is what is sent, whole, after every
 * change — never a field on its own. The leads are read and written in the server's form (descending, unique).
 */
@Serializable
data class NotificationSettings(
    /** Minutes before an evaluation begins, descending and without repeats ([LeadMinutes.normalized]). */
    @SerialName("eval_reminder_leads")
    val evaluationLeads: @Serializable(with = LeadsSerializer::class) List<Int>,
    /** Minutes before an open, unbooked slot window begins. */
    @SerialName("slot_reminder_leads")
    val slotLeads: @Serializable(with = LeadsSerializer::class) List<Int>,
    @SerialName("notify_eval_created")
    val notifyEvaluationCreated: Boolean,
    @SerialName("notify_eval_cancelled")
    val notifyEvaluationCancelled: Boolean,
    @SerialName("notify_conflict")
    val notifyConflict: Boolean,
    /** The minute of the day the daily summary goes out, in the server's zone (`User.timeZoneId`); null when off. */
    @SerialName("daily_digest_minute")
    val dailyDigestMinute: Int? = null,
    /** null when there are none. */
    @SerialName("quiet_hours")
    val quietHours: QuietHours? = null,
) {
    /** The same settings in the form the server stores: leads descending and unique. */
    val normalized: NotificationSettings
        get() = copy(
            evaluationLeads = LeadMinutes.normalized(evaluationLeads),
            slotLeads = LeadMinutes.normalized(slotLeads),
        )

    companion object {
        /**
         * What a new account has (data-model.md §3): a day, an hour and a quarter of an hour before an evaluation,
         * half an hour before an open slot, every kind on, no summary, no quiet hours.
         */
        val defaults = NotificationSettings(
            evaluationLeads = listOf(1440, 60, 15),
            slotLeads = listOf(30),
            notifyEvaluationCreated = true,
            notifyEvaluationCancelled = true,
            notifyConflict = true,
            dailyDigestMinute = null,
            quietHours = null,
        )
    }
}

/** Reminder leads as the server keeps them, both ways: descending and unique. */
object LeadsSerializer : KSerializer<List<Int>> {
    private val delegate = ListSerializer(Int.serializer())

    override val descriptor: SerialDescriptor = delegate.descriptor

    override fun deserialize(decoder: Decoder): List<Int> = LeadMinutes.normalized(delegate.deserialize(decoder))

    override fun serialize(encoder: Encoder, value: List<Int>) {
        delegate.serialize(encoder, LeadMinutes.normalized(value))
    }
}

/**
 * A span of the day the server holds non-urgent notifications back in (data-model.md §6): local minutes of the
 * server's zone, and it may run past midnight — 23:00 to 08:00 is 1380 → 480. Reminders ignore it.
 */
@Serializable
data class QuietHours(
    @SerialName("start_minute")
    val startMinute: Int,
    @SerialName("end_minute")
    val endMinute: Int,
) {
    /** The span ends on the next day. */
    val crossesMidnight: Boolean
        get() = endMinute < startMinute

    /** What the server takes: both minutes in the day, and not the same one — "omit quiet_hours to turn it off". */
    val isValid: Boolean
        get() = startMinute in MINUTE_RANGE && endMinute in MINUTE_RANGE && startMinute != endMinute

    companion object {
        val MINUTE_RANGE = 0 until TimeRules.MINUTES_PER_DAY

        /** 23:00 – 08:00, what the switch turns on. */
        val STANDARD = QuietHours(startMinute = 1380, endMinute = 480)
    }
}

/**
 * The rules the server keeps for reminder leads (`notifications.go`): minutes between one and a week, at most ten,
 * stored descending without repeats. The picker offers presets and takes any other number of minutes.
 */
object LeadMinutes {
    val RANGE = 1..10080
    const val MAX_COUNT = 10

    /** A day, two hours, an hour, half an hour, a quarter of an hour: the picker's rows. */
    val PRESETS = listOf(1440, 120, 60, 30, 15)

    /** Why a number of minutes the user typed cannot be added. */
    enum class InputIssue { NOT_A_NUMBER, OUT_OF_RANGE, ALREADY_THERE, TOO_MANY }

    /** What the custom field's text came to. */
    sealed interface Parsed {
        data class Accepted(val minutes: Int) : Parsed

        data class Rejected(val issue: InputIssue) : Parsed
    }

    /** Unique and descending, as the server stores them. */
    fun normalized(leads: List<Int>): List<Int> = leads.toSet().sortedDescending()

    /** `leads` with `lead` added or, when it is there, taken away; normalized. */
    fun toggling(lead: Int, leads: List<Int>): List<Int> =
        if (lead in leads) normalized(leads.filter { it != lead }) else normalized(leads + lead)

    /** The leads of `leads` that are not presets, descending: the picker's "custom" rows. */
    fun custom(leads: List<Int>): List<Int> = normalized(leads.filter { it !in PRESETS })

    /** What the user typed into the custom field, as a lead that can be added to `leads`. */
    fun parse(text: String, addingTo: List<Int>): Parsed {
        val minutes = text.trim().toIntOrNull() ?: return Parsed.Rejected(InputIssue.NOT_A_NUMBER)
        if (minutes !in RANGE) return Parsed.Rejected(InputIssue.OUT_OF_RANGE)
        if (minutes in addingTo) return Parsed.Rejected(InputIssue.ALREADY_THERE)
        if (addingTo.size >= MAX_COUNT) return Parsed.Rejected(InputIssue.TOO_MANY)
        return Parsed.Accepted(minutes)
    }
}
