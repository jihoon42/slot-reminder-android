package com.slotremind.app

import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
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

        compose.waitUntil(10_000) { compose.onAllNodesWithTextCount("Upcoming") > 0 }
        for (label in listOf("Week", "Upcoming", "Timetable", "Settings")) {
            compose.onNodeWithText(label).assertIsDisplayed()
        }

        compose.onNodeWithText("Settings").performClick()
        compose.onNodeWithTag("settings.login").assertIsDisplayed()
        compose.onNodeWithText("demo").assertIsDisplayed()
        compose.onNodeWithTag("settings.logOut").performClick()

        compose.waitUntil(10_000) { compose.onAllNodesWithTagCount("login.with42") > 0 }
        compose.onNodeWithTag("login.with42").assertIsDisplayed()
    }
}

private fun androidx.compose.ui.test.junit4.ComposeTestRule.onAllNodesWithTextCount(text: String): Int =
    onAllNodes(androidx.compose.ui.test.hasText(text)).fetchSemanticsNodes().size

private fun androidx.compose.ui.test.junit4.ComposeTestRule.onAllNodesWithTagCount(tag: String): Int =
    onAllNodes(androidx.compose.ui.test.hasTestTag(tag)).fetchSemanticsNodes().size
