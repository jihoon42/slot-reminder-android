package com.slotremind.app

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The one UI test (docs/app-android.md §10): the app starts and the four tabs are there. Grows with the steps. */
@RunWith(AndroidJUnit4::class)
class SmokeTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun showsTheFourTabs() {
        // The tab in front says its name twice: in the bar and as its placeholder.
        compose.onAllNodesWithText("Week").assertCountEquals(2)
        for (label in listOf("Upcoming", "Timetable", "Settings")) {
            compose.onNodeWithText(label).assertIsDisplayed()
        }
        compose.onNodeWithText("Settings").performClick()
        compose.onAllNodesWithText("Settings").assertCountEquals(2)
        compose.onNodeWithText("Week").assertIsDisplayed()
    }
}
