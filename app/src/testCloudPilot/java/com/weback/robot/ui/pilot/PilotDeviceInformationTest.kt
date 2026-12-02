package com.weback.robot.ui.pilot

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.domain.model.ConnectionState
import com.weback.robot.domain.model.ControlCompatibility
import com.weback.robot.domain.model.InventoryState
import com.weback.robot.domain.pilot.PilotModeState
import com.weback.robot.domain.pilot.TargetInventorySummary
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PilotDeviceInformationTest {
    @get:Rule val compose = createComposeRule()

    @Test fun deviceInformationFollowsVerifiedSelectionAndWithdrawsOnExit() {
        val reported = TargetInventorySummary(
            "FIRST", "Rapido R8S", "rapido-r8s-", true, ControlCompatibility.MvpSupportedShadowWs
        )
        val mode = mutableStateOf<PilotModeState>(PilotModeState.InventoryVerified("test", 30_000, reported))
        compose.setContent {
            PilotReadinessSheet(
                state = PilotSheetUiState(
                    modeState = mode.value, authorizationId = "test", modeLabel = "Loopback",
                    approvedAuthOrigin = "", pinnedApiOrigin = null, pinnedWssOrigin = null,
                    remainingObservationMs = 30_000, connectionState = ConnectionState.Disconnected(),
                    inventoryState = InventoryState.Idle, selectedDevice = null, lastAbortReason = null,
                    lastDisconnectResult = null, isLiveWorkflowActive = true,
                    targetInventorySummary = reported
                ),
                onSubmitCredentials = {}, onCancelCredentialEntry = {}, onRefreshInventory = {},
                onSelectDevice = { error("Reading device information must not change selection") },
                onEmergencyDisconnect = {}, onDismissSheet = {}
            )
        }
        fun openDetails() = compose.onNodeWithText("Device information").performScrollTo().performClick()
        openDetails()
        compose.onNodeWithText("Source: read-only cloud inventory").assertIsDisplayed()
        compose.onNodeWithText("Model: Rapido R8S").assertIsDisplayed()
        compose.onNodeWithText("Installed firmware: Unknown").assertIsDisplayed()
        compose.onNodeWithText("Hardware board: Unknown").assertIsDisplayed()
        compose.onNodeWithText("Device settings unavailable").assertIsDisplayed()
        compose.onNodeWithText("Filter: Unavailable").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Brush: Unavailable").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Mop: Unavailable").performScrollTo().assertIsDisplayed()
        compose.onAllNodes(hasAnyAncestor(isDialog()) and hasClickAction()).assertCountEquals(1)

        compose.runOnIdle {
            mode.value = PilotModeState.InventoryVerified("test", 30_000, reported.copy(thingNameRedacted = "SAME_MODEL"))
        }
        compose.onAllNodes(isDialog()).assertCountEquals(0)
        openDetails()
        compose.onNodeWithText("Model: Rapido R8S").assertIsDisplayed()

        // A matching nickname and brand prefix do not establish a retail model.
        compose.runOnIdle {
            mode.value = PilotModeState.InventoryVerified("test", 30_000, reported.copy(
                thingNameRedacted = "SECOND", normalizedSubType = "rapido-other-"
            ))
        }
        compose.onNodeWithText("Model: Rapido R8S").assertDoesNotExist()
        openDetails()
        compose.onNodeWithText("Model: Unknown").assertIsDisplayed()
        compose.onNodeWithText("Filter: Unavailable").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("warranty", substring = true, ignoreCase = true).assertDoesNotExist()
        compose.onNodeWithText("service required", substring = true, ignoreCase = true).assertDoesNotExist()
        compose.runOnIdle { mode.value = PilotModeState.OfflineDefault }
        compose.onNodeWithText("Model: Unknown").assertDoesNotExist()
        compose.onNodeWithText("Device information").assertDoesNotExist()
    }
}
