package com.weback.robot.ui.history

import androidx.compose.ui.test.assertIsDisplayed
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
class MainActivityHistorySelectionTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun click(tag: String) = compose.onNodeWithTag(tag).performScrollTo().performClick()

    @Test fun observeAndDisconnectInvalidateDashboardSample() {
        compose.onNodeWithText("View sample history").performScrollTo().performClick()
        click("btn_open_pilot_readiness")
        click("btn_start_mock_pilot")
        compose.onNodeWithTag("pilot_input_region").performScrollTo().performTextInput("+1")
        compose.onNodeWithTag("pilot_input_account").performScrollTo().performTextInput("mock-pilot@offline.invalid")
        compose.onNodeWithTag("pilot_input_password").performScrollTo().performTextInput("MockSecret1!")
        click("btn_pilot_submit_login")
        click("btn_pilot_refresh_inventory")
        compose.onNodeWithTag("btn_pilot_close_sheet").performClick()
        val sample = "Source: in-memory fixture · Sample robot"
        compose.onNodeWithText(sample).performScrollTo().assertIsDisplayed()
        click("btn_open_pilot_readiness")
        click("btn_observe_offline_laser_01")
        compose.onNodeWithTag("btn_pilot_close_sheet").performClick()

        compose.onNodeWithText(sample).assertDoesNotExist()
        compose.onNodeWithText("Cleaning history is not available for this device.").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("View sample history").performScrollTo().performClick()
        click("btn_open_pilot_readiness")
        click("btn_pilot_emergency_disconnect")
        compose.onNodeWithTag("btn_pilot_close_sheet").performClick()
        compose.onNodeWithText(sample).assertDoesNotExist()
        compose.onNodeWithText("Select a device to view its history.").performScrollTo().assertIsDisplayed()
    }
}
