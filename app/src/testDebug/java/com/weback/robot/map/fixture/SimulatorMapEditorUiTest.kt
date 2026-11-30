package com.weback.robot.map.fixture

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.MainActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SimulatorMapEditorUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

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
        compose.onNodeWithText("Confirm region").assertIsEnabled()
    }
}
