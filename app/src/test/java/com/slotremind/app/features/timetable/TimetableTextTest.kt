package com.slotremind.app.features.timetable

import com.slotremind.app.model.CellTime
import com.slotremind.app.model.TimetableCell
import com.slotremind.app.model.TimetableItem
import com.slotremind.app.support.EnUsLocale
import com.slotremind.app.support.JvmFormatters
import com.slotremind.app.support.XmlStrings
import java.time.LocalDate
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * iOS `TimetableTextTests`: the Timetable tab's words (docs/app-ios.md §4): a set's period, a cell's day and times, a
 * class's cells on one line. English is compared exactly with the test formatters standing in for ICU (their ko/fr
 * containment checks are ICU's and not ported, README); the weekday names come from `java.time` and are checked in
 * the three languages.
 */
class TimetableTextTest {
    @get:Rule
    val locale = EnUsLocale()

    private val strings = XmlStrings.en
    private val formatters = JvmFormatters.en

    private val monday = CellTime(weekday = 1, startMinute = 540, endMinute = 630)
    private val wednesdayAfternoon = CellTime(weekday = 3, startMinute = 780, endMinute = 870)
    private val sundayNight = CellTime(weekday = 7, startMinute = 1380, endMinute = 1440)

    // Sets

    @Test
    fun aPeriodIsItsFirstAndLastDayWithTheYear() {
        val from = LocalDate.of(2026, 9, 1)
        assertEquals("Sep 1 – Dec 31, 2026", TimetableText.period(from, LocalDate.of(2026, 12, 31), formatters))
        assertEquals("Sep 1, 2026 – Feb 28, 2027", TimetableText.period(from, LocalDate.of(2027, 2, 28), formatters))
        assertEquals("Sep 1, 2026", TimetableText.period(from, from, formatters))
        // A last day before the first (the sheet while it is being edited) does not trap.
        assertTrue(TimetableText.period(from, from.minusDays(3), formatters).isNotEmpty())
    }

    @Test
    fun theSectionNames() {
        assertEquals("In use", TimetableText.periodName(TimetablePeriod.CURRENT, strings))
        assertEquals("Coming up", TimetableText.periodName(TimetablePeriod.UPCOMING, strings))
        assertEquals("Past", TimetableText.periodName(TimetablePeriod.PAST, strings))
    }

    // Cells

    @Test
    fun aCellIsItsShortDayAndItsTimesAsTheLocaleWritesThem() {
        assertEquals("Mon, 9:00 – 10:30 AM", TimetableText.cellSummary(monday, strings, formatters))
        assertEquals("Wed, 1:00 – 2:30 PM", TimetableText.cellSummary(wednesdayAfternoon, strings, formatters))
        assertEquals("the 24-hour switch, as a locale carries it", "Wed, 13:00 – 14:30", TimetableText.cellSummary(wednesdayAfternoon, strings, JvmFormatters.en24))
    }

    @Test
    fun talkBackHearsTheWholeDay() {
        assertEquals("Monday, 9:00 – 10:30 AM", TimetableText.cellDescription(monday, strings, formatters))
    }

    @Test
    fun aCellThatEndsAtMidnightIsSaidWith2400AsTheEndOfItsOwnDayNotAsTheNextDay() {
        val english = TimetableText.cellSummary(sundayNight, strings, formatters)
        assertTrue(english, english.startsWith("Sun"))
        assertTrue(english, "11:00 PM" in english && english.endsWith("12:00 AM"))
        assertFalse("no next day: $english", "Mon" in english || '7' in english || '8' in english)
    }

    @Test
    fun aCellBeingEditedMayEndBeforeItStartsItIsStillSaidStartThenEnd() {
        val reversed = CellTime(weekday = 2, startMinute = 660, endMinute = 600)
        val text = TimetableText.cellSummary(reversed, strings, formatters)
        assertTrue(text, text.startsWith("Tue") && "11:00 AM" in text && text.endsWith("10:00 AM"))
        val empty = CellTime(weekday = 2, startMinute = 600, endMinute = 600)
        assertTrue(TimetableText.cellSummary(empty, strings, formatters).isNotEmpty())
    }

    @Test
    fun theDaysOfTheWeekFromMondayAsTheLocalesCalendarNamesThem() {
        assertEquals("Monday", (1..7).map { TimetableText.weekdayName(it, Locale.US) }[0])
        assertEquals("Sunday", TimetableText.weekdayName(7, Locale.US))
        assertEquals("수요일", TimetableText.weekdayName(3, Locale.KOREA))
        assertEquals("vendredi", TimetableText.weekdayName(5, Locale.FRANCE))
        assertEquals("Mon", TimetableText.shortWeekdayName(1, Locale.US))
        assertEquals("일", TimetableText.shortWeekdayName(7, Locale.KOREA))
        assertEquals("sam.", TimetableText.shortWeekdayName(6, Locale.FRANCE))
        assertEquals("0 and 7 are both the calendar's Sunday", "Sunday", TimetableText.weekdayName(0, Locale.US))
        assertEquals("", TimetableText.weekdayName(8, Locale.US))
    }

    // Classes

    @Test
    fun aClasssCellsOnOneLineApartItsLocationOrTheCellsOwnOnceEach() {
        val item = TimetableItem(
            id = 1, timetableId = 1, title = "Operating systems", color = null, location = "B101", memo = null,
            cells = listOf(
                TimetableCell(1, monday.weekday, monday.startMinute, monday.endMinute, null),
                TimetableCell(2, wednesdayAfternoon.weekday, wednesdayAfternoon.startMinute, wednesdayAfternoon.endMinute, "B102"),
                TimetableCell(3, sundayNight.weekday, sundayNight.startMinute, sundayNight.endMinute, "B101"),
            ),
        )
        assertTrue(TimetableText.cellsSummary(item, strings, formatters).startsWith("Mon, 9:00 – 10:30 AM · Wed, 1:00 – 2:30 PM · Sun"))
        assertEquals("B101, B102", TimetableText.locationSummary(item, formatters))

        val roomless = TimetableItem(2, 1, "x", null, null, null, listOf(TimetableCell(1, 1, 540, 630, "")))
        assertNull(TimetableText.locationSummary(roomless, formatters))
        assertEquals("Mon, 9:00 – 10:30 AM", TimetableText.cellsSummary(roomless, strings, formatters))

        val cellless = TimetableItem(3, 1, "x", null, null, null, emptyList())
        assertTrue(TimetableText.cellsSummary(cellless, strings, formatters).isEmpty())
    }

    // The pickers (Android: a button per time, an hour menu — app-android.md §3.2)

    @Test
    fun aTimeOnItsPickersButtonIsTheMinuteOfTheDayAndMidnightFor2400() {
        assertEquals("9:00 AM", TimetableText.time(540, formatters))
        assertEquals("1:15 PM", TimetableText.time(795, formatters))
        assertEquals("12:00 AM", TimetableText.time(0, formatters))
        assertEquals("the end of the day", "12:00 AM", TimetableText.time(1440, formatters))
        assertEquals("another client's minute stays as it is", "9:07 AM", TimetableText.time(547, formatters))
        assertEquals("13:15", TimetableText.time(795, JvmFormatters.en24))
    }

    @Test
    fun theHoursOfThePickersMenuAreCountedTheWayOfTheClock() {
        assertEquals(listOf("12 AM", "1 AM", "11 AM", "12 PM", "1 PM", "11 PM"), listOf(0, 1, 11, 12, 13, 23).map { TimetableText.hourName(it, formatters) })
        assertEquals(listOf("00", "09", "13", "23"), listOf(0, 9, 13, 23).map { TimetableText.hourName(it, JvmFormatters.en24) })
        assertEquals(24, (0 until 24).map { TimetableText.hourName(it, formatters) }.toSet().size)
    }

    // Colours

    @Test
    fun everyCircleOfTheColourRowHasANameAndTheyDiffer() {
        val words = (listOf<Int?>(null) + (0 until 8)).map { TimetableText.colorName(it, strings) }
        assertEquals("Default", words[0])
        assertEquals("Rose", words[1])
        assertEquals("Pink", words[8])
        assertEquals(words.size, words.toSet().size)
        assertTrue(TimetableText.colorName(8, strings).isEmpty())
    }
}
