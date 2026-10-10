package com.slotremind.app.services

import android.content.Context
import android.content.res.Configuration
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.slotremind.app.R
import com.slotremind.app.features.detail.DetailText
import com.slotremind.app.features.settings.SettingsText
import com.slotremind.app.features.timetable.TimetableText
import com.slotremind.app.features.week.WeekStatusText
import com.slotremind.app.features.week.WeekText
import com.slotremind.app.model.CellTime
import com.slotremind.app.model.SlotWindow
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
    private val english = Locale.US
    private val korean = Locale.KOREA
    private val french = Locale.FRANCE

    private fun at(day: Int, hour: Int = 0, minute: Int = 0, zone: ZoneId = seoul): Instant =
        LocalDateTime.of(2026, 10, day, hour, minute).atZone(zone).toInstant()

    private fun plain(text: String): String = text.map { if (it.isWhitespace()) ' ' else it }.joinToString("")

    private fun formatters(locale: Locale, is24Hour: Boolean = locale == french) = AndroidFormatters(locale, is24Hour)

    /** The app's words in `locale`, through a configuration context. */
    private fun strings(locale: Locale): Strings {
        val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
        val configuration = Configuration(context.resources.configuration).apply { setLocale(locale) }
        return AndroidStrings(context.createConfigurationContext(configuration).resources)
    }

    @Test
    fun theWeekTitleIsWrittenTheWayOfTheLanguage() {
        val korean = WeekText.title(at(5), seoul, at(7), formatters(korean))
        assertTrue(korean, korean.contains("10월") && korean.contains("5") && korean.contains("11"))
        assertFalse("$korean: the range ends on Sunday the 11th", korean.contains("12"))
        val french = WeekText.title(at(5), seoul, at(7), formatters(french))
        assertTrue(french, french.contains("oct") && french.contains("5") && french.contains("11"))
        assertTrue("$french: the day comes before the month", french.indexOf('5') < french.indexOf('o'))
        assertEquals("Oct 5 – 11", plain(WeekText.title(at(5), seoul, at(7), formatters(english))))
    }

    @Test
    fun aColumnIsHeadedByItsWeekdayInTheLanguage() {
        assertEquals("Mon", WeekText.weekdayLabel(at(5), seoul, formatters(english)))
        assertEquals("월", WeekText.weekdayLabel(at(5), seoul, formatters(korean)))
        assertEquals("lun.", WeekText.weekdayLabel(at(5), seoul, formatters(french)))
        assertEquals("Sun", WeekText.weekdayLabel(at(5), paris, formatters(english)))
        assertEquals("Monday, October 5", WeekText.dayDescription(at(5), seoul, formatters(english)))
    }

    @Test
    fun anItemIsDatedWithItsWeekdayItsDayAndItsTimes() {
        val window = SlotWindow(beginAt = at(5, 16), endAt = at(5, 16, 30), chunkCount = 2, conflicts = emptyList())
        assertEquals("Mon, Oct 5, 4:00 – 4:30 PM", plain(DetailText.timeRange(window, seoul, formatters(english))))
        assertEquals("Mon, Oct 5, 9:00 – 9:30 AM", plain(DetailText.timeRange(window, paris, formatters(english))))
        val french = DetailText.timeRange(window, seoul, formatters(french))
        assertTrue(french, french.contains("lun.") && french.contains("16:00") && french.contains("16:30"))
    }

    @Test
    fun aPeriodIsItsFirstAndLastDayWithTheYear() {
        val from = LocalDate.of(2026, 9, 1)
        assertEquals("Sep 1 – Dec 31, 2026", plain(TimetableText.period(from, LocalDate.of(2026, 12, 31), formatters(english))))
        assertEquals("Sep 1, 2026 – Feb 28, 2027", plain(TimetableText.period(from, LocalDate.of(2027, 2, 28), formatters(english))))
        val korean = TimetableText.period(from, LocalDate.of(2026, 12, 31), formatters(korean))
        assertTrue(korean, korean.contains("2026") && korean.contains("9월 1일") && korean.contains("12월 31일"))
        val french = TimetableText.period(from, LocalDate.of(2026, 12, 31), formatters(french))
        assertTrue(french, french.contains("sept.") && french.contains("déc.") && french.contains("2026"))
    }

    @Test
    fun aCellIsItsDayAndTimesInTheLanguage() {
        val monday = CellTime(1, 540, 630)
        val wednesdayAfternoon = CellTime(3, 780, 870)
        assertEquals("Mon, 9:00 – 10:30 AM", plain(TimetableText.cellSummary(monday, strings(english), formatters(english))))
        assertEquals("Wed, 1:00 – 2:30 PM", plain(TimetableText.cellSummary(wednesdayAfternoon, strings(english), formatters(english))))
        val korean = TimetableText.cellSummary(monday, strings(korean), formatters(korean))
        assertTrue(korean, korean.contains("월") && korean.contains("오전 9:00") && korean.contains("10:30"))
        val french = TimetableText.cellSummary(monday, strings(french), formatters(french))
        assertTrue(french, french.contains("lun.") && french.contains("09:00") && french.contains("10:30"))
        assertEquals(
            "the 24-hour switch",
            "Wed, 13:00 – 14:30",
            plain(TimetableText.cellSummary(wednesdayAfternoon, strings(english), formatters(english, is24Hour = true))),
        )
        assertEquals("Monday, 9:00 – 10:30 AM", plain(TimetableText.cellDescription(monday, strings(english), formatters(english))))
        assertTrue(TimetableText.cellDescription(monday, strings(korean), formatters(korean)).contains("월요일"))
        assertTrue(TimetableText.cellDescription(monday, strings(french), formatters(french)).contains("lundi"))
    }

    @Test
    fun aCellThatEndsAtMidnightIsSaidWith2400AsTheEndOfItsOwnDay() {
        val sundayNight = CellTime(7, 1380, 1440)
        val english = plain(TimetableText.cellSummary(sundayNight, strings(english), formatters(english)))
        assertTrue(english, english.startsWith("Sun") && english.contains("11:00 PM") && english.endsWith("12:00 AM"))
        assertFalse("no next day: $english", english.contains("Mon") || english.contains("7") || english.contains("8"))
        val french = TimetableText.cellSummary(sundayNight, strings(french), formatters(french))
        assertTrue(french, french.contains("dim.") && french.contains("23:00") && french.endsWith("00:00"))
    }

    @Test
    fun theStatusLineAndTheLeadsReadAsOnIos() {
        val now = at(7, 12)
        val strings = strings(english)
        assertEquals("Updated 2 minutes ago", WeekStatusText.text(com.slotremind.app.features.week.WeekStatus.Line.Updated(now.minusSeconds(130)), now, strings, formatters(english)))
        assertEquals("Updated just now", WeekStatusText.text(com.slotremind.app.features.week.WeekStatus.Line.Updated(now.minusSeconds(20)), now, strings, formatters(english)))
        assertEquals("yesterday", formatters(english).relative(now.minusSeconds(86_400), now).lowercase())
        assertEquals("1 day, 1 hr, 15 min", SettingsText.leadsSummary(listOf(15, 1440, 60), strings, formatters(english)))
        assertEquals("1 day", SettingsText.leadName(1440, formatters(english)))
        assertEquals("2 hours", SettingsText.leadName(120, formatters(english)))
        assertEquals("15 minutes", SettingsText.leadName(15, formatters(english)))
        assertEquals("Off", SettingsText.leadsSummary(emptyList(), strings, formatters(english)))
        assertEquals(strings.get(R.string.off), SettingsText.leadsSummary(emptyList(), strings, formatters(english)))
    }
}
