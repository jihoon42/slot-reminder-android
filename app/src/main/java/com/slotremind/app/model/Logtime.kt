package com.slotremind.app.model

import com.slotremind.app.api.ApiDate
import com.slotremind.app.api.ApiInstant
import com.slotremind.app.api.ApiYearMonth
import java.time.DateTimeException
import java.time.ZoneId

/**
 * One month of logtime as `GET /me/logtime` mirrors it from the intra (docs/app-ios.md §4 "Home", §6): the time
 * the user was logged in at a campus computer, summed per calendar day of the campus's zone. Days without a total
 * are not listed. The campus's monthly baselines and its daily cap come along, so the screen can say where the
 * month stands; `LogtimeSummary` does the arithmetic from [days]. The model is the serialization type
 * (app-android.md §2): a `month` that is not `YYYY-MM` does not decode, and the month is an unexpected answer.
 */
@kotlinx.serialization.Serializable
data class LogtimeMonth(
    /** The month, in [timeZoneId]. */
    val month: ApiYearMonth,
    /** IANA zone the days are cut in: the campus's, or the user's own when the campus is unknown. */
    @kotlinx.serialization.SerialName("time_zone")
    val timeZoneId: String,
    /** Whether the mirror is on for this account; the rest is empty when it is not, and the screen hides it. */
    @kotlinx.serialization.SerialName("enabled")
    val isEnabled: Boolean,
    /** The instant the totals count up to; null until the worker has read the intra once. */
    @kotlinx.serialization.SerialName("as_of")
    val asOf: ApiInstant? = null,
    /** Ascending; days without a total are left out. */
    val days: List<LogtimeDay>,
    /** The intra's total, never cut at the cap. */
    @kotlinx.serialization.SerialName("total_seconds")
    val totalSeconds: Int,
    /** Each day cut at [dailyCapHours]; equal to [totalSeconds] without a cap. */
    @kotlinx.serialization.SerialName("counted_seconds")
    val countedSeconds: Int,
    /** The campus's monthly reference marks in hours, ascending (Gyeongsan: 40 and 80); empty for a campus without one. */
    @kotlinx.serialization.SerialName("baseline_hours")
    val baselineHours: List<Int>,
    /** The most of one day the campus counts (Gyeongsan: 12); null for a campus without a cap. */
    @kotlinx.serialization.SerialName("daily_cap_hours")
    val dailyCapHours: Int? = null,
) {
    /** The zone the days are cut in, as this device knows it; the device's own for a name it does not. */
    val zone: ZoneId
        get() = try {
            ZoneId.of(timeZoneId)
        } catch (_: DateTimeException) {
            ZoneId.systemDefault()
        }
}

@kotlinx.serialization.Serializable
data class LogtimeDay(
    /** A calendar day in the month's zone. */
    val date: ApiDate,
    /** Logged-in time that day, as the intra has it. */
    val seconds: Int,
    /** [seconds] cut at the month's daily cap; equal to [seconds] without one. */
    @kotlinx.serialization.SerialName("counted_seconds")
    val countedSeconds: Int,
)
