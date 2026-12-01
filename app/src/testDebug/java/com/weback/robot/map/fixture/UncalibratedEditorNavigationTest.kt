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
}
