package com.weback.robot.ui.pilot

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.MainActivity
import com.weback.robot.app.pilot.observedSnapshot
import com.weback.robot.domain.device.DeviceCapabilityClassifier
import com.weback.robot.domain.model.ConnectionState
import com.weback.robot.domain.model.DeviceInventoryItem
import com.weback.robot.domain.model.InventoryState
import com.weback.robot.domain.model.SessionCredentials
import com.weback.robot.domain.pilot.PilotModeState
import com.weback.robot.protocol.ws.FixtureCleaningReport
import com.weback.robot.protocol.ws.FixtureMetric
import com.weback.robot.protocol.ws.OfflineFixtureRealtimeTransport
import org.junit.Assert.assertTrue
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
        val readings = listOf("Cleaning source: training-cleaning-v1 (offline fixture)",
            "Cleaning duration: 60 s", "Cleaned area: 2.5 m²", "Cleaning progress: 25%")
        fun countReadings(expected: Int) {
            for (text in readings) rule.onAllNodesWithText(text, useUnmergedTree = true).assertCountEquals(expected)
        }
        countReadings(0)
        click("btn_observe_offline_laser_01")
        rule.onNodeWithTag("pilot_selected_status").performScrollTo()
            .assertTextContains("Cleaning source: training-cleaning-v1 (offline fixture)")
            .assertTextContains("Cleaning duration: 60 s")
            .assertTextContains("Cleaned area: 2.5 m²")
            .assertTextContains("Cleaning progress: 25%")
        countReadings(1)
        click("btn_pilot_emergency_disconnect")
        countReadings(0)
    }
}

@RunWith(AndroidJUnit4::class)
class FixtureCleaningFreshnessTest {
    @get:Rule val ui = createComposeRule()
    private val credentials = SessionCredentials("fixture", "", "", "", 60, 0)
    private val target = DeviceInventoryItem("A", "xs-x8", "sample", true,
        capability = DeviceCapabilityClassifier.classify("xs-x8"))
    private val clock = mutableStateOf(5_000L)

    private fun show(transport: OfflineFixtureRealtimeTransport) {
        ui.setContent {
            val observed = transport.pilotObservation.collectAsState().value
            val snapshot = observedSnapshot(target, "sample", 7, observed)
            PilotReadinessSheet(
                state = PilotSheetUiState(
                    modeState = PilotModeState.Observing("fixture", 90_000L, snapshot),
                    authorizationId = "fixture", modeLabel = "Offline", approvedAuthOrigin = "",
                    pinnedApiOrigin = null, pinnedWssOrigin = null, remainingObservationMs = 90_000L,
                    connectionState = ConnectionState.Connected(7, 1), inventoryState = InventoryState.Idle,
                    selectedDevice = null, lastAbortReason = null, lastDisconnectResult = null,
                    observationNowMs = clock.value
                ),
                onSubmitCredentials = {}, onCancelCredentialEntry = {}, onRefreshInventory = {},
                onSelectDevice = {}, onEmergencyDisconnect = {}, onDismissSheet = {}
            )
        }
    }

    @Test fun runStartAndUntrustedFieldsDoNotClaimAReportedSource() {
        OfflineFixtureRealtimeTransport(clock = { clock.value }).use { transport ->
            transport.selectDevice(target, 7)
            transport.connect(credentials, 7)
            assertTrue(transport.bindCleaningStart("A", 7)(2))
            show(transport)
            val card = ui.onNodeWithTag("pilot_selected_status").performScrollTo()
            card.assertTextContains("Cleaning duration: Unknown")
            val source = "Cleaning source: training-cleaning-v1 (offline fixture)"
            ui.onNodeWithText(source, useUnmergedTree = true).assertDoesNotExist()
            val metric = FixtureMetric("4", "s", "foreign")
            assertTrue(transport.bindCleaningReport("A", 7)(FixtureCleaningReport(2, metric, null, null)))
            card.assertTextContains("Cleaning duration: Unknown")
            ui.onNodeWithText(source, useUnmergedTree = true).assertDoesNotExist()
        }
    }

    @Test fun retainedMetricsShowOriginalReceiptAgeAcrossReconnectAtStaleBoundary() {
        OfflineFixtureRealtimeTransport(clock = { clock.value }).use { transport ->
            transport.selectDevice(target, 7)
            transport.connect(credentials, 7)
            assertTrue(transport.bindCleaningStart("A", 7)(1))
            assertTrue(transport.bindCleaningReport("A", 7)(FixtureCleaningReport.SAMPLE))
            clock.value = 35_000
            transport.connect(credentials, 7)
            show(transport)
            val card = ui.onNodeWithTag("pilot_selected_status").performScrollTo()
            card.assertTextContains("Cleaning progress: 25%")
            card.assertTextContains("Cleaning receipt age: 30000 ms")
            ui.runOnIdle { clock.value = 35_001 }
            card.assertTextContains("Cleaning receipt age: 30001 ms (stale)")
        }
    }
}
