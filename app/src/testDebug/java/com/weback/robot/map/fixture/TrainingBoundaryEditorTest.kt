package com.weback.robot.map.fixture

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.MainActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TrainingBoundaryEditorTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun boundaryDraftSurvivesRotationWithoutAWriteOrAnEnforcementClaim() {
        fun tap(label: String) = ui.onNodeWithText(label).performScrollTo().performClick()
        tap("Training boundaries")
        ui.onNodeWithText("Simulator only · no physical enforcement").assertIsDisplayed()
        ui.onNodeWithText("Confirmed training boundaries: 1").assertExists()
        tap("Draft virtual wall")
        ui.onNodeWithText("Draft virtual wall").assertExists()
        ui.onNodeWithText("Confirm add on Training map A").assertIsEnabled()
        ui.activityRule.scenario.recreate()
        ui.onNodeWithText("Confirm add on Training map A").assertIsEnabled()
        ui.onNodeWithText("Training boundary requests: 0").assertExists()
        tap("Cancel confirmation")
        ui.onNodeWithText("Confirmed training boundaries: 1").assertExists()
        ui.onNodeWithText("Training boundary requests: 0").assertExists()
        tap("Close training boundaries")
        ui.onNodeWithText("Confirm add on Training map A").assertDoesNotExist()
    }
}
