package com.weback.robot.ui.pilot

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.domain.device.DeviceCapabilityClassifier
import com.weback.robot.domain.model.ConnectionState
import com.weback.robot.domain.model.DeviceInventoryItem
import com.weback.robot.domain.model.InventoryState
import com.weback.robot.domain.model.RobotState
import com.weback.robot.domain.pilot.ReadOnlyTelemetrySnapshot
import com.weback.robot.domain.pilot.PilotModeState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReadOnlyInventoryManagementTest {
    @get:Rule val ui = createComposeRule()

    @Test fun adminAndUnknownDeviceRowsOfferOnlyReadOnlyInventoryActions() {
        val laser = DeviceInventoryItem("laser_a", "xs-x8-eu", "Fixture laser", true,
            capability = DeviceCapabilityClassifier.classify("xs-x8-eu"), initialState = RobotState())
        val unknown = DeviceInventoryItem("other_b", "unknown", "Fixture unknown", true,
            capability = DeviceCapabilityClassifier.classify("unknown"))
        val calls = mutableListOf<String>()
        var selected by mutableStateOf<DeviceInventoryItem?>(null)
        val observed = ReadOnlyTelemetrySnapshot(
            thingNameRedacted = "Fixture A", nickname = "Fixture laser", normalizedSubType = "xs-x8-eu",
            isAdmin = true, compatibility = laser.capability.compatibility,
            batteryPercentage = null, mode = null, errorCode = null
        )
        ui.setContent {
            PilotReadinessSheet(state = PilotSheetUiState(
                modeState = PilotModeState.Observing("fixture", 90_000L, selected?.let { observed }),
                authorizationId = "fixture", modeLabel = "Mock", approvedAuthOrigin = "",
                pinnedApiOrigin = null, pinnedWssOrigin = null, remainingObservationMs = 90_000L,
                connectionState = if (selected == null) ConnectionState.Disconnected() else ConnectionState.Connected(1L, 1L),
                inventoryState = InventoryState.Loaded(listOf(laser, unknown), epoch = 1L),
                selectedDevice = selected, lastAbortReason = null, lastDisconnectResult = null),
                onSubmitCredentials = { error("Unexpected sign-in") },
                onCancelCredentialEntry = { error("Unexpected cancellation") },
                onRefreshInventory = { calls += "refresh" },
                onSelectDevice = { thing ->
                    calls += "observe $thing"
                    selected = listOf(laser, unknown).single { it.thingName == thing }
                },
                onEmergencyDisconnect = { error("Unexpected disconnect") },
                onDismissSheet = { error("Unexpected dismissal") })
        }
        fun assertOnlyReadActions() {
            val controls = ui.onAllNodes(hasClickAction() and hasAnyAncestor(hasTestTag("pilot_device_list")))
                .fetchSemanticsNodes().map { it.config.getOrElse(SemanticsProperties.TestTag) { "<untagged>" } }
            assertEquals(listOf("btn_observe_laser_a", "btn_pilot_refresh_inventory"), controls.sorted())
        }
        ui.onNodeWithText("No active read-only telemetry observation", useUnmergedTree = true).assertExists()
        assertOnlyReadActions()
        for (name in listOf("Fixture laser [", "Fixture unknown [")) {
            ui.onNodeWithText(name, substring = true, useUnmergedTree = true).performScrollTo()
                .assertIsDisplayed().performTouchInput { click() }
        }
        ui.runOnIdle { assertEquals(emptyList<String>(), calls) }
        ui.onNodeWithTag("btn_pilot_refresh_inventory").performScrollTo().performClick()
        ui.onNodeWithTag("btn_observe_laser_a").performScrollTo().performClick()
        ui.runOnIdle { assertEquals(listOf("refresh", "observe laser_a"), calls) }
        ui.onNodeWithText("Robot: Fixture laser (Fixture A)", useUnmergedTree = true).assertExists()
        ui.onNodeWithText("Fixture laser [Fixture A]", useUnmergedTree = true).assertExists()
        assertOnlyReadActions()
    }
}
