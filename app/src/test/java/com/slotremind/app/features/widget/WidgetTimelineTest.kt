package com.slotremind.app.features.widget

import com.slotremind.app.model.LoginLink
import com.slotremind.app.model.WidgetSnapshot
import com.slotremind.app.support.Users
import com.slotremind.app.support.Zones
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * iOS `WidgetTimelineTests` (docs/app-ios.md §4.1) as tables: the state at a moment and the link each state opens.
 * The timeline entries and transitions of iOS are not ported — a `RemoteViews` widget has no timeline
 * (app-android.md §4 "위젯").
 */
class WidgetTimelineTest {
    /** Wednesday 2026-10-07 12:00 KST. */
    private val now: Instant = Users.fixedNow

    /** `minutes` after [now]. */
    private fun at(minutes: Int): Instant = now.plusSeconds(minutes * 60L)

    private fun evaluation(id: Long, from: Int, to: Int) = WidgetSnapshot.Evaluation(
        id = id, projectName = "Project $id", role = WidgetSnapshot.Role.CORRECTOR, beginAt = at(from), endAt = at(to), hasConflict = false,
    )

    private fun window(from: Int, to: Int) = WidgetSnapshot.SlotWindow(at(from), at(to))

    /** Two evaluations (13:00–13:30, 15:00–15:30) and two windows (12:30–14:00, 16:00–17:00). */
    private val firstEvaluation = evaluation(1, from = 60, to = 90)
    private val secondEvaluation = evaluation(2, from = 180, to = 210)
    private val earlyWindow = window(from = 30, to = 120)
    private val lateWindow = window(from = 240, to = 300)
    private val full = WidgetSnapshot(now, listOf(firstEvaluation, secondEvaluation), listOf(earlyWindow, lateWindow))
    private val slotsOnly = WidgetSnapshot(now, emptyList(), listOf(earlyWindow, lateWindow))
    private val empty = WidgetSnapshot(now, emptyList(), emptyList())

    /** A row: the name, the snapshot, the moment in minutes after noon, and the state then. */
    private data class StateCase(val name: String, val snapshot: WidgetSnapshot?, val minutes: Int, val expected: WidgetState)

    private val stateTable = listOf(
        StateCase("no snapshot", null, 0, WidgetState.SignedOut),
        StateCase("before the first evaluation", full, 0, WidgetState.Evaluation(firstEvaluation, isUnderWay = false)),
        StateCase("as it begins", full, 60, WidgetState.Evaluation(firstEvaluation, isUnderWay = true)),
        StateCase("a minute before it ends", full, 89, WidgetState.Evaluation(firstEvaluation, isUnderWay = true)),
        StateCase("as it ends: the next one", full, 90, WidgetState.Evaluation(secondEvaluation, isUnderWay = false)),
        StateCase("after the last: the windows left", full, 210, WidgetState.OpenSlots(1, lateWindow)),
        StateCase("windows only, both ahead", slotsOnly, 0, WidgetState.OpenSlots(2, earlyWindow)),
        StateCase("the nearer one under way, cut to the quarter hour", slotsOnly, 37, WidgetState.OpenSlots(2, window(45, 120))),
        StateCase("as the nearer one ends", slotsOnly, 120, WidgetState.OpenSlots(1, lateWindow)),
        StateCase("after both", slotsOnly, 300, WidgetState.OpenSlots(0, null)),
        StateCase("nothing at all", empty, 0, WidgetState.OpenSlots(0, null)),
    )

    @Test
    fun theStateAtAMoment() {
        for (row in stateTable) {
            assertEquals(row.name, row.expected, WidgetTimeline.state(row.snapshot, at(row.minutes), Zones.seoul))
        }
    }

    /** Thursday 02:00–02:30 KST: 840 minutes after Wednesday noon. */
    private val thursdayEvaluation = evaluation(1, from = 840, to = 870)

    /** (name, state, the link). */
    private val linkTable = listOf(
        Triple("signed out", WidgetState.SignedOut, "slotreminder://week"),
        Triple("an evaluation on Thursday", WidgetState.Evaluation(thursdayEvaluation, isUnderWay = false), "slotreminder://week?day=2026-10-08"),
        Triple("a window today", WidgetState.OpenSlots(2, earlyWindow), "slotreminder://week?day=2026-10-07"),
        Triple("no window", WidgetState.OpenSlots(0, null), "slotreminder://week"),
    )

    @Test
    fun theLinkAStateOpensTheWeekTabAtTheDayOfWhatIsShown() {
        for ((name, state, expected) in linkTable) {
            assertEquals(name, expected, WidgetLink.url(state, Zones.seoul))
        }
    }

    @Test
    fun theWidgetsLinkUsesTheAppsSchemeAndTheDayInTheDisplayZone() {
        assertEquals(LoginLink.SCHEME, WidgetLink.SCHEME)
        // Thursday 01:00 KST is still Wednesday in Paris.
        val state = WidgetState.OpenSlots(1, window(from = 780, to = 840))
        assertEquals("slotreminder://week?day=2026-10-08", WidgetLink.url(state, Zones.seoul))
        assertEquals("slotreminder://week?day=2026-10-07", WidgetLink.url(state, Zones.paris))
    }
}
