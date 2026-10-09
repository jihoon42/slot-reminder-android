package com.slotremind.app.features.week

import com.slotremind.app.model.AgendaItem
import com.slotremind.app.model.ClassOccurrence
import com.slotremind.app.model.ConflictRef
import com.slotremind.app.model.Evaluation
import com.slotremind.app.model.PersonalEvent
import com.slotremind.app.model.SlotWindow
import com.slotremind.app.model.abbreviation
import com.slotremind.app.model.localizedName
import com.slotremind.app.support.EnUsLocale
import com.slotremind.app.support.JvmFormatters
import com.slotremind.app.support.XmlStrings
import com.slotremind.app.support.Zones
import com.slotremind.app.support.at
import com.slotremind.app.support.october
import java.time.Instant
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * iOS `WeekTextTests`: the weekly grid's words (docs/app-ios.md §4, design.md §5): the title, the axis and header
 * labels, what a block says and what TalkBack reads. English, compared exactly, with the test formatters standing in
 * for ICU; the iOS ko/fr containment checks of the formatted title and header are ICU's and are not ported (README).
 */
class WeekTextTest {
    @get:Rule
    val locale = EnUsLocale()

    private val strings = XmlStrings.en
    private val formatters = JvmFormatters.en

    private fun evaluation(role: Evaluation.Role, project: String?, start: Instant, end: Instant, conflicts: List<ConflictRef> = emptyList()): AgendaItem =
        Evaluation(
            id = 1, role = role, status = Evaluation.Status.SCHEDULED, beginAt = start, endAt = end, durationSeconds = 1800,
            project = project?.let { Evaluation.Project(1, it, it.lowercase()) }, team = Evaluation.Team(1, null),
            correctorLogin = null, correctedLogins = emptyList(), finalMark = null, flagName = null, filledAt = null,
            cancelledAt = null, conflicts = conflicts,
        )

    private val conflict = ConflictRef(ConflictRef.Kind.CLASS_OCCURRENCE, 1, "x", october(5, 9), october(5, 10))

    // Title

    @Test
    fun theTitleIsMondayToSundayOfTheWeek() {
        val cases = listOf(
            Triple(october(5), october(7, 12), "Oct 5 – 11"), // within a month
            Triple(at(2026, 9, 28), october(7, 12), "Sep 28 – Oct 4"), // across two months
            Triple(at(2026, 12, 28), october(7, 12), "Dec 28, 2026 – Jan 3, 2027"), // into another year: both years
            Triple(at(2027, 1, 4), october(7, 12), "Jan 4 – 10, 2027"), // a week of another year
            Triple(at(2026, 12, 28), at(2027, 1, 1, 12), "Dec 28, 2026 – Jan 3, 2027"),
        )
        for ((weekStart, now, expected) in cases) {
            assertEquals("$weekStart", expected, WeekText.title(weekStart, Zones.seoul, now, formatters))
        }
    }

    @Test
    fun theWeekThatEndsSummerTimeStillEndsOnItsSunday() {
        val weekStart = at(2026, 10, 19, zone = Zones.paris)
        assertEquals("Oct 19 – 25", WeekText.title(weekStart, Zones.paris, at(2026, 10, 20, 9, zone = Zones.paris), formatters))
    }

    // Axis and header

    @Test
    fun hoursOnTheAxisFollowTheLocalesClockWithoutAmOrPmMidnightAndTheDaysEndAre12Or00() {
        val cases = listOf(
            Triple("en-US", 8, "8"), Triple("en-US", 12, "12"), Triple("en-US", 14, "2"), Triple("en-US", 0, "12"), Triple("en-US", 24, "12"),
            Triple("fr-FR", 8, "08"), Triple("fr-FR", 14, "14"), Triple("fr-FR", 0, "00"), Triple("fr-FR", 24, "00"),
            Triple("ko-KR", 9, "9"), Triple("ko-KR", 14, "2"), Triple("ko-KR", 0, "12"), Triple("ko-KR", 24, "12"),
            Triple("en-GB", 14, "14"), Triple("en-GB", 0, "00"),
            // The 24-hour switch, as a locale carries it.
            Triple("en-US-u-hc-h23", 14, "14"), Triple("en-US-u-hc-h23", 0, "00"), Triple("en-US-u-hc-h23", 24, "00"),
            Triple("ko-KR-u-hc-h23", 9, "09"), Triple("ko-KR-u-hc-h23", 0, "00"),
        )
        for ((tag, hour, expected) in cases) {
            val cycle = HourCycle.of(Locale.forLanguageTag(tag))
            assertEquals("$tag $hour ($cycle)", expected, WeekText.hourLabel(hour, cycle))
        }
        assertEquals("the device's 24-hour switch wins", HourCycle.TWENTY_FOUR_ZERO_BASED, HourCycle.of(Locale.US, is24HourFormat = true))
        assertEquals("24", WeekText.hourLabel(0, HourCycle.TWENTY_FOUR_ONE_BASED))
        assertEquals("0", WeekText.hourLabel(24, HourCycle.TWELVE_ZERO_BASED))
    }

    @Test
    fun aColumnIsHeadedByItsWeekdayAndTheDayOfTheMonth() {
        val monday = october(5)
        assertEquals("Mon", WeekText.weekdayLabel(monday, Zones.seoul, formatters))
        assertEquals(5, WeekText.dayNumber(monday, Zones.seoul))
        assertEquals(11, WeekText.dayNumber(october(11), Zones.seoul))
        // The same instant is still Sunday the 4th in Paris.
        assertEquals(4, WeekText.dayNumber(monday, Zones.paris))
        assertEquals("Sun", WeekText.weekdayLabel(monday, Zones.paris, formatters))
        assertEquals("Monday, October 5", WeekText.dayDescription(monday, Zones.seoul, formatters))
        assertEquals("Sunday, Oct 11, 4:00 PM", WeekText.slotDescription(october(11, 16), Zones.seoul, formatters))
    }

    // Blocks

    @Test
    fun aBlocksFirstLineIsWhatItIsTheSecondTheRoleOrThePlace() {
        val lesson = ClassOccurrence(1, 1, "Algorithms", null, "A204", october(5, 9), october(5, 10))
        assertEquals(WeekText.BlockLabel("Algorithms", "A204"), WeekText.blockLabel(lesson, strings))

        val roomless = ClassOccurrence(1, 1, "Algorithms", null, "", october(5, 9), october(5, 10))
        assertEquals(WeekText.BlockLabel("Algorithms", null), WeekText.blockLabel(roomless, strings))

        val event = PersonalEvent(1, "Study group", october(5, 9), october(5, 10), false, "Cluster 2", "bring notes", null)
        assertEquals(WeekText.BlockLabel("Study group", "Cluster 2"), WeekText.blockLabel(event, strings))

        val window = SlotWindow(october(5, 9), october(5, 10), 4, emptyList())
        assertEquals(WeekText.BlockLabel("Open slot", null), WeekText.blockLabel(window, strings))
    }

    @Test
    fun anEvaluationShowsItsProjectAndTheRoleAsAnAbbreviationThatFitsTheColumn() {
        val evaluating = evaluation(Evaluation.Role.CORRECTOR, "Philosophers", october(5, 9), october(5, 10))
        assertEquals(WeekText.BlockLabel("Philosophers", "Eval"), WeekText.blockLabel(evaluating, strings))
        val defending = evaluation(Evaluation.Role.CORRECTED, null, october(5, 9), october(5, 10))
        assertEquals(WeekText.BlockLabel("Evaluation", "Def"), WeekText.blockLabel(defending, strings))
        assertEquals("Evaluator", Evaluation.Role.CORRECTOR.localizedName(strings))
        assertEquals("Being evaluated", Evaluation.Role.CORRECTED.localizedName(strings))
        for (role in Evaluation.Role.entries) {
            assertTrue("design.md §5.2: at most 7 Latin letters", role.abbreviation(strings).length <= 7)
        }
    }

    // Accessibility

    @Test
    fun talkBackHearsTheKindTheTitleTheTimeAndAConflict() {
        fun label(item: AgendaItem) = WeekText.accessibilityLabel(item, Zones.seoul, strings, formatters)

        val lesson = ClassOccurrence(1, 1, "Operating systems", null, "B101", october(5, 9), october(5, 10, 30))
        assertEquals("Weekly event, Operating systems, Monday, 9:00 – 10:30 AM", label(lesson))

        val evaluating = evaluation(Evaluation.Role.CORRECTOR, "Philosophers", october(5, 9, 30), october(5, 10), listOf(conflict))
        assertEquals("Evaluation, Philosophers, Evaluator, Monday, 9:30 – 10:00 AM, conflict", label(evaluating))

        val defending = evaluation(Evaluation.Role.CORRECTED, null, october(8, 14), october(8, 14, 45))
        assertEquals("Evaluation, Being evaluated, Thursday, 2:00 – 2:45 PM", label(defending))

        val window = SlotWindow(october(6, 15), october(6, 16), 4, listOf(conflict))
        assertEquals("Open slot, Tuesday, 3:00 – 4:00 PM, conflict", label(window))

        val event = PersonalEvent(1, "Dentist", october(6, 11, 30), october(6, 12, 30), false, null, null, null)
        assertEquals("Event, Dentist, Tuesday, 11:30 AM – 12:30 PM", label(event))
    }

    @Test
    fun anItemThatRunsPastMidnightIsReadWithBothDays() {
        val night = PersonalEvent(1, "Night shift", october(8, 23), october(9, 0, 30), false, null, null, null)
        val label = WeekText.accessibilityLabel(night, Zones.seoul, strings, formatters)
        assertTrue(label, label.startsWith("Event, Night shift, Thursday"))
        assertTrue(label, "11:00 PM – Friday" in label && label.endsWith("12:30 AM"))
    }

    @Test
    fun anAllDayEventIsReadWithItsDaysAndNoTimes() {
        fun label(start: Instant, end: Instant): String {
            val item = PersonalEvent(1, "Hackathon", start, end, true, null, null, null)
            return WeekText.accessibilityLabel(item, Zones.seoul, strings, formatters)
        }
        assertEquals("Event, Hackathon, Friday, October 9", label(october(9), october(10)))
        assertEquals("Event, Hackathon, Friday, October 9 – Saturday, October 10", label(october(9), october(11)))
    }

    @Test
    fun timesAreReadInTheDisplayZone() {
        val window = SlotWindow(october(6, 15), october(6, 16), 4, emptyList())
        assertEquals("Open slot, Tuesday, 8:00 – 9:00 AM", WeekText.accessibilityLabel(window, Zones.paris, strings, formatters))
    }
}
