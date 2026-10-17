package com.slotremind.app

import android.content.Intent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import com.slotremind.app.services.UiTestOptions
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The one UI test (docs/app-android.md §10, iOS `SmokeTests`): under the `uiTesting` extras the app talks to the
 * fake server, so the reviewer login succeeds with any code — login screen → reviewer login → the five tabs → the
 * Home tab shows the month's counted time, the first baseline's progress row and the fake server's exam, whose row
 * opens the exam sheet (name, conflict count, the open slot) and back closes it → the Week grid shows the fake
 * server's evaluation block (TalkBack label included), the block opens its detail sheet
 * and back closes it, next week's slot window opens the same sheet, the arrows, a swipe and "Today" move the week
 * → the Upcoming list shows its open slot and, further down, the evaluation, whose row opens the same sheet →
 * the Timetable tab lists the sample set, a class is added to it and the grid shows the class; a second class on
 * the same time is refused under its cell and thrown away → the class's block opens its sheet and "Edit" its
 * editor over the sheet → a long press on an empty spot of the grid adds an event, the grid shows it and its
 * Upcoming row opens the detail sheet and from there its editor → Settings shows who is logged in → log out → the
 * login screen. Grows with the steps.
 */
@RunWith(AndroidJUnit4::class)
class SmokeTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private lateinit var scenario: ActivityScenario<MainActivity>

    @Before
    fun launch() {
        val intent = Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
            .putExtra(UiTestOptions.UI_TESTING, true)
        scenario = ActivityScenario.launch(intent)
    }

    @After
    fun close() {
        scenario.close()
    }

    @Test
    fun reviewerLoginShowsTheFiveTabsAndLogsOut() {
        compose.onNodeWithTag("login.with42").assertIsDisplayed()
        compose.onNodeWithTag("login.reviewer").performClick()
        compose.onNodeWithTag("reviewerAccessCode").performTextInput("review-code")
        compose.onNodeWithTag("reviewer.logIn").performClick()

        compose.waitUntil(10_000) { compose.onAllNodes(tab("Upcoming")).fetchSemanticsNodes().isNotEmpty() }
        for (label in listOf("Home", "Week", "Upcoming", "Timetable", "Settings")) {
            compose.onNode(tab(label)).assertIsDisplayed()
        }

        // The Home tab is the first one (1.1): the month's counted time, the first baseline's progress row, and the
        // fake server's weekly exam — the nearest one not over, with the Friday class it overlaps and the slot left
        // open during it. Its row opens the exam sheet; back closes it (no button, app-android.md §3.2).
        waitFor(hasTestTag("home.logtime"))
        compose.onNodeWithTag("home.baseline.40").assertExists()
        val examRow = hasTestTagStarting("home.exam.")
        waitFor(examRow)
        compose.onAllNodes(examRow)[0].assert(hasText("Exam Rank 02")).performClick()
        val examSummary = hasTestTag("exam.summary")
        waitFor(examSummary)
        for (part in listOf("Exam Rank 02", "1 conflict")) {
            compose.onNode(examSummary).assert(hasText(part, substring = true))
        }
        compose.onNode(hasTestTagStarting("exam.openSlot.")).assertExists()
        Espresso.pressBack()
        waitUntilGone(examSummary)

        // The Week tab. The fake server hangs its week on the hour the grid opens at, so the Monday evaluation is in
        // this week whatever the time of day; the grid opens an hour before now, so the block may have to be
        // scrolled to.
        compose.onNode(tab("Week")).performClick()
        val evaluation = hasTestTagStarting("week.block.") and hasContentDescription("Philosophers", substring = true)
        compose.waitUntil(10_000) { compose.onAllNodes(evaluation).fetchSemanticsNodes().isNotEmpty() }
        val label = compose.onNode(evaluation).fetchSemanticsNode().config[SemanticsProperties.ContentDescription].first()
        assertTrue(label, label.startsWith("Evaluation, Philosophers, Evaluator, Monday"))
        assertTrue(label, label.endsWith("conflict"))
        compose.onNode(evaluation).performScrollTo().performClick()

        // A block opens its detail sheet: the summary on top; back closes it (no button, app-android.md §3.2).
        val summary = hasTestTag("detail.summary")
        compose.waitUntil(5_000) { compose.onAllNodes(summary).fetchSemanticsNodes().isNotEmpty() }
        for (part in listOf("Philosophers", "Evaluator", "1 conflict")) {
            compose.onNode(summary).assert(hasText(part, substring = true))
        }
        Espresso.pressBack()
        compose.waitUntil(5_000) { compose.onAllNodes(summary).fetchSemanticsNodes().isEmpty() }

        // The title is the week's range: the arrows change it, Today brings it back. Next week also holds the slot
        // window to open: an open window loses the part that has begun (docs/app-ios.md §4), so by the end of a
        // week this week's are gone, while next week's are whole whatever the time.
        val thisWeek = title()
        compose.onNodeWithTag("week.next").performClick()
        compose.waitUntil(5_000) { title() != thisWeek }
        val slotWindow = hasTestTagStarting("week.block.") and hasContentDescription("Open slot", substring = true)
        compose.waitUntil(10_000) { compose.onAllNodes(slotWindow).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodes(slotWindow)[0].performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(summary).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(summary).assert(hasText("Open slot", substring = true))
        Espresso.pressBack()
        compose.waitUntil(5_000) { compose.onAllNodes(summary).fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithTag("week.today").performClick()
        compose.waitUntil(5_000) { title() == thisWeek }

        // A swipe over the grid moves the week too, and Today comes back.
        compose.onNodeWithTag("week.grid").performTouchInput { swipeLeft() }
        compose.waitUntil(5_000) { title() != thisWeek }
        assertNotEquals(thisWeek, title())
        compose.onNodeWithTag("week.today").performClick()
        compose.waitUntil(5_000) { title() == thisWeek }

        // The Upcoming tab: the open slot, and the evaluation — the list is lazy and the next Philosophers can be a
        // week away, so it is scrolled to. A row opens the same detail sheet as a block of the grid.
        compose.onNode(tab("Upcoming")).performClick()
        val rows = hasTestTagStarting("upcoming.row.")
        compose.waitUntil(10_000) { compose.onAllNodes(rows and hasText("Open slot")).fetchSemanticsNodes().isNotEmpty() }
        val evaluationRow = rows and hasText("Philosophers")
        compose.onNodeWithTag("upcoming.list").performScrollToNode(evaluationRow)
        compose.onAllNodes(evaluationRow)[0].assert(hasText("Evaluator", substring = true)).performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(summary).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(summary).assert(hasText("Philosophers", substring = true))
        Espresso.pressBack()
        compose.waitUntil(5_000) { compose.onAllNodes(summary).fetchSemanticsNodes().isEmpty() }

        // The Timetable tab: the sample set, then a class added to it — on Saturday, where the sample has no class
        // whatever hour the week hangs on — and the set lists it.
        compose.onNode(tab("Timetable")).performClick()
        waitFor(hasTestTag("timetable.set.1"))
        compose.onNodeWithTag("timetable.set.1").performClick()
        waitFor(hasTestTag("timetable.item.1"))
        compose.onNodeWithTag("timetable.set.add").performClick()
        waitFor(hasTestTag("timetable.item.title"))
        compose.onNodeWithTag("timetable.item.title").performTextInput("Rust workshop")
        compose.onNodeWithTag("timetable.cell.0.day").performClick()
        waitFor(hasText("Saturday"))
        compose.onNodeWithText("Saturday").performClick()
        compose.onNodeWithTag("timetable.item.save").performClick()
        waitUntilGone(hasTestTag("timetable.item.title"))
        waitFor(hasText("Rust workshop"))

        // A second class on the same day and time: the server's 409 is said under the cell, the form stays, and
        // closing asks before it throws the class away.
        compose.onNodeWithTag("timetable.set.add").performClick()
        waitFor(hasTestTag("timetable.item.title"))
        compose.onNodeWithTag("timetable.item.title").performTextInput("Clash")
        compose.onNodeWithTag("timetable.cell.0.day").performClick()
        waitFor(hasText("Saturday"))
        compose.onNodeWithText("Saturday").performClick()
        compose.onNodeWithTag("timetable.item.save").performClick()
        waitFor(hasTestTag("form.issue") and hasText("Overlaps another time in this timetable."))
        compose.onNodeWithTag("timetable.item.title").assertIsDisplayed()
        // Back, once the keyboard is down, asks like the close button does: there is something to lose.
        Espresso.closeSoftKeyboard()
        Espresso.pressBack()
        waitFor(hasTestTag("editor.discard"))
        compose.onNodeWithTag("editor.discard").performClick()
        waitUntilGone(hasTestTag("timetable.item.title"))

        // The grid shows the class that was saved.
        compose.onNode(tab("Week")).performClick()
        val newClass = hasTestTagStarting("week.block.") and hasContentDescription("Weekly event, Rust workshop, Saturday", substring = true)
        waitFor(newClass)

        // The class's block opens its sheet, and "Edit" the class editor over the sheet, with the class in it.
        // Closing the editor leaves the sheet; back closes that.
        compose.onAllNodes(newClass)[0].performScrollTo().performClick()
        waitFor(summary)
        compose.onNode(summary).assert(hasText("Rust workshop", substring = true))
        compose.onNodeWithTag("detail.edit").performClick()
        waitFor(hasTestTag("timetable.item.title") and hasText("Rust workshop"))
        compose.onNodeWithTag("editor.close").performClick()
        waitUntilGone(hasTestTag("timetable.item.title"))
        compose.onNode(summary).assertExists()
        Espresso.pressBack()
        waitUntilGone(summary)

        // An event from a long press on an empty spot: next week's Sunday — always ahead, inside the Upcoming
        // tab's two weeks, and free at the evaluation's hour — then its block, and its row in Upcoming.
        compose.onNodeWithTag("week.next").performClick()
        compose.waitUntil(5_000) { title() != thisWeek }
        compose.waitForIdle()
        waitFor(evaluation)
        compose.onAllNodes(evaluation)[0].performScrollTo()
        val hour = compose.onAllNodes(evaluation)[0].fetchSemanticsNode().boundsInRoot.center.y
        val layer = compose.onNodeWithTag("week.pressLayer").fetchSemanticsNode()
        // Pressed through the root, in its coordinates: the layer is far taller than the screen, and what a
        // position inside a node that is scrolled and clipped is counted from is not something to guess at.
        val sunday = Offset(layer.positionInRoot.x + layer.size.width * 6.5f / 7f, hour)
        compose.onRoot().performTouchInput { longClick(sunday) }
        waitFor(hasTestTag("week.menu.addEvent"))
        compose.onNodeWithTag("week.placeholder").assertExists()
        compose.onNodeWithTag("week.menu.addEvent").performClick()
        waitFor(hasTestTag("event.title"))
        compose.onNodeWithTag("week.placeholder").assertDoesNotExist()
        compose.onNodeWithTag("event.title").performTextInput("Board games")
        compose.onNodeWithTag("event.save").performClick()
        waitUntilGone(hasTestTag("event.title"))
        waitFor(hasTestTagStarting("week.block.") and hasContentDescription("Event, Board games, Sunday", substring = true))
        compose.onNodeWithTag("week.today").performClick()
        compose.waitUntil(5_000) { title() == thisWeek }

        // The fake server numbers the events it creates from 5000: this is the first and only one. Its row opens
        // the sheet, which has "Edit" for an event; the editor comes up with the event in it.
        compose.onNode(tab("Upcoming")).performClick()
        val eventRow = hasTestTag("upcoming.row.event:5000")
        waitFor(rows)
        compose.onNodeWithTag("upcoming.list").performScrollToNode(eventRow)
        compose.onNode(eventRow).performClick()
        waitFor(summary)
        compose.onNode(summary).assert(hasText("Board games", substring = true))
        compose.onNodeWithTag("detail.edit").performClick()
        waitFor(hasTestTag("event.title") and hasText("Board games"))
        compose.onNodeWithTag("editor.close").performClick()
        waitUntilGone(hasTestTag("event.title"))
        Espresso.pressBack()
        waitUntilGone(summary)

        compose.onNode(tab("Settings")).performClick()
        compose.onNodeWithTag("settings.login").assertIsDisplayed()
        compose.onNodeWithText("demo").assertIsDisplayed()
        compose.onNodeWithTag("settings.logOut").performClick()

        compose.waitUntil(10_000) { compose.onAllNodes(hasTestTag("login.with42")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("login.with42").assertIsDisplayed()
    }

    private fun waitFor(matcher: SemanticsMatcher, timeoutMillis: Long = 10_000) {
        compose.waitUntil(timeoutMillis) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun waitUntilGone(matcher: SemanticsMatcher, timeoutMillis: Long = 10_000) {
        compose.waitUntil(timeoutMillis) { compose.onAllNodes(matcher).fetchSemanticsNodes().isEmpty() }
    }

    /** A tab of the bottom bar: the selectable item with that label (a screen may show the same word as its title). */
    private fun tab(label: String) = hasText(label) and isSelectable()

    /** The Week tab's title: the range of the week on screen. */
    private fun title(): String =
        compose.onNodeWithTag("week.title").fetchSemanticsNode().config[SemanticsProperties.Text].joinToString { it.text }

    private fun hasTestTagStarting(prefix: String) = SemanticsMatcher("testTag starts with $prefix") { node ->
        node.config.getOrNull(SemanticsProperties.TestTag)?.startsWith(prefix) == true
    }
}
