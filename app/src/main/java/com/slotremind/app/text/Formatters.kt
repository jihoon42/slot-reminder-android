package com.slotremind.app.text

import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/**
 * Dates, times, durations and lists as the platform writes them (docs/app-android.md §2, §9): what iOS does with
 * `FormatStyle`. Android's are ICU (`android.icu.text.DateIntervalFormat`, `DateFormat.getInstanceForSkeleton`,
 * `MeasureFormat`, `ListFormatter`, `RelativeDateTimeFormatter`), none of which run in a plain JVM —
 * so the pure functions take one of these, the app passes the Android one (step 3, `services/`) and the tests a
 * `java.time` one for en-US. Nothing here is put together by hand (app-ios.md §5.4).
 */
interface Formatters {
    /** The locale the words are in; the same one `Strings` speaks. */
    val locale: Locale

    /** One instant in `zone`, by an ICU skeleton: `yMMMd` → "Oct 7, 2026", `EEEEMMMdjmm` → "Sunday, Oct 11, 4:00 PM". */
    fun date(skeleton: String, instant: Instant, zone: ZoneId): String

    /**
     * The range `[from, to)` in `zone`, by an ICU skeleton, with what the two ends share said once:
     * `EEEMMMdjmm` → "Mon, Oct 5, 4:00 – 4:30 PM", `MMMd` → "Oct 5 – 11".
     */
    fun interval(skeleton: String, from: Instant, to: Instant, zone: ZoneId): String

    /**
     * "2 minutes ago", "in 3 hours", "tomorrow", "next week": `instant` as seen from `now`, in the one whole unit
     * [RelativeSpan] picks, named by the calendar where it has a name for it. Lower case: it is said inside a line.
     */
    fun relative(instant: Instant, now: Instant): String

    /** "1 hr, 30 min", "2 days", "15 minutes": a length of time in the units allowed, at the width asked for. */
    fun duration(seconds: Long, units: Set<DurationUnit>, width: DurationWidth): String

    /** "Evaluations, Open slots": the items as one line, the short form without "and". */
    fun list(items: List<String>): String
}

enum class DurationUnit { DAYS, HOURS, MINUTES }

enum class DurationWidth {
    /** "1 hour, 30 minutes". */
    WIDE,

    /** "1 hr, 30 min". */
    ABBREVIATED,
}

/** The ICU skeletons the screens use, so a change of wording is made in one place. */
object Skeletons {
    /** "Oct 5 – 11": the week title. */
    const val MONTH_DAY = "MMMd"

    /** "Dec 28, 2026 – Jan 3, 2027": the week title when a year has to be said; a set's period. */
    const val YEAR_MONTH_DAY = "yMMMd"

    /** "October 2026": the month the Home tab's logtime is of. */
    const val MONTH_YEAR = "yMMMM"

    /** "Mon": a column header. */
    const val WEEKDAY_SHORT = "EEE"

    /** "Wednesday, Oct 14": a day of the Upcoming list. */
    const val WEEKDAY_WIDE_MONTH_DAY = "EEEEMMMd"

    /** "Monday, October 5": how a column header is read out. */
    const val WEEKDAY_MONTH_DAY_WIDE = "EEEEMMMMd"

    /** "Sunday, Oct 11, 4:00 PM": the spot a long press is on. */
    const val WEEKDAY_MONTH_DAY_TIME = "EEEEMMMdjmm"

    /** "Mon, Oct 5, 4:00 – 4:30 PM": a detail sheet's time range. */
    const val WEEKDAY_SHORT_MONTH_DAY_TIME = "EEEMMMdjmm"

    /** "Oct 14, 9:30 AM": the widget's evaluation when it is a week or more away. */
    const val MONTH_DAY_TIME = "MMMdjmm"

    /** "Fri, Oct 9 – Sat, Oct 10": a detail sheet's all-day range. */
    const val WEEKDAY_SHORT_MONTH_DAY = "EEEMMMd"

    /** "Monday, 9:30 – 10:00 AM": how a block is read out; an editor's cell. */
    const val WEEKDAY_WIDE_TIME = "EEEEjmm"

    /** "Mon, 9:00 – 10:30 AM": a cell on a line of the class list. */
    const val WEEKDAY_SHORT_TIME = "EEEjmm"

    /** "4:30 PM": a time of the day on its own. */
    const val TIME = "jmm"

    /** "4 PM", "16": an hour of the day on its own. */
    const val HOUR = "j"

    /** "Oct 11, 2026": a day on the button of its picker (the same fields as a period's). */
    const val DAY = YEAR_MONTH_DAY
}
