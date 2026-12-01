package com.weback.robot.map.fixture

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.MainActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UncalibratedEditorNavigationTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun tapCell(x: Int, y: Int) {
        ui.onNodeWithTag("fixture_region_grid").performScrollTo().performTouchInput {
            click(Offset(width * (x + 0.5f) / 8, height * (y + 0.5f) / 8))
        }
    }

    @Test fun uncalibratedSelectionRejectsOldConfirmAndNewGeometryUntilACalibratedMapIsReselected() {
        ui.onNodeWithText("Simulator regions").performScrollTo().performClick()
        val confirm = ui.onNodeWithText("Confirm region")
        tapCell(2, 2)
        val stale = requireNotNull(confirm.assertIsEnabled().fetchSemanticsNode().config[SemanticsActions.OnClick].action)

        ui.onNodeWithText("Use uncalibrated training map").performScrollTo().performClick()
        ui.onNodeWithText("Target: Training map B").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Calibration unavailable").performScrollTo().assertIsDisplayed()
        ui.runOnIdle { stale() }
        for (rectangle in listOf(false, true)) {
            if (rectangle) ui.onNodeWithText("Rectangle").performScrollTo().performClick()
            tapCell(1, 2)
            if (rectangle) tapCell(4, 5)
            val draft = if (rectangle) "Rectangle: (1, 2) to (4, 5) px" else "Spot: (1, 2) px"
            ui.onNodeWithText(draft).performScrollTo().assertIsDisplayed()
            confirm.assertIsNotEnabled().performTouchInput { click() }
            ui.onNodeWithText("Simulator writes: 0").performScrollTo().assertIsDisplayed()
        }

        ui.onNodeWithText("Use calibrated training map").performScrollTo().performClick()
        ui.onNodeWithText("Target: Training map A").performScrollTo().assertIsDisplayed()
        confirm.assertIsNotEnabled()
        ui.onNode(hasText("Spot") and hasAnyAncestor(isDialog())).performScrollTo().performClick()
        tapCell(2, 2)
        confirm.assertIsEnabled().performClick()
        ui.onNodeWithText("Simulator writes: 1").performScrollTo().assertIsDisplayed()
    }

    @Test fun repeatedMapSelectionCannotSwitchBackOrClearANewerFirstCorner() {
        ui.onNodeWithText("Simulator regions").performScrollTo().performClick()
        val switch = ui.onNodeWithText("Use uncalibrated training map").performScrollTo()
        val saved = requireNotNull(switch.fetchSemanticsNode().config[SemanticsActions.OnClick].action)
        switch.performClick()
        ui.onNodeWithText("Rectangle").performScrollTo().performClick()
        tapCell(1, 2)
        ui.runOnIdle { saved() }
        ui.onNodeWithText("Target: Training map B").performScrollTo().assertIsDisplayed()
        tapCell(4, 5)
        ui.onNodeWithText("Rectangle: (1, 2) to (4, 5) px").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Confirm region").assertIsNotEnabled()
        ui.onNodeWithText("Simulator writes: 0").performScrollTo().assertIsDisplayed()
    }

    @Test fun aCellActionFromBDoesNotSelectACellInTheNewCalibration() {
        ui.onNodeWithText("Simulator regions").performScrollTo().performClick()
        ui.onNodeWithText("Use uncalibrated training map").performScrollTo().performClick()
        val grid = ui.onNodeWithTag("fixture_region_grid")
        tapCell(1, 2)
        ui.onNodeWithText("Spot: (1, 2) px").performScrollTo().assertIsDisplayed()
        val saved = grid.fetchSemanticsNode().config[SemanticsActions.CustomActions]
            .single { it.label == "Select cell" }.action
        ui.onNodeWithText("Use calibrated training map").performScrollTo().performClick()
        ui.runOnIdle { saved() }
        ui.onNodeWithText("Confirm region").assertIsNotEnabled()
        grid.assertContentDescriptionEquals("Training grid, 8 by 8, cursor (0, 0)")
        ui.onNodeWithText("Simulator writes: 0").performScrollTo().assertIsDisplayed()
        tapCell(3, 4)
        ui.onNodeWithText("Confirm region").assertIsEnabled().performClick()
        ui.onNodeWithText("Simulator writes: 1").performScrollTo().assertIsDisplayed()
    }
}
