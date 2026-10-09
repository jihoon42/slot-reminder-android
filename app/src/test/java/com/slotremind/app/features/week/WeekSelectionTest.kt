package com.slotremind.app.features.week

import com.slotremind.app.model.PersonalEvent
import com.slotremind.app.model.SlotWindow
import com.slotremind.app.support.Zones
import com.slotremind.app.support.at
import com.slotremind.app.support.october
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * iOS `WeekSelectionTests`: moving between weeks in the grid (docs/app-ios.md §4): the arrows and swipes, "Today",
 * and what overlays an empty grid. The placeholder case builds its items by hand (iOS used `SampleAgenda`, step 3).
 */
class WeekSelectionTest {
    private fun monday(month: Int, day: Int, zone: ZoneId = Zones.seoul): Instant = at(2026, month, day, zone = zone)

    @Test
    fun theGridFollowsTheWeekWithTodayInItUntilTheUserMoves() {
        val selection = WeekSelection()
        assertNull(selection.pinned)
        assertEquals(monday(10, 5), selection.weekStart(monday(10, 5)))
        assertEquals("a new week turns it over", monday(10, 12), selection.weekStart(monday(10, 12)))
        assertTrue(selection.showsCurrentWeek(monday(10, 5)))
    }

    @Test
    fun aTappedNotificationShowsTheWeekWithItsDayInItFollowingTodayWhenItIsThisWeek() {
        val current = monday(10, 5)
        var selection = WeekSelection().showing(weekContaining = monday(10, 15), current = current, zone = Zones.seoul)
        assertEquals(monday(10, 12), selection.weekStart(current))
        assertEquals(monday(10, 12), selection.pinned)
        selection = selection.showing(weekContaining = monday(10, 4), current = current, zone = Zones.seoul)
        assertEquals("a Sunday belongs to the week before", monday(9, 28), selection.weekStart(current))
        selection = selection.showing(weekContaining = monday(10, 7), current = current, zone = Zones.seoul)
        assertNull("this week: followed, not pinned", selection.pinned)
    }

    @Test
    fun movingGoesByWholeWeeksAndComingBackToThisWeekFollowsTodayAgain() {
        val current = monday(10, 5)
        var selection = WeekSelection().moved(by = 1, current = current, zone = Zones.seoul)
        assertEquals(monday(10, 12), selection.weekStart(current))
        assertFalse(selection.showsCurrentWeek(current))
        selection = selection.moved(by = 2, current = current, zone = Zones.seoul)
        assertEquals(monday(10, 26), selection.weekStart(current))
        selection = selection.moved(by = -4, current = current, zone = Zones.seoul)
        assertEquals(monday(9, 28), selection.weekStart(current))
        selection = selection.moved(by = 1, current = current, zone = Zones.seoul)
        assertNull("back on the current week", selection.pinned)
        assertTrue(selection.showsCurrentWeek(current))
    }

    @Test
    fun aWeekIsSevenLocalDaysAlsoAcrossTheEndOfSummerTime() {
        val current = monday(10, 19, Zones.paris)
        val next = WeekSelection().moved(by = 1, current = current, zone = Zones.paris).weekStart(current)
        assertEquals(monday(10, 26, Zones.paris), next)
        assertEquals("that week has 25 hours on its Sunday", Duration.ofHours(169), Duration.between(current, next))
    }

    @Test
    fun todayGoesBackToThisWeekFromAnotherOneAndScrollsToNowOnThisWeek() {
        val current = monday(10, 5)
        var selection = WeekSelection()
        assertEquals(WeekSelection.TodayAction.SCROLL_TO_NOW, selection.todayAction(current))
        selection = selection.moved(by = -1, current = current, zone = Zones.seoul)
        assertEquals(WeekSelection.TodayAction.SHOW_CURRENT_WEEK, selection.todayAction(current))
        selection = selection.showingCurrentWeek()
        assertNull(selection.pinned)
        assertEquals(WeekSelection.TodayAction.SCROLL_TO_NOW, selection.todayAction(current))
    }

    @Test
    fun aWeekTheUserMovedToBecomesTheCurrentOneWhenItsMondayComes() {
        val selection = WeekSelection().moved(by = 1, current = monday(10, 5), zone = Zones.seoul)
        assertTrue(selection.showsCurrentWeek(monday(10, 12)))
        assertEquals(WeekSelection.TodayAction.SCROLL_TO_NOW, selection.todayAction(monday(10, 12)))
    }

    @Test
    fun aDragChangesTheWeekOnlyWhenItIsLongAndClearlySideways() {
        val cases: List<Triple<Float, Float, Int?>> = listOf(
            Triple(-80f, 10f, 1), Triple(80f, -10f, -1), Triple(-48f, 0f, 1), Triple(48f, 20f, -1),
            Triple(-47f, 0f, null), Triple(-80f, 40f, null), Triple(-80f, -60f, null), Triple(0f, 300f, null), Triple(30f, 200f, null),
        )
        for ((dx, dy, expected) in cases) {
            assertEquals("($dx, $dy)", expected, WeekSwipe.weekDelta(dx, dy))
        }
    }

    /** What `WeekFirstScroll` answers to a run of events: the grid coming on screen, or the week on it becoming loaded or not. */
    private sealed interface FirstScrollEvent {
        data class Appeared(val isLoaded: Boolean) : FirstScrollEvent

        data class LoadedChanged(val isLoaded: Boolean) : FirstScrollEvent
    }

    private fun firstScrolls(events: List<FirstScrollEvent>): List<Boolean> {
        val scroll = WeekFirstScroll()
        return events.map { event ->
            when (event) {
                is FirstScrollEvent.Appeared -> scroll.appeared(event.isLoaded)
                is FirstScrollEvent.LoadedChanged -> scroll.loadedChanged(event.isLoaded)
            }
        }
    }

    @Test
    fun theGridScrollsToItsFirstPositionWhenItFirstShowsAndOnceMoreWhenItsWeekHasLoaded() {
        val scrolls = firstScrolls(
            listOf(
                FirstScrollEvent.Appeared(isLoaded = false), // on screen before the week is read
                FirstScrollEvent.LoadedChanged(isLoaded = true), // the week arrived, from the cache or the server
                FirstScrollEvent.LoadedChanged(isLoaded = false), // moved to a week that is not loaded yet
                FirstScrollEvent.LoadedChanged(isLoaded = true), // only the first week that loads
                FirstScrollEvent.Appeared(isLoaded = true), // coming back to the tab is not a first time
            ),
        )
        assertEquals(listOf(true, true, false, false, false), scrolls)
    }

    @Test
    fun aWeekThatWasAlreadyLoadedWhenTheGridAppearedIsNotScrolledASecondTime() {
        val scrolls = firstScrolls(
            listOf(FirstScrollEvent.Appeared(isLoaded = true), FirstScrollEvent.LoadedChanged(isLoaded = false), FirstScrollEvent.LoadedChanged(isLoaded = true)),
        )
        assertEquals(listOf(true, false, false), scrolls)
    }

    @Test
    fun nothingScrollsForAWeekThatLoadsBeforeTheGridIsOnScreen() {
        val scrolls = firstScrolls(
            listOf(FirstScrollEvent.LoadedChanged(isLoaded = true), FirstScrollEvent.Appeared(isLoaded = true), FirstScrollEvent.LoadedChanged(isLoaded = true)),
        )
        assertEquals(listOf(false, true, false), scrolls)
    }

    @Test
    fun anEmptyGridSaysWhyLoadingTheFirstTimeNothingScheduledOnceLoaded() {
        val weekStart = monday(10, 5)
        val empty = WeekLayout(emptyList(), weekStart, Zones.seoul)
        val busy = WeekLayout(listOf(SlotWindow(october(6, 15), october(6, 16), 4, emptyList())), weekStart, Zones.seoul)
        val allDayOnly = WeekLayout(
            listOf(PersonalEvent(1, "Hackathon", october(9), october(10), true, null, null, null)), weekStart, Zones.seoul,
        )

        assertEquals(WeekPlaceholder.LOADING, WeekPlaceholder.make(isLoaded = false, isLoading = true, layout = empty))
        assertNull("could not be loaded", WeekPlaceholder.make(isLoaded = false, isLoading = false, layout = empty))
        assertEquals(WeekPlaceholder.EMPTY, WeekPlaceholder.make(isLoaded = true, isLoading = false, layout = empty))
        assertEquals("a refresh under way", WeekPlaceholder.EMPTY, WeekPlaceholder.make(isLoaded = true, isLoading = true, layout = empty))
        assertNull(WeekPlaceholder.make(isLoaded = true, isLoading = false, layout = busy))
        assertNull(WeekPlaceholder.make(isLoaded = true, isLoading = false, layout = allDayOnly))
    }
}
