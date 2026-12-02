package com.weback.robot.schedule

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.MainActivity
import com.weback.robot.WeBackApplication
import com.weback.robot.protocol.SimulatorRobotTransport
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ScheduleDashboardTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun review(minutes: String) {
        compose.onNodeWithText("Add schedule").performScrollTo().performClick()
        compose.onNodeWithText("Countdown").performClick()
        compose.onNodeWithText("Minutes").performTextReplacement(minutes)
        compose.onNodeWithText("Review").performClick()
        compose.onNodeWithText("Confirm").assertIsDisplayed()
    }

    @Test fun recreationKeepsOnlyTheConfirmedRow() {
        review("12")
        compose.onNodeWithText("Confirm").performClick()
        review("7")
        compose.activityRule.scenario.recreate()
        compose.onNodeWithText("Confirm").assertDoesNotExist()
        compose.onNodeWithText("Countdown · 12 minutes").performScrollTo().assertIsDisplayed()
        compose.onAllNodesWithText("Edit").assertCountEquals(1)
        compose.onNodeWithText("Countdown · 7 minutes").assertDoesNotExist()
    }

    @Test fun closingDashboardTransportDismissesReviewAndRemovesEntry() {
        review("12")
        compose.runOnIdle {
            val app = compose.activity.application as WeBackApplication
            val transport = app.container.robotTransport as SimulatorRobotTransport
            transport.close()
            assertNull(scheduleContent(transport))
        }
        compose.onNodeWithText("Confirm").assertDoesNotExist()
        compose.onNodeWithText("Add schedule").assertDoesNotExist()
    }
}
