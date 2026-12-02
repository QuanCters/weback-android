package com.weback.robot.ui.history

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.MainActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MainActivityHistoryTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun launchAndRecreateDiscardOpenSample() {
        compose.onNodeWithText("Select a device to view its history.").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("View sample history").performScrollTo().performClick()
        compose.onNodeWithText("Run A · 2026-01-01T10:00:00Z").performScrollTo().assertIsDisplayed()
        compose.activityRule.scenario.recreate()
        compose.onNodeWithText("Run A · 2026-01-01T10:00:00Z").assertDoesNotExist()
        compose.onNodeWithText("Select a device to view its history.").performScrollTo().assertIsDisplayed()
    }
}

@RunWith(AndroidJUnit4::class)
class HistoryActivityRelaunchTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun aNewActivityReopensTheOriginalSampleAfterConfirmedRemoval() {
        val row = "Run A · 2026-01-01T10:00:00Z"
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithText("View sample history").performScrollTo().performClick()
            compose.onNodeWithText(row).performScrollTo().performClick()
            compose.onNodeWithText("Remove sample run").performScrollTo().performClick()
            compose.onNodeWithText("Remove").assertIsDisplayed().performClick()
            compose.onNodeWithText(row).assertDoesNotExist()
            compose.onNodeWithText("Load more runs").performScrollTo().performClick()
            compose.onNodeWithText("Run B · 2025-12-31T11:00:00Z").performScrollTo().assertIsDisplayed()
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithText(row).assertDoesNotExist()
            compose.onNodeWithText("Select a device to view its history.").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("View sample history").performScrollTo().performClick()
            compose.onNodeWithText(row).performScrollTo().assertIsDisplayed()
        }
    }
}
