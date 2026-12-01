package com.weback.robot.map.fixture

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import com.weback.robot.WeBackApplication
import com.weback.robot.protocol.SimulatorRobotTransport
import com.weback.robot.domain.model.RobotCommand
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.MainActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import android.os.Looper
import java.time.Duration
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class SimulatorMapEditorUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    // The transport-owned reply is posted on Android's main looper, outside the Compose clock.
    private fun deliverScheduledReport() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250))
    }

    private fun tapCell(x: Int, y: Int) {
        compose.onNodeWithTag("fixture_region_grid").performScrollTo().performTouchInput {
            click(Offset(width * (x + 0.5f) / 8, height * (y + 0.5f) / 8))
        }
    }

    @Test fun dashboardPreviewsTheTargetAndOnlyConfirmationRecordsTheSpot() {
        compose.onNodeWithText("Simulator regions").performScrollTo().performClick()
        compose.onNodeWithText("Target: Training map A").assertIsDisplayed()
        tapCell(2, 2)
        compose.onNodeWithText("Spot: (2, 2) px").assertExists()
        compose.onNodeWithText("Simulator writes: 0").assertExists()
        compose.onNodeWithText("Undo").performScrollTo().performClick()
        compose.onNodeWithText("Confirm region").assertIsNotEnabled()
        tapCell(2, 2)
        compose.onNodeWithText("Cancel draft").performScrollTo().performClick()
        compose.onNodeWithText("Simulator writes: 0").assertExists()
        tapCell(2, 2)
        compose.onNodeWithText("Confirm region").assertIsDisplayed().assertIsEnabled().performClick()
        compose.onNodeWithText("Simulator writes: 1").assertExists()
        deliverScheduledReport()
        compose.waitUntil(5000) {
            compose.onAllNodesWithText("Fixture report: (2.0, 5.0) cm").fetchSemanticsNodes().size == 1
        }
        compose.onNodeWithText("Confirm region").assertIsNotEnabled()
        compose.onNodeWithText("Close").performClick()
        compose.onNodeWithTag("fixture_region_grid").assertDoesNotExist()
    }

    @Test fun rectanglePreviewNeedsTwoOrderedCornersAndNeverWritesDuringEditing() {
        compose.onNodeWithText("Simulator regions").performScrollTo().performClick()
        compose.onNodeWithText("Rectangle").performClick()
        tapCell(4, 5)
        compose.onNodeWithText("Confirm region").assertIsNotEnabled()
        tapCell(1, 2)
        compose.onNodeWithText("Confirm region").assertIsNotEnabled()
        compose.onNodeWithText("Cancel draft").performScrollTo().performClick()
        tapCell(1, 2)
        tapCell(4, 5)
        compose.onNodeWithText("Rectangle: (1, 2) to (4, 5) px").assertExists()
        compose.onNodeWithText("Simulator writes: 0").assertExists()
        compose.onNodeWithText("Confirm region").assertIsEnabled().performClick()
        compose.onNodeWithText("Simulator writes: 1").assertExists()
        deliverScheduledReport()
        compose.waitUntil(5000) {
            compose.onAllNodesWithText("Fixture report: (1.0, 5.0) to (4.0, 2.0) cm").fetchSemanticsNodes().size == 1
        }
    }
    private fun openSpot() {
        compose.onNodeWithText("Simulator regions").performScrollTo().performClick()
        tapCell(2, 2)
    }

    @Test fun retainedConfirmationCannotSubmitAReplacementPreview() {
        openSpot()
        val action = requireNotNull(compose.onNodeWithText("Confirm region").assertIsEnabled()
            .fetchSemanticsNode().config[SemanticsActions.OnClick].action)
        tapCell(3, 1)
        compose.onNodeWithText("Spot: (3, 1) px").assertExists()
        compose.runOnIdle { action() }
        compose.onNodeWithText("Simulator writes: 0").assertExists()
        compose.onNodeWithText("Confirm region").performClick()
        compose.onNodeWithText("Simulator writes: 1").assertExists()
    }

    @Test fun reopenRetainsTheSameSubmittedWriteAndItsIndependentReport() {
        openSpot()
        compose.onNodeWithText("Confirm region").performClick()
        compose.onNodeWithText("Close").performClick()
        compose.onNodeWithText("Simulator regions").performScrollTo().performClick()
        compose.onNodeWithText("Simulator writes: 1").assertExists()
        deliverScheduledReport()
        compose.waitUntil(5000) {
            compose.onAllNodesWithText("Fixture report: (2.0, 5.0) cm").fetchSemanticsNodes().size == 1
        }
    }

    @Test fun occupiedAndUnreconciledAdmissionDisableConfirmWithoutWriting() {
        openSpot()
        val transport = (compose.activity.application as WeBackApplication).container.robotTransport as SimulatorRobotTransport
        val owner = Any()
        val id = compose.runOnIdle { requireNotNull(transport.commandSession.admit(owner, RobotCommand.CLEAN, 0L) { transport.robotState.value }) }
        compose.onNodeWithText("Confirm region").assertIsNotEnabled()
        compose.onNodeWithText("Simulator writes: 0").assertExists()
        compose.runOnIdle {
            transport.commandSession.accept(owner, id)
            transport.commandSession.settle(owner, RobotCommand.CLEAN, id, null, 100L) { transport.robotState.value }
        }
        compose.onNodeWithText("Confirm region").assertIsNotEnabled()
        compose.onNodeWithText("Simulator writes: 0").assertExists()
    }

    @Test fun undoingAPartialOrCompleteReplacementRestoresThePreviousRectangleWithoutSending() {
        compose.onNodeWithText("Simulator regions").performScrollTo().performClick()
        compose.onNodeWithText("Rectangle").performClick()
        tapCell(1, 2)
        tapCell(4, 5)
        for (complete in listOf(false, true)) {
            tapCell(2, 3)
            compose.onNodeWithText("Confirm region").assertIsNotEnabled()
            if (complete) {
                tapCell(6, 7)
                compose.onNodeWithText("Rectangle: (2, 3) to (6, 7) px").assertExists()
            }
            compose.onNodeWithText("Undo").performScrollTo().performClick()
            compose.onNodeWithText("Rectangle: (1, 2) to (4, 5) px").assertExists()
            compose.onNodeWithText("Confirm region").assertIsEnabled()
            compose.onNodeWithText("Simulator writes: 0").assertExists()
        }
    }

    @Test fun queuedConfirmAfterUndoingAnIdenticalRectangleCannotReserveOrWrite() {
        compose.onNodeWithText("Simulator regions").performScrollTo().performClick()
        compose.onNodeWithText("Rectangle").performClick()
        repeat(2) {
            tapCell(1, 2)
            tapCell(4, 5)
        }
        val confirm = compose.onNodeWithText("Confirm region")
        val discarded = requireNotNull(confirm.assertIsEnabled()
            .fetchSemanticsNode().config[SemanticsActions.OnClick].action)
        compose.onNodeWithText("Undo").performScrollTo().performClick()
        compose.onNodeWithText("Rectangle: (1, 2) to (4, 5) px").assertExists()
        compose.runOnIdle { discarded() }
        compose.onNodeWithText("Simulator writes: 0").assertExists()
        val transport = (compose.activity.application as WeBackApplication).container.robotTransport as SimulatorRobotTransport
        compose.runOnIdle { org.junit.Assert.assertFalse(transport.commandSession.state.value.reserved) }
        confirm.assertIsEnabled().performClick()
        compose.onNodeWithText("Simulator writes: 1").assertExists()
        deliverScheduledReport()
        compose.onNodeWithText("Fixture report: (1.0, 5.0) to (4.0, 2.0) cm").assertExists()
    }
}
