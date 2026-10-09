package com.slotremind.app.model

import com.slotremind.app.api.ApiInstant
import java.time.DateTimeException
import java.time.ZoneId
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.nullable
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/**
 * The language the server renders notifications in — the spec's `Locale` (docs/app-ios.md §8). A value this app
 * does not know yet (a newer server) reads as [EN], as on iOS, rather than failing the whole user.
 */
@Serializable(with = ServerLocaleSerializer::class)
enum class ServerLocale(val code: String) {
    KO("ko"),
    EN("en"),
    FR("fr"),
    PT("pt"),
    ;

    companion object {
        fun fromCode(code: String): ServerLocale? = entries.firstOrNull { it.code == code }
    }
}

object ServerLocaleSerializer : KSerializer<ServerLocale> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("ServerLocale", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): ServerLocale =
        ServerLocale.fromCode(decoder.decodeString()) ?: ServerLocale.EN

    override fun serialize(encoder: Encoder, value: ServerLocale) {
        encoder.encodeString(value.code)
    }
}

/** A text the server may send empty where it means "none": read as null (`display_name`). */
@OptIn(ExperimentalSerializationApi::class)
object EmptyAsNullStringSerializer : KSerializer<String?> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("EmptyAsNullString", PrimitiveKind.STRING).nullable

    override fun deserialize(decoder: Decoder): String? =
        if (decoder.decodeNotNullMark()) decoder.decodeString().ifEmpty { null } else decoder.decodeNull()

    override fun serialize(encoder: Encoder, value: String?) {
        if (value == null) encoder.encodeNull() else encoder.encodeString(value)
    }
}

/** The signed-in user as the screens see it (docs/app-ios.md §6): the spec's `User`. */
@Serializable
data class User(
    /** 42 user id; negative for demo accounts. */
    val id: Long,
    val login: String,
    @SerialName("display_name")
    val displayName: @Serializable(with = EmptyAsNullStringSerializer::class) String? = null,
    @SerialName("image_url")
    val imageUrl: String? = null,
    /** The spec carries only the 42 campus id, not a name. */
    @SerialName("campus_id")
    val campusId: Int? = null,
    /** IANA zone the server expands timetables and schedules notifications in. */
    @SerialName("timezone")
    val timeZoneId: String,
    val locale: ServerLocale,
    @SerialName("is_demo")
    val isDemo: Boolean,
    @SerialName("created_at")
    val createdAt: ApiInstant,
) {
    /** The server's zone as this device knows it; null for a name it does not. */
    val timeZone: ZoneId?
        get() = try {
            ZoneId.of(timeZoneId)
        } catch (_: DateTimeException) {
            null
        }
}
