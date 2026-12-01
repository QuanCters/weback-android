package com.weback.robot.ui.pilot

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.domain.model.ConnectionState
import com.weback.robot.domain.model.ConnectivityError
import com.weback.robot.domain.model.InventoryState
import com.weback.robot.domain.pilot.PilotModeState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PilotInventoryStatePresentationTest {
    @get:Rule val ui = createComposeRule()

    @Test fun mockInventoryStatesRenderWithoutStartingActions() {
        var inventory by mutableStateOf<InventoryState>(InventoryState.Idle)
        ui.setContent {
            PilotReadinessSheet(
                state = PilotSheetUiState(
                    modeState = PilotModeState.Observing("fixture", 90_000L, null),
                    authorizationId = "fixture", modeLabel = "Mock", approvedAuthOrigin = "",
                    pinnedApiOrigin = null, pinnedWssOrigin = null, remainingObservationMs = 90_000L,
                    connectionState = ConnectionState.Disconnected(), inventoryState = inventory,
                    selectedDevice = null, lastAbortReason = null, lastDisconnectResult = null
                ),
                onSubmitCredentials = { error("Unexpected sign-in") },
                onCancelCredentialEntry = { error("Unexpected cancellation") },
                onRefreshInventory = { error("Unexpected refresh") },
                onSelectDevice = { error("Unexpected selection") },
                onEmergencyDisconnect = { error("Unexpected disconnect") },
                onDismissSheet = { error("Unexpected dismissal") },
                onStartMockPilot = { error("Unexpected mock start") },
                onStartShortMockPilot = { error("Unexpected short mock start") }
            )
        }
        fun shown(text: String) = ui.onNodeWithText(text, useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        shown("Idle (No active pilot inventory)")
        ui.runOnIdle { inventory = InventoryState.Loading }
        shown("Loading inventory...")
        ui.runOnIdle { inventory = InventoryState.Empty }
        shown("No devices returned")
        ui.runOnIdle { inventory = InventoryState.Error(ConnectivityError.NetworkUnavailable, 1L) }
        shown("Inventory error: NETWORK_UNAVAILABLE")
    }
}
