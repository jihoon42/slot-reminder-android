package com.slotremind.app

import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.slotremind.app.services.UiTestOptions
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The one UI test (docs/app-android.md §10, iOS `SmokeTests`): under the `uiTesting` extras the app talks to the
 * fake server, so the reviewer login succeeds with any code — login screen → reviewer login → the four tabs →
 * Settings shows who is logged in → log out → the login screen. Grows with the steps.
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
    fun reviewerLoginShowsTheFourTabsAndLogsOut() {
        compose.onNodeWithTag("login.with42").assertIsDisplayed()
        compose.onNodeWithTag("login.reviewer").performClick()
        compose.onNodeWithTag("reviewerAccessCode").performTextInput("review-code")
        compose.onNodeWithTag("reviewer.logIn").performClick()

        compose.waitUntil(10_000) { compose.onAllNodes(tab("Upcoming")).fetchSemanticsNodes().isNotEmpty() }
        for (label in listOf("Week", "Upcoming", "Timetable", "Settings")) {
            compose.onNode(tab(label)).assertIsDisplayed()
        }

        compose.onNode(tab("Settings")).performClick()
        compose.onNodeWithTag("settings.login").assertIsDisplayed()
        compose.onNodeWithText("demo").assertIsDisplayed()
        compose.onNodeWithTag("settings.logOut").performClick()

        compose.waitUntil(10_000) { compose.onAllNodes(hasTestTag("login.with42")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("login.with42").assertIsDisplayed()
    }

    /** A tab of the bottom bar: the selectable item with that label (a screen may show the same word as its title). */
    private fun tab(label: String) = hasText(label) and isSelectable()
}
