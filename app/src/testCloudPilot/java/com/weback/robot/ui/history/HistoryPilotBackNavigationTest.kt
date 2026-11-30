package com.weback.robot.ui.history

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.MainActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HistoryPilotBackNavigationTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun backClosesPilotSheetBeforeSampleHistoryDetail() {
        ui.onNodeWithText("View sample history").performScrollTo().performClick()
        ui.onNodeWithText("Run A · 2026-01-01T10:00:00Z").performScrollTo().performClick()
        ui.onNodeWithTag("btn_open_pilot_readiness").performScrollTo().performClick()
        ui.onNodeWithTag("pilot_mode_badge").assertIsDisplayed()

        ui.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        ui.onNodeWithTag("pilot_mode_badge").assertDoesNotExist()
        ui.onNodeWithText("Run A").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Back to runs").performScrollTo().assertIsDisplayed()
    }
}
