package com.slotremind.app.features.widget

import com.slotremind.app.model.WidgetSnapshot
import com.slotremind.app.support.JvmFormatters
import com.slotremind.app.support.Users
import com.slotremind.app.support.XmlStrings
import com.slotremind.app.support.Zones
import com.slotremind.app.support.october
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * iOS `WidgetTextTests` (design.md §4.2): the widget's times in the display zone, English exactly through
 * `JvmFormatters` (the ko/fr ICU output is `FormattersIcuTest`'s, on the emulator) — and the sentences of the
 * three states, which iOS keeps in its view and Android in `WidgetText.content`.
 */
class WidgetTextTest {
    private val strings = XmlStrings.en
    private val formatters = JvmFormatters.en
    private val seoul = Zones.seoul

    /** Wednesday 2026-10-07 12:00 KST. */
    private val now: Instant = Users.fixedNow

    private fun evaluation(
        start: Instant,
        project: String? = "Philosophers",
        role: WidgetSnapshot.Role = WidgetSnapshot.Role.CORRECTOR,
        hasConflict: Boolean = false,
    ) = WidgetSnapshot.Evaluation(id = 1, projectName = project, role = role, beginAt = start, endAt = start.plusSeconds(1800), hasConflict = hasConflict)

    private val thursday = evaluation(october(8, 14))
    private val sixDaysOn = evaluation(october(13, 14))
    private val aWeekOn = evaluation(october(14, 9, 30))

    @Test
    fun whenAnEvaluationBeginsTheWeekdayWithinTheWeekTheDateFromAWeekOn() {
        assertEquals("Thu 2:00 PM", WidgetText.time(thursday, now, seoul, formatters))
        assertEquals("Tue 2:00 PM", WidgetText.time(sixDaysOn, now, seoul, formatters))
        assertEquals("Oct 14, 9:30 AM", WidgetText.time(aWeekOn, now, seoul, formatters))
    }

    @Test
    fun theDayAloneOverTheTimeAloneTheTwoLinesTheWidgetFallsBackTo() {
        assertEquals("Thu", WidgetText.day(thursday, now, seoul, formatters))
        assertEquals("2:00 PM", WidgetText.clock(thursday, seoul, formatters))
        assertTrue(WidgetText.isWithinWeek(thursday, now, seoul))
        assertEquals("Tue", WidgetText.day(sixDaysOn, now, seoul, formatters))
        assertTrue(WidgetText.isWithinWeek(sixDaysOn, now, seoul))
        assertFalse(WidgetText.isWithinWeek(aWeekOn, now, seoul))
        assertEquals("Oct 14", WidgetText.day(aWeekOn, now, seoul, formatters))
        assertEquals("9:30 AM", WidgetText.clock(aWeekOn, seoul, formatters))
    }

    @Test
    fun aWindowAsARangeWithItsWeekday() {
        val window = WidgetSnapshot.SlotWindow(october(8, 14), october(8, 16))
        assertEquals("Thu, 2:00 – 4:00 PM", WidgetText.range(window, seoul, formatters))
        val quarter = WidgetSnapshot.SlotWindow(october(8, 14, 15), october(8, 15, 45))
        assertEquals("Thu, 2:15 – 3:45 PM", WidgetText.range(quarter, seoul, formatters))
    }

    // The sentences (docs/app-ios.md §4.1)

    private fun content(state: WidgetState) = WidgetText.content(state, now, seoul, strings, formatters)

    @Test
    fun signedOutInvitesToTheApp() {
        val content = content(WidgetState.SignedOut)
        val expected = WidgetContent(
            symbol = WidgetSymbol.SIGNED_OUT, label = "Not signed in", title = "Sign in", day = null,
            detail = "Open the app to sign in.", hasConflict = false, detailDescription = null, link = "slotreminder://week",
        )
        assertEquals(expected, content)
    }

    @Test
    fun theNextEvaluationSaysItsProjectWhenItBeginsAndTheRole() {
        val content = content(WidgetState.Evaluation(thursday, isUnderWay = false))
        val expected = WidgetContent(
            symbol = WidgetSymbol.EVALUATION, label = "Next evaluation", title = "Philosophers", day = null,
            detail = "Thu 2:00 PM · Eval", hasConflict = false, detailDescription = null, link = "slotreminder://week?day=2026-10-08",
        )
        assertEquals(expected, content)
    }

    @Test
    fun anEvaluationUnderWaySaysNowAndOneWithoutAProjectIsAnEvaluationTheConflictBadgeFollows() {
        val underWay = evaluation(now.minusSeconds(600), project = null, role = WidgetSnapshot.Role.CORRECTED, hasConflict = true)
        val content = content(WidgetState.Evaluation(underWay, isUnderWay = true))
        assertEquals("Evaluation", content.title)
        assertEquals("Now · Def", content.detail)
        assertEquals(null, content.day)
        assertTrue(content.hasConflict)
        assertEquals("Now · Def, Conflict", content.detailDescription)
        assertEquals("slotreminder://week?day=2026-10-07", content.link)
    }

    @Test
    fun anEvaluationAWeekOnPutsTheDateOnALineOverTheTime() {
        val content = content(WidgetState.Evaluation(evaluation(october(14, 9, 30), role = WidgetSnapshot.Role.CORRECTED), isUnderWay = false))
        assertEquals("Oct 14", content.day)
        assertEquals("9:30 AM · Def", content.detail)
        assertEquals("slotreminder://week?day=2026-10-14", content.link)
    }

    @Test
    fun noEvaluationCountsTheOpenWindowsAndNamesTheNearestOnesRange() {
        val window = WidgetSnapshot.SlotWindow(october(8, 14), october(8, 16))
        val two = content(WidgetState.OpenSlots(2, window))
        val expected = WidgetContent(
            symbol = WidgetSymbol.SLOT_WINDOW, label = "No evaluation", title = "2 open slots", day = null,
            detail = "Thu, 2:00 – 4:00 PM", hasConflict = false, detailDescription = null, link = "slotreminder://week?day=2026-10-08",
        )
        assertEquals(expected, two)
        assertEquals("1 open slot", content(WidgetState.OpenSlots(1, window)).title)
    }

    @Test
    fun noEvaluationAndNoOpenWindowIsAllClear() {
        val content = content(WidgetState.OpenSlots(0, null))
        assertEquals("No evaluation", content.label)
        assertEquals("All clear", content.title)
        assertEquals("No open slots in the next two days", content.detail)
        assertEquals("slotreminder://week", content.link)
    }
}
