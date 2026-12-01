package com.weback.robot.map.fixture

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.MainActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TrainingRoomSelectionTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun cancelledPreviewNeverWritesAndConfirmationNamesTheTrainingTarget() {
        fun tap(text: String) = ui.onNodeWithText(text).performScrollTo().performClick()
        tap("Training rooms")
        tap("Room A")
        ui.onNodeWithText("Confirm Room A on Training map A").assertIsEnabled()
        ui.onNodeWithText("Training requests: 0").assertExists()
        tap("Cancel selection")
        ui.onNodeWithText("Training requests: 0").assertExists()
        tap("Room B")
        tap("Confirm Room B on Training map A")
        ui.onNodeWithText("Training requests: 1").assertExists()
    }
}
