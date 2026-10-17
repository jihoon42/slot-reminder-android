package com.slotremind.app.model

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonUnquotedLiteral
import kotlinx.serialization.json.jsonPrimitive

/** An instant as the iOS snapshot writes a `Date` (`secondsSince1970`): epoch seconds, with a fraction when there is one. */
typealias EpochSeconds = @Serializable(with = EpochSecondsSerializer::class) Instant

/**
 * What the home-screen widget draws from, as the app leaves it on disk (docs/app-ios.md §4.1, app-android.md §4
 * "위젯"): the evaluations ahead, the open slot windows of the next two days and when the agenda they come from was
 * read. The widget reads nothing else — no token, no network — and no snapshot at all means nobody is signed in.
 * The same JSON as the iOS app's (`WidgetSnapshot.swift`): the Swift property names as keys, instants as epoch
 * seconds, a missing project left out. A model of its own, apart from the agenda's: the file's shape must not move
 * when the API's types do. The module's `Evaluation` and `SlotWindow` are the agenda's; the nested ones are this file's.
 */
@Serializable
data class WidgetSnapshot(
    /** When the app read the agenda this comes from. */
    val refreshedAt: EpochSeconds,
    /** The scheduled evaluations that had not ended at [refreshedAt], by start, at most [EVALUATION_LIMIT]. */
    val evaluations: List<Evaluation>,
    /** The open slot windows that had not ended at [refreshedAt] and begin within [SLOT_HORIZON] of it, by start. */
    val slotWindows: List<SlotWindow>,
) {
    /** A scheduled evaluation, as much of it as the widget says. */
    @Serializable
    data class Evaluation(
        val id: Long,
        /** The project's name; null until the server knows it — the widget then says "Evaluation". */
        val projectName: String? = null,
        val role: Role,
        val beginAt: EpochSeconds,
        val endAt: EpochSeconds,
        /** The server found a weekly event or an event overlapping it. */
        val hasConflict: Boolean,
    )

    /** The user's side of an evaluation, on the wire as the API spells it. */
    @Serializable
    enum class Role {
        /** The user evaluates someone else. */
        @SerialName("corrector")
        CORRECTOR,

        /** The user is being evaluated. */
        @SerialName("corrected")
        CORRECTED,
        ;

        companion object {
            fun of(role: com.slotremind.app.model.Evaluation.Role): Role = when (role) {
                com.slotremind.app.model.Evaluation.Role.CORRECTOR -> CORRECTOR
                com.slotremind.app.model.Evaluation.Role.CORRECTED -> CORRECTED
            }
        }
    }

    /** An open, unbooked slot window — a run of 15-minute chunks the user opened on the intra. */
    @Serializable
    data class SlotWindow(val beginAt: EpochSeconds, val endAt: EpochSeconds) {
        /**
         * What can still be booked at `now`, as the app shows it (docs/app-ios.md §4): a chunk that has begun cannot
         * be, so the window starts at the quarter hour at or after `now` on the wall clock of `zone`, and is null
         * once it ends by then. A window in the future is returned as it is.
         */
        fun remaining(now: Instant, zone: ZoneId): SlotWindow? {
            val cut = TimeRules.quarterHourCeiling(now, zone)
            if (!endAt.isAfter(cut)) return null
            return if (beginAt.isBefore(cut)) SlotWindow(cut, endAt) else this
        }
    }

    companion object {
        /** Part of the file name, so a change to what is stored starts from no snapshot. */
        const val FORMAT_VERSION = 1

        /** How far ahead of the read the open slot windows reach. */
        val SLOT_HORIZON: Duration = Duration.ofHours(48)

        /** How many evaluations at most: the agenda on hand spans four weeks and a student has a handful in them. */
        const val EVALUATION_LIMIT = 20

        /**
         * The snapshot of the agenda on hand at `now` (docs/app-ios.md §4.1): the scheduled evaluations that have
         * not ended, by start and at most [EVALUATION_LIMIT]; the open slot windows that have not ended and begin
         * within [SLOT_HORIZON], by start. Windows go in whole — the widget cuts a window under way to what remains
         * of it at the moment it draws, as the app does.
         */
        fun of(items: List<AgendaItem>, now: Instant): WidgetSnapshot {
            val horizon = now.plus(SLOT_HORIZON)
            val evaluations = items.filterIsInstance<com.slotremind.app.model.Evaluation>()
                .filter { it.status == com.slotremind.app.model.Evaluation.Status.SCHEDULED && it.endAt.isAfter(now) }
                .map {
                    Evaluation(
                        id = it.id,
                        projectName = it.project?.name,
                        role = Role.of(it.role),
                        beginAt = it.beginAt,
                        endAt = it.endAt,
                        hasConflict = it.hasConflict,
                    )
                }
                .sortedWith(compareBy({ it.beginAt }, { it.id }))
                .take(EVALUATION_LIMIT)
            val slotWindows = items.filterIsInstance<com.slotremind.app.model.SlotWindow>()
                .filter { it.endAt.isAfter(now) && it.beginAt.isBefore(horizon) }
                .map { SlotWindow(it.beginAt, it.endAt) }
                .sortedWith(compareBy({ it.beginAt }, { it.endAt }))
            return WidgetSnapshot(refreshedAt = now, evaluations = evaluations, slotWindows = slotWindows)
        }

        /** The snapshot as the file holds it. */
        fun toJson(snapshot: WidgetSnapshot): String = WidgetJson.encodeToString(serializer(), snapshot)

        /** [toJson] read back; null for text that is not a snapshot. */
        fun fromJson(text: String): WidgetSnapshot? = try {
            WidgetJson.decodeFromString(serializer(), text)
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}

/** The snapshot's JSON: keys this app does not know are ignored, a null project is left out, as Swift leaves it. */
private val WidgetJson: Json = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
}

/**
 * Epoch seconds as a plain decimal — `1791342000`, `1791345600.5` — which is what Swift's `secondsSince1970`
 * writes and reads, exact to the nanosecond either way. Written as a literal rather than a `Double`, which Kotlin
 * would spell `1.791342E9`.
 */
@OptIn(ExperimentalSerializationApi::class)
object EpochSecondsSerializer : KSerializer<Instant> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("EpochSeconds", PrimitiveKind.DOUBLE)

    override fun serialize(encoder: Encoder, value: Instant) {
        val seconds = BigDecimal.valueOf(value.epochSecond).add(BigDecimal.valueOf(value.nano.toLong(), 9)).stripTrailingZeros()
        val literal = seconds.toPlainString()
        val json = encoder as? JsonEncoder
        if (json != null) json.encodeJsonElement(JsonUnquotedLiteral(literal)) else encoder.encodeDouble(literal.toDouble())
    }

    override fun deserialize(decoder: Decoder): Instant {
        val json = decoder as? JsonDecoder ?: return ofSeconds(BigDecimal.valueOf(decoder.decodeDouble()))
        val primitive = json.decodeJsonElement().jsonPrimitive
        if (primitive.isString) throw SerializationException("not epoch seconds: ${primitive.content}")
        val seconds = try {
            BigDecimal(primitive.content)
        } catch (_: NumberFormatException) {
            throw SerializationException("not epoch seconds: ${primitive.content}")
        }
        return ofSeconds(seconds)
    }

    private fun ofSeconds(seconds: BigDecimal): Instant {
        val whole = seconds.setScale(0, RoundingMode.FLOOR)
        val nanos = seconds.subtract(whole).movePointRight(9).setScale(0, RoundingMode.HALF_UP).toLong()
        return Instant.ofEpochSecond(whole.toLong(), nanos)
    }
}
