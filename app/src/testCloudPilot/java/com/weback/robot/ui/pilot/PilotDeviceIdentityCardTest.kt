package com.weback.robot.ui.pilot

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.domain.device.DeviceCapabilityClassifier
import com.weback.robot.domain.model.ConnectionState
import com.weback.robot.domain.model.ControlCompatibility
import com.weback.robot.domain.model.DeviceInventoryItem
import com.weback.robot.domain.model.InventoryState
import com.weback.robot.domain.model.RobotMode
import com.weback.robot.domain.model.RobotState
import com.weback.robot.domain.pilot.ObservedOriginSummary
import com.weback.robot.domain.pilot.PilotAbortReason
import com.weback.robot.domain.pilot.PilotEmergencyDisconnectResult
import com.weback.robot.domain.pilot.PilotModeState
import com.weback.robot.domain.pilot.TargetInventorySummary
import com.weback.robot.domain.pilot.ReadOnlyTelemetrySnapshot
import com.weback.robot.ui.theme.WeBackTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PilotDeviceIdentityCardTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test fun partialPilotReportsAgeEachObservedFieldIndependently() {
        val clock = mutableStateOf(35_000L)
        val report = ReadOnlyTelemetrySnapshot("TARGET", "Fixture", "xs-x8-eu", true,
            ControlCompatibility.MvpSupportedShadowWs, batteryPercentage = 0, mode = null, errorCode = 0,
            source = com.weback.robot.domain.pilot.PilotTelemetrySource.WEBSOCKET,
            batteryReceiptMs = 5_000L, errorReceiptMs = 35_000L)
        composeTestRule.setContent {
            PilotReadinessSheet(
                state = PilotSheetUiState(
                    modeState = PilotModeState.Observing("fixture", 90_000L, report),
                    authorizationId = "fixture", modeLabel = "Loopback", approvedAuthOrigin = "",
                    pinnedApiOrigin = null, pinnedWssOrigin = null, remainingObservationMs = 90_000L,
                    connectionState = ConnectionState.Connected(1, 1), inventoryState = InventoryState.Idle,
                    selectedDevice = null, lastAbortReason = null, lastDisconnectResult = null,
                    observationNowMs = clock.value
                ),
                onSubmitCredentials = {}, onCancelCredentialEntry = {}, onRefreshInventory = {},
                onSelectDevice = {}, onEmergencyDisconnect = {}, onDismissSheet = {}
            )
        }
        val card = composeTestRule.onNodeWithTag("pilot_selected_status").performScrollTo()
        card.assertTextContains("Source: read-only WebSocket")
        card.assertTextContains("Battery: 0% | Mode: Unknown | Error: 0")
        card.assertTextContains("Battery receipt age: 30000 ms")
        composeTestRule.runOnIdle { clock.value = 35_001L }
        card.assertTextContains("Battery receipt age: 30001 ms (stale)")
        card.assertTextContains("Error receipt age: 1 ms")
        composeTestRule.runOnIdle { clock.value = 4_999L }
        card.assertTextContains("Battery receipt age unknown")
        card.assertTextContains("Error receipt age unknown")
    }

    @Test fun historicalInventoryBecomesStaleOnlyPastThirtySecondsOfReceiptAge() {
        val receipt = 10_000L
        val now = mutableStateOf(receipt)
        val snapshot = TargetInventorySummary("TARGET", "Fixture", "xs-x8-eu-", true,
            ControlCompatibility.MvpSupportedShadowWs, batteryPercentage = 0, receivedAtElapsedMs = receipt)
        composeTestRule.setContent {
            PilotReadinessSheet(
                state = PilotSheetUiState(
                    modeState = PilotModeState.InventoryVerified("fixture", 120_000L, snapshot),
                    authorizationId = "fixture", modeLabel = "Loopback", approvedAuthOrigin = "",
                    pinnedApiOrigin = null, pinnedWssOrigin = null, remainingObservationMs = 120_000L,
                    connectionState = ConnectionState.Disconnected(), inventoryState = InventoryState.Idle,
                    selectedDevice = null, lastAbortReason = null, lastDisconnectResult = null,
                    isLiveWorkflowActive = true, inventoryReadAgeMs = snapshot.readAgeMs(now.value)
                ),
                onSubmitCredentials = {}, onCancelCredentialEntry = {}, onRefreshInventory = {},
                onSelectDevice = {}, onEmergencyDisconnect = {}, onDismissSheet = {}
            )
        }
        val card = composeTestRule.onNodeWithTag("target_inventory_summary").performScrollTo()
        val stale = "Stale inventory reading"
        for (clock in listOf(39_999L, 40_000L, 40_001L, 9_999L)) {
            composeTestRule.runOnIdle { now.value = clock }
            card.assertTextContains("Historical cloud inventory snapshot", substring = true)
            card.assertTextContains("Snapshot: Battery=0% | Mode=Unavailable | Error=Unavailable")
            if (clock == 40_001L) {
                card.assertTextContains(stale)
            } else {
                composeTestRule.onNodeWithText(stale).assertDoesNotExist()
            }
            if (clock < receipt) card.assertTextContains("Read age unavailable")
        }
    }

    @Test
    fun strictInventoryRendersEachObservedFieldIndependently() {
        val remainingMs = mutableStateOf(60_000L)
        val snapshot = mutableStateOf(
            TargetInventorySummary("TARGET", "Fixture", "xs-x8-eu-", true,
                ControlCompatibility.MvpSupportedShadowWs, mode = RobotMode.CHARGING)
        )
        composeTestRule.setContent {
            PilotReadinessSheet(
                state = PilotSheetUiState(
                    modeState = PilotModeState.InventoryVerified("fixture", remainingMs.value, snapshot.value),
                    authorizationId = "fixture", modeLabel = "Loopback", approvedAuthOrigin = "",
                    pinnedApiOrigin = null, pinnedWssOrigin = null, remainingObservationMs = remainingMs.value,
                    connectionState = ConnectionState.Disconnected(), inventoryState = InventoryState.Idle,
                    selectedDevice = null, lastAbortReason = null, lastDisconnectResult = null,
                    isLiveWorkflowActive = true
                ),
                onSubmitCredentials = {}, onCancelCredentialEntry = {}, onRefreshInventory = {},
                onSelectDevice = {}, onEmergencyDisconnect = {}, onDismissSheet = {}
            )
        }
        val summary = composeTestRule.onNodeWithTag("target_inventory_summary").performScrollTo()
        summary.assertTextContains("Read age unavailable", substring = true)
        summary.assertTextContains("Historical cloud inventory snapshot", substring = true)
        summary.assertTextContains("Battery=Unavailable | Mode=CHARGING | Error=Unavailable", substring = true)
        val unavailable = "Cleaning duration, area and progress are unavailable from this inventory snapshot."
        fun assertExactInventoryText(snapshotLine: String) {
            summary.assertTextEquals(
                "Authorized Target Robot (Read-Only Inventory, Zero WS)",
                "Fixture [TARGET]",
                "subType=xs-x8-eu- | admin=true | MvpSupportedShadowWs",
                "Historical cloud inventory snapshot · Device update time unknown",
                "Read age unavailable",
                snapshotLine,
                unavailable
            )
        }
        assertExactInventoryText("Snapshot: Battery=Unavailable | Mode=CHARGING | Error=Unavailable")
        summary.assertTextContains(unavailable)
        val timer = composeTestRule.onNodeWithTag("pilot_observation_timer")
        timer.assertTextContains("Observation Remaining: 01:00")
        composeTestRule.runOnIdle {
            remainingMs.value = 1_000L
            snapshot.value = snapshot.value.copy(batteryPercentage = 0, mode = null, errorCode = 0)
        }
        timer.assertTextContains("Observation Remaining: 00:01")
        summary.assertTextContains(unavailable)
        summary.assertTextContains("Battery=0% | Mode=Unavailable | Error=0", substring = true)
        assertExactInventoryText("Snapshot: Battery=0% | Mode=Unavailable | Error=0")
    }

    @Test
    fun testDisplaysAuthSummaryEndpointReviewInventoryStatusTimerAndEmergencyDisconnect() {
        val laserItem = DeviceInventoryItem(
            thingName = "raw_secret_thing_001",
            subType = "xs-x8-eu",
            nickname = "Living Laser",
            isAdmin = true,
            capability = DeviceCapabilityClassifier.classify("xs-x8-eu"),
            initialState = RobotState("Living Laser", 88, RobotMode.CLEAN)
        )
        var killSwitchClicked = false

        composeTestRule.setContent {
            WeBackTheme(dynamicColor = false) {
                PilotReadinessSheet(
                    state = PilotSheetUiState(
                        modeState = PilotModeState.Observing(
                            authorizationId = "FCT004-PILOT-20261125-01",
                            remainingWindowMs = 1_500_000L,
                            selectedSnapshot = ReadOnlyTelemetrySnapshot(
                                thingNameRedacted = "LASER_TAG_01",
                                nickname = "Living Laser",
                                normalizedSubType = "xs-x8-eu-",
                                isAdmin = true,
                                compatibility = ControlCompatibility.MvpSupportedShadowWs,
                                batteryPercentage = 88,
                                mode = RobotMode.CLEAN,
                                errorCode = 0
                            )
                        ),
                        authorizationId = "FCT004-PILOT-20261125-01",
                        modeLabel = "OFFLINE / MOCK PILOT BOUNDARY",
                        approvedAuthOrigin = "https://user.grit-cloud.com:443/prod/oauth",
                        pinnedApiOrigin = "https://api-us.grit-cloud.com:443",
                        pinnedWssOrigin = "wss://wss-us.grit-cloud.com:443",
                        quarantinedSummary = ObservedOriginSummary(
                            apiOrigin = "https://dyn-api.example.invalid:443",
                            wssOrigin = "wss://dyn-wss.example.invalid:443",
                            provenanceVerified = false,
                            quarantineReason = "PROVENANCE_REQUIRED"
                        ),
                        remainingObservationMs = 1_500_000L,
                        connectionState = ConnectionState.Connected(epoch = 2L, generation = 1L),
                        inventoryState = InventoryState.Loaded(listOf(laserItem), epoch = 2L),
                        selectedDevice = laserItem,
                        lastAbortReason = PilotAbortReason.UserEmergencyDisconnect,
                        lastDisconnectResult = PilotEmergencyDisconnectResult(
                            networkRevokedImmediately = true,
                            storageCleared = false,
                            incompleteStorageReason = "TOMBSTONE_WRITE_FAILED",
                            restoredOfflineSimulator = true,
                            serverSideTokenRevocationClaimed = false
                        )
                    ),
                    passwordBuffer = EphemeralPasswordBuffer(),
                    onSubmitCredentials = {},
                    onCancelCredentialEntry = {},
                    onRefreshInventory = {},
                    onSelectDevice = {},
                    onEmergencyDisconnect = { killSwitchClicked = true },
                    onDismissSheet = {}
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("pilot_mode_badge").assertIsDisplayed().assertTextContains("OFFLINE / MOCK", substring = true)
        composeTestRule.onNodeWithTag("pilot_auth_summary").performScrollTo().assertIsDisplayed().assertTextContains("FCT004-PILOT-20261125-01", substring = true)
        composeTestRule.onNodeWithTag("pilot_observation_timer").performScrollTo().assertIsDisplayed().assertTextContains("25:00", substring = true)
        composeTestRule.onNodeWithTag("pilot_endpoint_review").performScrollTo().assertIsDisplayed().assertTextContains("https://user.grit-cloud.com:443/prod/oauth", substring = true)
        composeTestRule.onNodeWithTag("pilot_device_list").performScrollTo().assertIsDisplayed().assertTextContains("Living Laser", substring = true)
        composeTestRule.onNodeWithTag("pilot_selected_status").performScrollTo().assertIsDisplayed().assertTextContains("88%", substring = true)
        composeTestRule.onNodeWithTag("pilot_disconnect_status").performScrollTo().assertIsDisplayed().assertTextContains("TOMBSTONE_WRITE_FAILED", substring = true)

        // Raw thing_name must NEVER leak in UI; redacted tag is shown instead
        composeTestRule.onNodeWithText("raw_secret_thing_001", substring = true).assertDoesNotExist()
        composeTestRule.onNodeWithTag("pilot_device_list").assertTextContains("LASER_TAG_01", substring = true)

        composeTestRule.onNodeWithTag("btn_pilot_emergency_disconnect").performScrollTo().performClick()
        assertTrue(killSwitchClicked)
    }
}
