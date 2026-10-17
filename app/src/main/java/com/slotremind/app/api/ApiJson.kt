package com.slotremind.app.api

import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json

/**
 * How the API's JSON is read and written (docs/app-android.md §2, §6): the `model/` types are the serialization
 * types, keys are named property by property, keys this app does not know are ignored so a newer server does not
 * break it, and `type` tells the agenda items apart (the spec's discriminator).
 *
 * Nulls go the server's way (Go's `omitempty`): a key the server leaves out reads as null, and a null is never
 * written — an input leaves it out. A non-null default is still written, so `all_day: false` is always said and a
 * feed sends every flag.
 */
val ApiJson: Json = Json {
    ignoreUnknownKeys = true
    classDiscriminator = "type"
    explicitNulls = false
    encodeDefaults = true
}

/**
 * An RFC 3339 instant as the server writes one — `2026-10-07T03:00:00Z`, with or without fractional seconds, any
 * offset; null for anything else. `ISO_OFFSET_DATE_TIME` reads all of them, so no lenient decoder is needed
 * (app-android.md §2).
 */
fun parseRfc3339(text: String): Instant? =
    try {
        OffsetDateTime.parse(text, DateTimeFormatter.ISO_OFFSET_DATE_TIME).toInstant()
    } catch (_: DateTimeParseException) {
        null
    }

/** A `date-time` of the spec. Written back in UTC. */
object InstantSerializer : KSerializer<Instant> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("java.time.Instant", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): Instant {
        val text = decoder.decodeString()
        return parseRfc3339(text) ?: throw SerializationException("not an RFC 3339 instant: $text")
    }

    override fun serialize(encoder: Encoder, value: Instant) {
        encoder.encodeString(DateTimeFormatter.ISO_INSTANT.format(value))
    }
}

/**
 * A `date` of the spec — a timetable's `valid_from` and `valid_to` — as `YYYY-MM-DD` and nothing else: the 30th of
 * February, a one-digit month or text after the day are refused rather than moved (docs/app-ios.md §5.4). A day
 * is never held as an instant: some zone's midnight is another day on a device elsewhere.
 */
object LocalDateSerializer : KSerializer<LocalDate> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("java.time.LocalDate", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): LocalDate {
        val text = decoder.decodeString()
        return parseApiDate(text) ?: throw SerializationException("not a YYYY-MM-DD date: $text")
    }

    override fun serialize(encoder: Encoder, value: LocalDate) {
        encoder.encodeString(value.format(DateTimeFormatter.ISO_LOCAL_DATE))
    }
}

/** `YYYY-MM-DD` and nothing else, as [LocalDateSerializer] reads it; null for anything looser. */
fun parseApiDate(text: String): LocalDate? =
    try {
        LocalDate.parse(text, DateTimeFormatter.ISO_LOCAL_DATE)
    } catch (_: DateTimeParseException) {
        null
    }

/**
 * A month of the spec — the logtime's `month` — as `YYYY-MM` and nothing else: a one-digit month or a day after it
 * are refused (iOS `LocalDate(firstDayOfMonth:)`). A response with one that is not cannot be shown, and does not
 * decode.
 */
object YearMonthSerializer : KSerializer<YearMonth> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("java.time.YearMonth", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): YearMonth {
        val text = decoder.decodeString()
        return parseApiMonth(text) ?: throw SerializationException("not a YYYY-MM month: $text")
    }

    override fun serialize(encoder: Encoder, value: YearMonth) {
        encoder.encodeString(MONTH_FORMAT.format(value))
    }

    private val MONTH_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("uuuu-MM")
}

/** `YYYY-MM` and nothing else, as [YearMonthSerializer] reads it; null for anything looser. */
fun parseApiMonth(text: String): YearMonth? {
    if (!MONTH_SHAPE.matches(text)) return null
    return try {
        YearMonth.parse(text)
    } catch (_: DateTimeParseException) {
        null
    }
}

private val MONTH_SHAPE = Regex("^[0-9]{4}-(0[1-9]|1[0-2])$")

/** An `Instant` field of an API type. */
typealias ApiInstant = @Serializable(with = InstantSerializer::class) Instant

/** A `YYYY-MM` field of an API type. */
typealias ApiYearMonth = @Serializable(with = YearMonthSerializer::class) YearMonth

/** A `LocalDate` field of an API type. */
typealias ApiDate = @Serializable(with = LocalDateSerializer::class) LocalDate
