package com.weback.robot.ui.history

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.MainActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HistoryBackNavigationTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun backFromRemovalReviewPreservesTheRunDetail() {
        ui.onNodeWithText("View sample history").performScrollTo().performClick()
        ui.onNodeWithText("Run A · 2026-01-01T10:00:00Z").performScrollTo().performClick()
        ui.onNodeWithText("Remove sample run").performScrollTo().performClick()
        ui.onNodeWithText("Remove sample run A?").assertIsDisplayed()

        ui.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        ui.onNodeWithText("Remove sample run A?").assertDoesNotExist()
        ui.onNodeWithText("Back to runs").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Run A").performScrollTo().assertIsDisplayed()
    }

    @Test fun backFromRunReturnsToListThenDeviceHistory() {
        val row = "Run A · 2026-01-01T10:00:00Z"
        ui.onNodeWithText("View sample history").performScrollTo().performClick()
        ui.onNodeWithText(row).performScrollTo().performClick()
        ui.onNodeWithText("Run A").performScrollTo().assertIsDisplayed()

        ui.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        ui.onNodeWithText("Back to runs").assertDoesNotExist()
        ui.onNodeWithText(row).performScrollTo().assertIsDisplayed()

        ui.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        ui.onNodeWithText(row).assertDoesNotExist()
        ui.onNodeWithText("Select a device to view its history.").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("View sample history").performScrollTo().assertIsDisplayed()
    }
}
