package com.slotremind.app.services

import android.content.Context
import android.content.res.Configuration
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.slotremind.app.R
import com.slotremind.app.features.detail.DetailText
import com.slotremind.app.features.settings.SettingsText
import com.slotremind.app.features.timetable.TimetableText
import com.slotremind.app.features.week.WeekStatusText
import com.slotremind.app.features.week.WeekText
import com.slotremind.app.features.widget.WidgetText
import com.slotremind.app.model.CellTime
import com.slotremind.app.model.SlotWindow
import com.slotremind.app.model.WidgetSnapshot
import com.slotremind.app.text.Strings
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The ko/fr format cases the JVM tests could not run (README "옮기지 않은 케이스"): the platform's ICU, through
 * `AndroidFormatters`, against what the iOS tests expect of their locale. English is compared exactly once the
 * spaces are plain (ICU puts thin and narrow no-break spaces around dashes and before AM/PM).
 */
@RunWith(AndroidJUnit4::class)
class FormattersIcuTest {
    private val seoul: ZoneId = ZoneId.of("Asia/Seoul")
    private val paris: ZoneId = ZoneId.of("Europe/Paris")
    private val en = Locale.US
    private val ko = Locale.KOREA
    private val fr = Locale.FRANCE

    private fun at(day: Int, hour: Int = 0, minute: Int = 0, zone: ZoneId = seoul): Instant =
        LocalDateTime.of(2026, 10, day, hour, minute).atZone(zone).toInstant()

    private fun plain(text: String): String = text.map { if (it.isWhitespace()) ' ' else it }.joinToString("")

    /** What the platform said, to the log (`adb logcat -s SlotRemind/icu`): README "에뮬레이터에서 본 ICU 출력" quotes it. */
    private fun seen(what: String, value: String): String {
        Log.i("SlotRemind/icu", "$what: $value")
        return value
    }

    private fun formatters(locale: Locale, is24Hour: Boolean = locale == fr) = AndroidFormatters(locale, is24Hour)

    /** The app's words in `locale`, through a configuration context. */
    private fun strings(locale: Locale): Strings {
        val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
        val configuration = Configuration(context.resources.configuration).apply { setLocale(locale) }
        return AndroidStrings(context.createConfigurationContext(configuration).resources)
    }

    /** iOS `WidgetTextTests` (docs/app-ios.md §4.1): the widget's evaluation time, its day and clock apart, and a window's range. */
    @Test
    fun theWidgetSaysWhenAnEvaluationBeginsAndTheRangeOfAWindowInTheLanguage() {
        val now = at(7, 12)
        fun evaluation(start: Instant) = WidgetSnapshot.Evaluation(
            id = 1, projectName = "Philosophers", role = WidgetSnapshot.Role.CORRECTOR, beginAt = start, endAt = start.plusSeconds(1800), hasConflict = false,
        )
        val thursday = evaluation(at(8, 14))
        assertEquals("Thu 2:00 PM", plain(WidgetText.time(thursday, now, seoul, formatters(en))))
        val korean = seen("widget time ko", WidgetText.time(thursday, now, seoul, formatters(ko)))
        assertTrue(korean, korean.contains("목") && korean.contains("2:00"))
        val french = seen("widget time fr", WidgetText.time(thursday, now, seoul, formatters(fr)))
        assertTrue(french, french.contains("jeu.") && french.contains("14:00"))

        val aWeekOn = evaluation(at(14, 9, 30))
        assertEquals("Oct 14, 9:30 AM", plain(seen("widget time en, a week on", WidgetText.time(aWeekOn, now, seoul, formatters(en)))))
        val koreanTime = seen("widget time ko, a week on", WidgetText.time(aWeekOn, now, seoul, formatters(ko)))
        assertTrue(koreanTime, koreanTime.contains("10월 14일") && koreanTime.contains("9:30"))
        val koreanDay = seen("widget day ko", WidgetText.day(aWeekOn, now, seoul, formatters(ko)))
        assertTrue(koreanDay, koreanDay.contains("10월 14일") && !koreanDay.contains("9:30"))
        val koreanClock = seen("widget clock ko", WidgetText.clock(aWeekOn, seoul, formatters(ko)))
        assertTrue(koreanClock, koreanClock.contains("9:30") && !koreanClock.contains("14일"))
        val frenchDay = seen("widget day fr", WidgetText.day(aWeekOn, now, seoul, formatters(fr)))
        assertTrue(frenchDay, frenchDay.contains("14 oct.") && !frenchDay.contains("09:30"))
        assertEquals("09:30", WidgetText.clock(aWeekOn, seoul, formatters(fr)))

        val window = WidgetSnapshot.SlotWindow(at(8, 14), at(8, 16))
        assertEquals("Thu, 2:00 – 4:00 PM", plain(WidgetText.range(window, seoul, formatters(en))))
        val koreanRange = seen("widget range ko", WidgetText.range(window, seoul, formatters(ko)))
        assertTrue(koreanRange, koreanRange.contains("목") && koreanRange.contains("2:00") && koreanRange.contains("4:00"))
        val frenchRange = seen("widget range fr", WidgetText.range(window, seoul, formatters(fr)))
        assertTrue(frenchRange, frenchRange.contains("jeu.") && frenchRange.contains("14:00") && frenchRange.contains("16:00"))
    }

    @Test
    fun theWeekTitleIsWrittenTheWayOfTheLanguage() {
        val korean = seen("week title ko", WeekText.title(at(5), seoul, at(7), formatters(ko)))
        assertTrue(korean, korean.contains("10월") && korean.contains("5") && korean.contains("11"))
        assertFalse("$korean: the range ends on Sunday the 11th", korean.contains("12"))
        val french = seen("week title fr", WeekText.title(at(5), seoul, at(7), formatters(fr)))
        assertTrue(french, french.contains("oct") && french.contains("5") && french.contains("11"))
        assertTrue("$french: the day comes before the month", french.indexOf('5') < french.indexOf('o'))
        assertEquals("Oct 5 – 11", plain(WeekText.title(at(5), seoul, at(7), formatters(en))))
    }

    @Test
    fun aColumnIsHeadedByItsWeekdayInTheLanguage() {
        assertEquals("Mon", WeekText.weekdayLabel(at(5), seoul, formatters(en)))
        assertEquals("월", WeekText.weekdayLabel(at(5), seoul, formatters(ko)))
        assertEquals("lun.", WeekText.weekdayLabel(at(5), seoul, formatters(fr)))
        assertEquals("Sun", WeekText.weekdayLabel(at(5), paris, formatters(en)))
        assertEquals("Monday, October 5", WeekText.dayDescription(at(5), seoul, formatters(en)))
    }

    @Test
    fun anItemIsDatedWithItsWeekdayItsDayAndItsTimes() {
        val window = SlotWindow(beginAt = at(5, 16), endAt = at(5, 16, 30), chunkCount = 2, conflicts = emptyList())
        assertEquals("Mon, Oct 5, 4:00 – 4:30 PM", plain(DetailText.timeRange(window, seoul, formatters(en))))
        assertEquals("Mon, Oct 5, 9:00 – 9:30 AM", plain(DetailText.timeRange(window, paris, formatters(en))))
        val french = seen("time range fr", DetailText.timeRange(window, seoul, formatters(fr)))
        assertTrue(french, french.contains("lun.") && french.contains("16:00") && french.contains("16:30"))
    }

    @Test
    fun aPeriodIsItsFirstAndLastDayWithTheYear() {
        val from = LocalDate.of(2026, 9, 1)
        assertEquals("Sep 1 – Dec 31, 2026", plain(TimetableText.period(from, LocalDate.of(2026, 12, 31), formatters(en))))
        assertEquals("Sep 1, 2026 – Feb 28, 2027", plain(TimetableText.period(from, LocalDate.of(2027, 2, 28), formatters(en))))
        val korean = seen("period ko", TimetableText.period(from, LocalDate.of(2026, 12, 31), formatters(ko)))
        assertTrue(korean, korean.contains("2026") && korean.contains("9월 1일") && korean.contains("12월 31일"))
        val french = seen("period fr", TimetableText.period(from, LocalDate.of(2026, 12, 31), formatters(fr)))
        assertTrue(french, french.contains("sept.") && french.contains("déc.") && french.contains("2026"))
    }

    @Test
    fun aCellIsItsDayAndTimesInTheLanguage() {
        val monday = CellTime(1, 540, 630)
        val wednesdayAfternoon = CellTime(3, 780, 870)
        assertEquals("Mon, 9:00 – 10:30 AM", plain(TimetableText.cellSummary(monday, strings(en), formatters(en))))
        assertEquals("Wed, 1:00 – 2:30 PM", plain(TimetableText.cellSummary(wednesdayAfternoon, strings(en), formatters(en))))
        val korean = seen("cell summary ko", TimetableText.cellSummary(monday, strings(ko), formatters(ko)))
        assertTrue(korean, korean.contains("월") && korean.contains("오전 9:00") && korean.contains("10:30"))
        val french = seen("cell summary fr", TimetableText.cellSummary(monday, strings(fr), formatters(fr)))
        assertTrue(french, french.contains("lun.") && french.contains("09:00") && french.contains("10:30"))
        assertEquals(
            "the 24-hour switch",
            "Wed, 13:00 – 14:30",
            plain(TimetableText.cellSummary(wednesdayAfternoon, strings(en), formatters(en, is24Hour = true))),
        )
        assertEquals("Monday, 9:00 – 10:30 AM", plain(TimetableText.cellDescription(monday, strings(en), formatters(en))))
        assertTrue(seen("cell description ko", TimetableText.cellDescription(monday, strings(ko), formatters(ko))).contains("월요일"))
        assertTrue(seen("cell description fr", TimetableText.cellDescription(monday, strings(fr), formatters(fr))).contains("lundi"))
    }

    @Test
    fun aCellThatEndsAtMidnightIsSaidWith2400AsTheEndOfItsOwnDay() {
        val sundayNight = CellTime(7, 1380, 1440)
        val english = plain(TimetableText.cellSummary(sundayNight, strings(en), formatters(en)))
        assertTrue(english, english.startsWith("Sun") && english.contains("11:00 PM") && english.endsWith("12:00 AM"))
        assertFalse("no next day: $english", english.contains("Mon") || english.contains("7") || english.contains("8"))
        val french = seen("midnight cell fr", TimetableText.cellSummary(sundayNight, strings(fr), formatters(fr)))
        assertTrue(french, french.contains("dim.") && french.contains("23:00") && french.endsWith("00:00"))
    }

    /** ICU's relative words in the unit `RelativeSpan` picks: lower case, and weeks rather than a date past seven days. */
    @Test
    fun aRelativeTimeIsSaidInOneUnitNamedWhenItIsOneAway() {
        val now = at(7, 12)
        val hour = 3_600L
        val day = 86_400L
        val cases = listOf(
            -130L to "2 minutes ago", 3 * hour to "in 3 hours", -hour to "1 hour ago",
            day to "tomorrow", 3 * day to "in 3 days", 8 * day to "next week", -8 * day to "last week",
            14 * day to "in 2 weeks", 40 * day to "next month",
        )
        for ((offset, expected) in cases) {
            assertEquals("$offset s", expected, formatters(en).relative(now.plusSeconds(offset), now))
        }
        val korean = seen("relative ko", formatters(ko).relative(now.plusSeconds(3 * hour), now))
        assertTrue(korean, korean.contains("3시간"))
        assertEquals("내일", seen("tomorrow ko", formatters(ko).relative(now.plusSeconds(day), now)))
        val french = seen("relative fr", formatters(fr).relative(now.plusSeconds(3 * hour), now))
        assertTrue(french, french.contains("3") && french.contains("heures"))
        assertEquals("demain", seen("tomorrow fr", formatters(fr).relative(now.plusSeconds(day), now)))
    }

    @Test
    fun theStatusLineAndTheLeadsReadAsOnIos() {
        val now = at(7, 12)
        val strings = this.strings(en)
        assertEquals("Updated 2 minutes ago", WeekStatusText.text(com.slotremind.app.features.week.WeekStatus.Line.Updated(now.minusSeconds(130)), now, strings, formatters(en)))
        assertEquals("Updated just now", WeekStatusText.text(com.slotremind.app.features.week.WeekStatus.Line.Updated(now.minusSeconds(20)), now, strings, formatters(en)))
        assertEquals("yesterday", formatters(en).relative(now.minusSeconds(86_400), now))
        assertEquals("1 day, 1 hr, 15 min", seen("leads summary en", SettingsText.leadsSummary(listOf(15, 1440, 60), strings, formatters(en))))
        assertEquals("1 day", SettingsText.leadName(1440, formatters(en)))
        assertEquals("2 hours", SettingsText.leadName(120, formatters(en)))
        assertEquals("15 minutes", SettingsText.leadName(15, formatters(en)))
        assertEquals("Off", SettingsText.leadsSummary(emptyList(), strings, formatters(en)))
        assertEquals(strings.get(R.string.off), SettingsText.leadsSummary(emptyList(), strings, formatters(en)))
    }
}
