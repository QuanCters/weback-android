package com.weback.robot.ui.pilot

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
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

    @Test fun switchingRowsRejectsDelayedTelemetryAndRendersFreshSelectedReadings() {
        val clock = AuthMonotonicClock { 1_000L }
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
                        lastAbortReason = null, lastDisconnectResult = null, observationNowMs = 1_000L
                    ),
                    onSelectDevice = { thing -> transport.selectDevice(inventory.selectDevice(thing, epoch), epoch) },
                    onSubmitCredentials = { error("Unexpected sign-in") },
                    onCancelCredentialEntry = { error("Unexpected cancellation") },
                    onRefreshInventory = { error("Unexpected refresh") },
                    onEmergencyDisconnect = { error("Unexpected disconnect") },
                    onDismissSheet = { error("Unexpected dismissal") }
                )
            }
            fun observe(id: String) = ui.onNodeWithTag("btn_observe_$id").performScrollTo().performClick()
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
}
