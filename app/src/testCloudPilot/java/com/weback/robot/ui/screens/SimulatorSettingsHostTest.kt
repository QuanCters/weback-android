package com.weback.robot.ui.screens

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.BuildConfig
import com.weback.robot.MainActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SimulatorSettingsHostTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun waterReadbackInDebugWorkspaceAndSettingsHiddenInPilotSheet() {
        val water = compose.onNodeWithTag("settings_WATER_23")
        if (BuildConfig.BUILD_TYPE == "debug") {
            water.performScrollTo().assertIsDisplayed().performClick()
            compose.onNodeWithText("Water flow reported: Unknown").assertExists()
            compose.onNodeWithTag("settings_WATER_apply").performScrollTo().performClick()
            compose.waitUntil(5000) {
                compose.onAllNodes(androidx.compose.ui.test.hasText("Water flow reported: High"))
                    .fetchSemanticsNodes().isNotEmpty()
            }
        } else {
            water.assertDoesNotExist()
        }
        compose.onNodeWithTag("btn_open_pilot_readiness").performScrollTo().performClick()
        compose.onNodeWithTag("pilot_mode_badge").assertIsDisplayed()
        water.assertDoesNotExist()
    }
}
