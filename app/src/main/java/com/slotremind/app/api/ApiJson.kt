package com.slotremind.app.api

import java.time.Instant
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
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
 */
val ApiJson: Json = Json {
    ignoreUnknownKeys = true
    classDiscriminator = "type"
}

/**
 * A `date-time` of the spec: RFC 3339, with or without fractional seconds, any offset — `ISO_OFFSET_DATE_TIME`
 * reads all of them, so no lenient decoder is needed (app-android.md §2). Written back in UTC.
 */
object InstantSerializer : KSerializer<Instant> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("java.time.Instant", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): Instant =
        OffsetDateTime.parse(decoder.decodeString(), DateTimeFormatter.ISO_OFFSET_DATE_TIME).toInstant()

    override fun serialize(encoder: Encoder, value: Instant) {
        encoder.encodeString(DateTimeFormatter.ISO_INSTANT.format(value))
    }
}

/** An `Instant` field of an API type. */
typealias ApiInstant = @Serializable(with = InstantSerializer::class) Instant
