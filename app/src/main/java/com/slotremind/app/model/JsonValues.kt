package com.slotremind.app.model

import com.slotremind.app.api.parseRfc3339
import java.time.Instant
import kotlin.math.abs
import kotlin.math.floor
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/**
 * Reading the free-form objects of the spec (`additionalProperties: true` — an error's `details`, a notification's
 * `data`), whose values the decoder types as it sees fit, and the string map of an FCM message, whose values are
 * all text (`RemoteMessage.data`).
 */
object JsonValues {
    /** Whole numbers up to this are exact in a JSON double. */
    private const val MAX_EXACT_DOUBLE = 9_007_199_254_740_992.0

    /** A JSON number that is a whole one, however it was written (`4` or `4.0`); null for text and anything else. */
    fun integer(value: JsonElement?): Long? {
        val primitive = value as? JsonPrimitive ?: return null
        if (primitive.isString) return null
        primitive.longOrNull?.let { return it }
        return wholeNumber(primitive.doubleOrNull ?: return null)
    }

    /** An RFC 3339 instant written as a string, as the server puts dates into `data`; null for anything else. */
    fun instant(value: JsonElement?): Instant? {
        val primitive = value as? JsonPrimitive ?: return null
        if (!primitive.isString) return null
        return parseRfc3339(primitive.content)
    }

    /** A string; null for a number or anything else. */
    fun string(value: JsonElement?): String? = (value as? JsonPrimitive)?.takeIf { it.isString }?.content

    /**
     * A whole number written as text, as FCM carries every value of `data` (`"7201"`, or `"7201.0"` should a server
     * write it so); null for a fraction or anything else.
     */
    fun integer(text: String?): Long? {
        if (text == null) return null
        text.toLongOrNull()?.let { return it }
        return wholeNumber(text.toDoubleOrNull() ?: return null)
    }

    /** An RFC 3339 instant written as text; null for anything else. */
    fun instant(text: String?): Instant? = text?.let(::parseRfc3339)

    private fun wholeNumber(value: Double): Long? =
        if (value == floor(value) && abs(value) < MAX_EXACT_DOUBLE) value.toLong() else null
}
