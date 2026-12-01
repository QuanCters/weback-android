package com.weback.robot.provisioning

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.MainActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TrainingProvisioningActivityTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun openingMakesNoPermissionRequestAndDenialLeavesTheOriginalTrainingNetwork() {
        ui.onNodeWithText("Simulator provisioning").performScrollTo().performClick()
        ui.onNodeWithText("Client network: network-A").assertIsDisplayed()
        ui.onNodeWithText("Allow training permission").assertDoesNotExist()
        ui.onNodeWithText("Use training BLE").performClick()
        ui.onNodeWithText("Training permission: nearby device").assertIsDisplayed()
        ui.onNodeWithText("Deny").performClick()
        ui.onNodeWithText("Training permission denied").assertIsDisplayed()
        ui.onNodeWithText("Client network: network-A").assertIsDisplayed()
        ui.onNodeWithText("Confirm training setup").assertDoesNotExist()
    }

    @Test fun confirmationIdentifiesTheModelAndSelectedTransport() {
        ui.onNodeWithText("Simulator provisioning").performScrollTo().performClick()
        for (transport in listOf("BLE", "SoftAP")) {
            ui.onNodeWithText("Use training $transport").performClick()
            ui.onNodeWithText("Allow training permission").performClick()
            ui.onNodeWithText("Training robot · $transport").assertIsDisplayed()
            ui.onNodeWithText("Confirm training setup").assertIsNotEnabled()
            ui.onNodeWithText("Close").performClick()
            ui.onNodeWithText("Simulator provisioning").performScrollTo().performClick()
        }
    }
}
