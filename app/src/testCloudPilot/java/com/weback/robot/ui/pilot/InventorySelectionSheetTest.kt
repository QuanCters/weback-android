package com.weback.robot.ui.pilot

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.app.pilot.observedSnapshot
import com.weback.robot.app.session.DeviceInventoryRepository
import com.weback.robot.app.session.SessionCoordinator
import com.weback.robot.core.AuthMonotonicClock
import com.weback.robot.core.BootSessionTimeProvider
import com.weback.robot.core.BootTimeSnapshot
import com.weback.robot.domain.model.AuthCredentials
import com.weback.robot.domain.model.AuthResult
import com.weback.robot.domain.model.InventoryState
import com.weback.robot.domain.model.RobotMode
import com.weback.robot.domain.pilot.PilotModeState
import com.weback.robot.protocol.auth.OfflineFixtureAuthGateway
import com.weback.robot.protocol.inventory.OfflineFixtureInventoryGateway
import com.weback.robot.protocol.ws.OfflineFixtureRealtimeTransport
import com.weback.robot.protocol.ws.OfflineTelemetryFields
import com.weback.robot.security.InMemoryJcaAeadCipherProvider
import com.weback.robot.security.KeystoreAeadTokenStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class InventorySelectionSheetTest {
    @get:Rule val ui = createComposeRule()
    @get:Rule val files = TemporaryFolder()

    private fun withSelectionSheet(
        scenario: (OfflineFixtureRealtimeTransport, Long, MutableState<Long>) -> Unit
    ) {
        val now = mutableStateOf(1_000L)
        val clock = AuthMonotonicClock { now.value }
        val owner = SessionCoordinator(
            OfflineFixtureAuthGateway(clock),
            KeystoreAeadTokenStore(files.newFolder(), InMemoryJcaAeadCipherProvider()),
            BootSessionTimeProvider { BootTimeSnapshot("fixture", 1_000L, 1_700_000_000_000L) }
        )
        val laser = OfflineFixtureInventoryGateway.defaultFixtures().first()
        val rows = listOf(
            laser.copy(thingName = "laser_a", nickname = "Fixture A"),
            laser.copy(thingName = "laser_b", nickname = "Fixture B")
        )
        val inventory = DeviceInventoryRepository(owner, OfflineFixtureInventoryGateway(rows))
        val auth = runBlocking {
            val login = owner.signIn(AuthCredentials("+1", "operator", charArrayOf('x'))) as AuthResult.Success
            assertTrue(inventory.refreshInventory() is InventoryState.Loaded)
            login
        }
        val epoch = owner.currentEpoch()
        OfflineFixtureRealtimeTransport(clock).use { transport ->
            transport.connect(auth.session, epoch)
            ui.setContent {
                val selected by inventory.selectedDevice.collectAsState()
                val list by inventory.inventoryState.collectAsState()
                val connection by transport.connectionState.collectAsState()
                val report by transport.pilotObservation.collectAsState()
                val snapshot = selected?.let { observedSnapshot(it, "Selected", epoch, report) }
                PilotReadinessSheet(
                    state = PilotSheetUiState(
                        modeState = PilotModeState.Observing("fixture", 90_000L, snapshot),
                        authorizationId = "fixture", modeLabel = "Mock", approvedAuthOrigin = "",
                        pinnedApiOrigin = null, pinnedWssOrigin = null, remainingObservationMs = 90_000L,
                        connectionState = connection, inventoryState = list, selectedDevice = selected,
                        lastAbortReason = null, lastDisconnectResult = null, observationNowMs = now.value
                    ),
                    onSelectDevice = { thing -> transport.selectDevice(inventory.selectDevice(thing, epoch), epoch) },
                    onSubmitCredentials = { error("Unexpected sign-in") },
                    onCancelCredentialEntry = { error("Unexpected cancellation") },
                    onRefreshInventory = { error("Unexpected refresh") },
                    onEmergencyDisconnect = { error("Unexpected disconnect") },
                    onDismissSheet = { error("Unexpected dismissal") }
                )
            }
            scenario(transport, epoch, now)
        }
    }

    private fun observe(id: String) = ui.onNodeWithTag("btn_observe_$id").performScrollTo().performClick()

    @Test fun switchingRowsRejectsDelayedTelemetryAndRendersFreshSelectedReadings() {
        withSelectionSheet { transport, epoch, _ ->
            fun assertReading(name: String, battery: Int) {
                ui.onNodeWithText("$name [Selected]", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
                val card = ui.onNodeWithTag("pilot_selected_status").performScrollTo()
                card.assertTextContains("Robot: $name (Selected)")
                card.assertTextContains("Source: offline telemetry fixture")
                card.assertTextContains("Battery: $battery% | Mode: Unknown | Error: Unknown")
            }
            observe("laser_a")
            val fromA = transport.bindPilotTelemetry("laser_a", epoch)
            assertTrue(fromA(OfflineTelemetryFields(battery = 17)))
            assertReading("Fixture A", 17)
            observe("laser_b")
            val fromB = transport.bindPilotTelemetry("laser_b", epoch)
            assertTrue(fromB(OfflineTelemetryFields(battery = 82)))
            assertReading("Fixture B", 82)
            assertFalse(fromA(OfflineTelemetryFields(battery = 3)))
            assertReading("Fixture B", 82)
            assertTrue(fromB(OfflineTelemetryFields(battery = 46)))
            assertReading("Fixture B", 46)
        }
    }

    @Test fun switchingRowsClearsReadingsUntilEachNewFieldArrives() {
        withSelectionSheet { transport, epoch, now ->
            val card = ui.onNodeWithTag("pilot_selected_status")
            val source = ui.onNodeWithTag("pilot_selected_source", useUnmergedTree = true)
            fun assertWaitingForB() {
                card.performScrollTo().assertIsDisplayed().assertTextContains("Robot: Fixture B (Selected)")
                card.assertTextContains("Battery: Unknown | Mode: Unknown | Error: Unknown")
                card.assert(!hasText("Source:", substring = true))
                card.assert(!hasText("receipt age", substring = true))
                source.assertDoesNotExist()
            }

            observe("laser_a")
            val fromA = transport.bindPilotTelemetry("laser_a", epoch)
            assertTrue(fromA(OfflineTelemetryFields(battery = 17, mode = RobotMode.FAULT, error = 9)))
            card.performScrollTo().assertTextContains("Robot: Fixture A (Selected)")
            card.assertTextContains("Battery: 17% | Mode: FAULT | Error: 9")
            card.assertTextContains("Source: offline telemetry fixture")
            source.assertIsDisplayed().assertTextContains("Source: offline telemetry fixture")
            for (field in listOf("Battery", "Mode", "Error")) {
                card.assertTextContains("$field receipt age: 0 ms")
            }

            observe("laser_b")
            assertWaitingForB()
            assertFalse(fromA(OfflineTelemetryFields(battery = 3, mode = RobotMode.CLEAN, error = 7)))
            assertWaitingForB()

            val fromB = transport.bindPilotTelemetry("laser_b", epoch)
            ui.runOnIdle { now.value = 2_000L }
            assertTrue(fromB(OfflineTelemetryFields(mode = RobotMode.CHARGING)))
            card.assertTextContains("Robot: Fixture B (Selected)")
            card.assertTextContains("Battery: Unknown | Mode: CHARGING | Error: Unknown")
            source.assertIsDisplayed().assertTextContains("Source: offline telemetry fixture")
            card.assertTextContains("Mode receipt age: 0 ms")
            card.assert(!hasText("Battery receipt age", substring = true))
            card.assert(!hasText("Error receipt age", substring = true))

            ui.runOnIdle { now.value = 32_000L }
            assertTrue(fromB(OfflineTelemetryFields(battery = 82)))
            card.assertTextContains("Battery: 82% | Mode: CHARGING | Error: Unknown")
            card.assertTextContains("Mode receipt age: 30000 ms")
            card.assertTextContains("Battery receipt age: 0 ms")
            ui.runOnIdle { now.value = 32_001L }
            card.assertTextContains("Mode receipt age: 30001 ms (stale)")
            card.assertTextContains("Battery receipt age: 1 ms")
            card.assert(!hasText("Error receipt age", substring = true))
        }
    }
}
