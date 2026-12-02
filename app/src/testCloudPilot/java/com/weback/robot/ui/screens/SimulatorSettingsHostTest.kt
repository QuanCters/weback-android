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
import com.weback.robot.WeBackApplication
import com.weback.robot.protocol.SimulatorRobotTransport
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SimulatorSettingsHostTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun waterReadbackInDebugWorkspaceAndSettingsHiddenInPilotSheet() {
        val sim = (compose.activity.application as WeBackApplication).container.robotTransport as SimulatorRobotTransport
        val sentinels = listOf("settings_SUCTION_4", "settings_SUCTION_apply", "settings_MODE_31", "settings_MODE_apply")
        for (launch in 0..1) {
            if (launch == 1) compose.activityRule.scenario.recreate()
            for (tag in sentinels) {
                val node = compose.onNodeWithTag(tag)
                if (BuildConfig.BUILD_TYPE == "debug") node.performScrollTo().assertIsDisplayed()
                else node.assertDoesNotExist()
            }
            assertSame(null, sim.settingFeedback.value.request)
        }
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
        val before = sim.settingFeedback.value.request
        compose.onNodeWithTag("btn_open_pilot_readiness").performScrollTo().performClick()
        compose.onNodeWithTag("pilot_mode_badge").assertIsDisplayed()
        water.assertDoesNotExist()
        for (tag in sentinels) compose.onNodeWithTag(tag).assertDoesNotExist()
        assertSame(before, sim.settingFeedback.value.request)
    }
}
