package com.weback.robot.map.fixture

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.MainActivity
import com.weback.robot.WeBackApplication
import com.weback.robot.protocol.SimulatorRobotTransport
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TrainingDialogEntryTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun savedRoomsEntryCannotReopenADismissedDialog() {
        checkDismissal("Training rooms", "Close training rooms", "Training requests: 0")
    }

    @Test fun savedRegionsEntryCannotReopenADismissedDialog() {
        checkDismissal("Simulator regions", "Close", "Simulator writes: 0")
    }

    private fun checkDismissal(title: String, closeLabel: String, zeroWrites: String) {
        val transport = (ui.activity.application as WeBackApplication)
            .container.robotTransport as SimulatorRobotTransport
        val entry = ui.onNodeWithText(title)
        val close = ui.onNodeWithText(closeLabel)
        val savedEntry = requireNotNull(entry.assertIsEnabled().fetchSemanticsNode().config[SemanticsActions.OnClick].action)
        entry.performScrollTo().performClick()
        val dismiss = requireNotNull(close.assertIsEnabled().fetchSemanticsNode().config[SemanticsActions.OnClick].action)
        ui.runOnIdle {
            dismiss()
            savedEntry()
        }
        close.assertDoesNotExist()
        entry.performScrollTo().performClick()
        ui.onNodeWithText(zeroWrites).assertExists()
        assertFalse(transport.commandSession.state.value.reserved)
        close.assertIsEnabled().performClick()
        close.assertDoesNotExist()
    }
}
