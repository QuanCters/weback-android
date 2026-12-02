package com.weback.robot.ui.screens

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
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
class SimulatorLocateTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun explicitLocateOnTrainingRobotReportsOnlyTheFixtureAcknowledgement() {
        val action = compose.onNodeWithText("Locate simulator")
        action.performScrollTo().assertIsDisplayed().assertIsEnabled()
        compose.onNodeWithText("Simulator locate acknowledged").assertDoesNotExist()
        action.performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodes(androidx.compose.ui.test.hasText("Simulator locate acknowledged"))
                .fetchSemanticsNodes().size == 1
        }
    }
}
