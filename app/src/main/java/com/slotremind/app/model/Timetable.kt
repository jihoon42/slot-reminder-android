package com.slotremind.app.model

import com.slotremind.app.api.ApiDate
import com.slotremind.app.api.ApiInstant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * When a weekly cell is: the day of the week and wall-clock minutes after local midnight, in the zone the server
 * keeps for the user (data-model.md §4). A cell never runs past midnight. Not on the wire by itself — the server's
 * cells are flat (`TimetableCell`) — but serializable, for the editor's draft that is kept across a process death.
 */
@Serializable
data class CellTime(
    /** ISO 8601: 1 = Monday … 7 = Sunday. */
    val weekday: Int,
    /** 0…1439. */
    val startMinute: Int,
    /** 1…1440; 1440 is the midnight that ends the day. */
    val endMinute: Int,
)

/** One weekly cell of a class, as the server stores it (the spec's `TimetableCell`, flat on the wire). */
@Serializable
data class TimetableCell(
    val id: Long,
    val weekday: Int,
    @SerialName("start_minute")
    val startMinute: Int,
    @SerialName("end_minute")
    val endMinute: Int,
    /** Where this cell takes place when it is not where the class does; null when the class's location applies. */
    val location: String? = null,
) {
    val time: CellTime
        get() = CellTime(weekday, startMinute, endMinute)
}

/** A class (or a shift): what has a title and a colour, and its cells through the week. */
@Serializable
data class TimetableItem(
    val id: Long,
    @SerialName("timetable_id")
    val timetableId: Long,
    val title: String,
    /** `#RRGGBB`; null for the default fill. */
    val color: String? = null,
    val location: String? = null,
    val memo: String? = null,
    /** In the server's order: by weekday, then by start. */
    @SerialName("times")
    val cells: List<TimetableCell>,
)

/**
 * A timetable set (docs/app-ios.md §4): the classes of one period, as Everytime's "semester timetable" is. Sets may
 * overlap one another in time; the cells of one set may not (data-model.md §3.3).
 */
@Serializable
data class Timetable(
    val id: Long,
    val name: String,
    @SerialName("valid_from")
    val validFrom: ApiDate,
    /** The last day the set applies on. */
    @SerialName("valid_to")
    val validTo: ApiDate,
    /** In the server's order: by id. */
    val items: List<TimetableItem>,
    @SerialName("created_at")
    val createdAt: ApiInstant,
    @SerialName("updated_at")
    val updatedAt: ApiInstant,
)

/** What `createTimetable` and `updateTimetable` take. The update replaces all three fields. */
@Serializable
data class TimetableInput(
    val name: String,
    @SerialName("valid_from")
    val validFrom: ApiDate,
    @SerialName("valid_to")
    val validTo: ApiDate,
)

/**
 * What `createTimetableItem` and `replaceTimetableItem` take: always the whole class, with every cell — the server
 * reads a field that is left out as null, and a null is left out (`ApiJson`).
 */
@Serializable
data class TimetableItemInput(
    val title: String,
    val color: String? = null,
    val location: String? = null,
    val memo: String? = null,
    @SerialName("times")
    val cells: List<TimetableCellInput>,
)

@Serializable
data class TimetableCellInput(
    val weekday: Int,
    @SerialName("start_minute")
    val startMinute: Int,
    @SerialName("end_minute")
    val endMinute: Int,
    val location: String? = null,
) {
    constructor(time: CellTime, location: String? = null) : this(time.weekday, time.startMinute, time.endMinute, location)

    val time: CellTime
        get() = CellTime(weekday, startMinute, endMinute)
}
