package com.weback.robot.ui.pilot

import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.MainActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FixtureCleaningMetricsScreenTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun confirmedCleaningTotalsAppearOnlyOnTheObservedMockDevice() {
        fun click(tag: String) = rule.onNodeWithTag(tag).performScrollTo().performClick()
        click("btn_open_pilot_readiness")
        click("btn_start_mock_pilot")
        for ((tag, value) in listOf("pilot_input_region" to "+1",
            "pilot_input_account" to "mock-pilot@offline.invalid", "pilot_input_password" to "MockSecret1!")) {
            rule.onNodeWithTag(tag).performScrollTo().performTextInput(value)
        }
        click("btn_pilot_submit_login")
        click("btn_pilot_refresh_inventory")
        rule.onNodeWithText("Cleaning duration: 60 s").assertDoesNotExist()
        click("btn_observe_offline_laser_01")
        rule.onNodeWithTag("pilot_selected_status").performScrollTo()
            .assertTextContains("Cleaning source: training-cleaning-v1 (offline fixture)")
            .assertTextContains("Cleaning duration: 60 s")
            .assertTextContains("Cleaned area: 2.5 m²")
            .assertTextContains("Cleaning progress: 25%")
    }
}
