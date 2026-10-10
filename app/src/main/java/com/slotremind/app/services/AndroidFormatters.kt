package com.slotremind.app.services

import android.icu.text.DateFormat
import android.icu.text.DateIntervalFormat
import android.icu.text.ListFormatter
import android.icu.text.MeasureFormat
import android.icu.util.DateInterval
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import android.icu.util.TimeZone
import android.os.Build
import android.text.format.DateUtils
import com.slotremind.app.text.DurationUnit
import com.slotremind.app.text.DurationWidth
import com.slotremind.app.text.Formatters
import java.text.FieldPosition
import java.time.Instant
import java.time.ZoneId
import java.util.Date
import java.util.Locale

/**
 * [Formatters] over the platform's ICU and `DateUtils` (docs/app-android.md §2, §8): dates and ranges by skeleton,
 * relative times, durations, lists — nothing put together by hand. The `j` of a skeleton becomes the hour of the
 * device's 24-hour switch, which ICU alone would not honour.
 *
 * @param locale the app's locale (the configuration's first).
 * @param is24Hour `DateFormat.is24HourFormat(context)`: the user's switch, or the locale's habit when unset.
 */
class AndroidFormatters(override val locale: Locale, private val is24Hour: Boolean) : Formatters {
    override fun date(skeleton: String, instant: Instant, zone: ZoneId): String {
        val format = DateFormat.getInstanceForSkeleton(hourCycle(skeleton), locale)
        format.timeZone = TimeZone.getTimeZone(zone.id)
        return format.format(Date(instant.toEpochMilli()))
    }

    override fun interval(skeleton: String, from: Instant, to: Instant, zone: ZoneId): String {
        val format = DateIntervalFormat.getInstance(hourCycle(skeleton), locale)
        format.timeZone = TimeZone.getTimeZone(zone.id)
        return format.format(DateInterval(from.toEpochMilli(), to.toEpochMilli()), StringBuffer(), FieldPosition(0)).toString()
    }

    override fun relative(instant: Instant, now: Instant): String =
        DateUtils.getRelativeTimeSpanString(instant.toEpochMilli(), now.toEpochMilli(), DateUtils.MINUTE_IN_MILLIS).toString()

    override fun duration(seconds: Long, units: Set<DurationUnit>, width: DurationWidth): String {
        var left = seconds
        val measures = mutableListOf<Measure>()
        for (unit in DurationUnit.entries) {
            if (unit !in units) continue
            val size = when (unit) {
                DurationUnit.DAYS -> SECONDS_PER_DAY
                DurationUnit.HOURS -> SECONDS_PER_HOUR
                DurationUnit.MINUTES -> SECONDS_PER_MINUTE
            }
            val count = left / size
            left %= size
            if (count > 0) measures += Measure(count, measureUnit(unit))
        }
        if (measures.isEmpty()) measures += Measure(0, measureUnit(DurationUnit.entries.last { it in units }))
        val formatWidth = when (width) {
            DurationWidth.WIDE -> MeasureFormat.FormatWidth.WIDE
            DurationWidth.ABBREVIATED -> MeasureFormat.FormatWidth.SHORT
        }
        return MeasureFormat.getInstance(locale, formatWidth).formatMeasures(*measures.toTypedArray())
    }

    /**
     * "A, B, C" where the platform can say so (Android 13+: the units style); "A, B, and C" before that, the one
     * list ICU exposes there.
     */
    override fun list(items: List<String>): String {
        val formatter = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ListFormatter.getInstance(locale, ListFormatter.Type.UNITS, ListFormatter.Width.NARROW)
        } else {
            ListFormatter.getInstance(locale)
        }
        return formatter.format(items)
    }

    /** `j` is ICU's "the locale's hour"; the device's switch decides instead. */
    private fun hourCycle(skeleton: String): String = skeleton.replace('j', if (is24Hour) 'H' else 'h')

    private fun measureUnit(unit: DurationUnit): MeasureUnit = when (unit) {
        DurationUnit.DAYS -> MeasureUnit.DAY
        DurationUnit.HOURS -> MeasureUnit.HOUR
        DurationUnit.MINUTES -> MeasureUnit.MINUTE
    }

    companion object {
        private const val SECONDS_PER_MINUTE = 60L
        private const val SECONDS_PER_HOUR = 3_600L
        private const val SECONDS_PER_DAY = 86_400L
    }
}
