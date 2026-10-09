package com.slotremind.app.model

import com.slotremind.app.api.ApiInstant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * What `createEvent` and `updateEvent` take (docs/app-ios.md §4, §6): always the whole event. The server's PATCH
 * replaces every field — it reads a missing `all_day` as false and a missing text or colour as null — so `all_day`
 * is always said (no default: `ApiJson` writes it) and a null text is left out on purpose.
 */
@Serializable
data class PersonalEventInput(
    val title: String,
    @SerialName("starts_at")
    val startsAt: ApiInstant,
    @SerialName("ends_at")
    val endsAt: ApiInstant,
    /**
     * When true, both bounds are midnights in the zone the server keeps for the user (`User.timeZoneId`,
     * data-model.md §3.3); the server refuses anything else with a 400 on `all_day`.
     */
    @SerialName("all_day")
    val isAllDay: Boolean,
    val location: String? = null,
    val memo: String? = null,
    /** `#RRGGBB`; null for the default outline. */
    val color: String? = null,
)
