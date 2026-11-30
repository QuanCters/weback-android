package com.weback.robot.ui.history

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CleaningHistoryPanelTest {
    @get:Rule val compose = createComposeRule()

    @Test fun sampleDetailsPagingAndConfirmedRemoval() {
        compose.setContent { CleaningHistoryPanel("selected") }
        compose.onNodeWithText("Cleaning history is not available for this device.").assertIsDisplayed()
        compose.onNodeWithText("View sample history").performClick()
        compose.onNodeWithText("Source: in-memory fixture · Sample robot").assertIsDisplayed()
        compose.onNodeWithText("Load more runs").performClick()
        val row = "Run B · 2025-12-31T11:00:00Z"
        compose.onNodeWithText(row).performClick()
        for (label in listOf("Start (UTC): 2025-12-31T11:00:00Z", "End (UTC): Not available",
            "Duration: Not available", "Area: Not available", "Outcome: Unknown")) {
            compose.onNodeWithText(label).assertIsDisplayed()
        }
        compose.onNodeWithText("Remove sample run").performClick()
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("Run B").assertIsDisplayed()
        compose.onNodeWithText("Remove sample run").performClick()
        compose.onNodeWithText("Remove").performClick()
        compose.onNodeWithText(row).assertDoesNotExist()
        compose.onNodeWithText("Run A · 2026-01-01T10:00:00Z").assertIsDisplayed()
    }

    @Test fun changingDeviceInvalidatesPendingConfirmation() {
        val device = mutableStateOf("first")
        compose.setContent { CleaningHistoryPanel(device.value) }
        compose.onNodeWithText("View sample history").performClick()
        compose.onNodeWithText("Run A · 2026-01-01T10:00:00Z").performClick()
        compose.onNodeWithText("Remove sample run").performClick()
        compose.onNodeWithText("Remove sample run A?").assertIsDisplayed()
        compose.runOnIdle { device.value = "second" }
        compose.onNodeWithText("Remove").assertDoesNotExist()
        compose.onNodeWithText("Cleaning history is not available for this device.").assertIsDisplayed()
    }
}
