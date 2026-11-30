package com.weback.robot.protocol.ws

import com.weback.robot.core.AuthMonotonicClock
import com.weback.robot.domain.device.DeviceCapabilityClassifier
import com.weback.robot.domain.model.RobotMode
import com.weback.robot.domain.pilot.ReceivedPilotField
import com.weback.robot.domain.model.ConnectivityError
import com.weback.robot.domain.model.DeviceInventoryItem
import com.weback.robot.domain.model.RobotState
import com.weback.robot.domain.model.SessionCredentials
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineSelectionTelemetryTest {
    private val session = SessionCredentials("fixture", "", "", "", 60, 0)
    private val first = DeviceInventoryItem("fixture-A", "xs-x8", "A", true,
        capability = DeviceCapabilityClassifier.classify("xs-x8"),
        initialState = RobotState(name = "A", batteryPercentage = 61))
    private val second = first.copy(thingName = "fixture-B", nickname = "B",
        initialState = RobotState(name = "B", batteryPercentage = 82))

    @Test fun generalOfflineReconnectRetainsCommittedStateForPackagedTarget() {
        val item = first.copy(thingName = "offline_laser_01", subType = "xs-x8-eu")
        OfflineFixtureRealtimeTransport().use { transport ->
            transport.selectDevice(item, 7)
            transport.connect(session, 7)
            val committed = RobotState(batteryPercentage = 72, mode = RobotMode.CLEAN)
            assertTrue(transport.bindTelemetry(item.thingName, 7)(committed))
            transport.connect(session, 7)
            assertEquals(committed, transport.robotState.value)
            assertEquals(null, transport.pilotObservation.value)
        }
    }

    @Test fun partialFixtureReportsKeepIndependentReceiptsAndSelectionOwnership() {
        var now = 10L
        OfflineFixtureRealtimeTransport(AuthMonotonicClock { now }).use { transport ->
            transport.selectDevice(first, 7)
            transport.connect(session, 7)
            val report = transport.bindPilotTelemetry(first.thingName, 7)
            assertTrue(report(OfflineTelemetryFields(mode = RobotMode.PAUSED, error = 9)))
            val partial = requireNotNull(transport.pilotObservation.value)
            assertEquals(null, partial.battery)
            assertEquals(ReceivedPilotField(RobotMode.PAUSED, 10L), partial.mode)
            assertEquals(ReceivedPilotField(9, 10L), partial.error)

            now = 30_011L
            assertTrue(report(OfflineTelemetryFields(battery = 0)))
            val current = requireNotNull(transport.pilotObservation.value)
            assertEquals(ReceivedPilotField(0, 30_011L), current.battery)
            assertEquals(partial.mode, current.mode)
            assertEquals(partial.error, current.error)
            assertFalse(report(OfflineTelemetryFields(battery = 101)))
            assertEquals(current, transport.pilotObservation.value)

            transport.selectDevice(second, 7)
            transport.selectDevice(first, 7)
            val reset = transport.robotState.value
            assertFalse(report(OfflineTelemetryFields(battery = 18)))
            assertEquals(null, transport.pilotObservation.value)
            assertEquals(reset, transport.robotState.value)
        }
    }

    @Test fun snapshotDefaultsCannotBecomeReceivedFixtureFields() {
        OfflineFixtureRealtimeTransport().use { transport ->
            transport.selectDevice(first, 7)
            transport.connect(session, 7)
            assertTrue(transport.bindTelemetry(first.thingName, 7)(RobotState(batteryPercentage = 18)))
            assertEquals(18, transport.robotState.value.batteryPercentage)
            assertEquals(null, transport.pilotObservation.value?.mode)
            assertEquals(null, transport.pilotObservation.value?.error)
        }
    }

    @Test fun delayedReadingCannotOverwriteAReopenedDeviceSelection() {
        OfflineFixtureRealtimeTransport().use { transport ->
            transport.selectDevice(first, 7)
            transport.connect(session, 7)
            val original = transport.currentGeneration()
            val oldReading = RobotState(name = "A", batteryPercentage = 18)
            assertTrue(transport.emitTelemetry(first.thingName, oldReading, 7, original))
            transport.selectDevice(second, 7)
            assertFalse(transport.emitTelemetry(first.thingName, oldReading, 7, original))
            assertEquals(82, transport.robotState.value.batteryPercentage)
            transport.selectDevice(first, 7)
            assertEquals(61, transport.robotState.value.batteryPercentage)
            assertFalse(transport.emitTelemetry(first.thingName, oldReading, 7, original))
            assertEquals(61, transport.robotState.value.batteryPercentage)
        }
    }

    @Test fun eachSelectionAcceptsOnlyCallbacksBoundDuringItsOwnLifetime() {
        OfflineFixtureRealtimeTransport().use { transport ->
            transport.connect(session, 7)
            val gen = transport.currentGeneration()
            val reading = RobotState(name = "reading", batteryPercentage = 17)
            transport.selectDevice(first, 7)
            val old = transport.bindTelemetry(first.thingName, 7)
            assertTrue(old(reading))
            transport.selectDevice(second, 7)
            assertTrue(transport.bindTelemetry(second.thingName, 7)(reading))
            transport.selectDevice(first, 7)
            val current = transport.bindTelemetry(first.thingName, 7)
            assertFalse(old(reading))
            assertEquals(61, transport.robotState.value.batteryPercentage)
            assertTrue(current(reading))
            assertEquals(gen, transport.currentGeneration())
            transport.selectDevice(first, 8)
            val beforeConnect = transport.bindTelemetry(first.thingName, 8)
            assertFalse(beforeConnect(reading))
            transport.connect(session, 8)
            assertFalse(current(reading))
            assertFalse(beforeConnect(reading))
            assertTrue(transport.bindTelemetry(first.thingName, 8)(reading))
        }
    }

    @Test fun aConnectionCannotReserveTelemetryForAFutureSelection() {
        OfflineFixtureRealtimeTransport().use { transport ->
            transport.connect(session, 7)
            val connectionBeforeSelection = transport.currentGeneration()
            val reading = RobotState(name = "A", batteryPercentage = 17)
            transport.selectDevice(first, 7)
            assertFalse(transport.emitTelemetry(first.thingName, reading, 7, connectionBeforeSelection))
            assertEquals(61, transport.robotState.value.batteryPercentage)
            assertTrue(transport.bindTelemetry(first.thingName, 7)(reading))
            assertEquals(17, transport.robotState.value.batteryPercentage)
        }
    }

    @Test fun selectingAnItemWithoutAnActiveConnectionCannotPublishReadings() {
        OfflineFixtureRealtimeTransport().use { transport ->
            val reading = RobotState(name = "A", batteryPercentage = 19)
            transport.selectDevice(first, 7)
            assertFalse(transport.emitTelemetry(first.thingName, reading, 7, transport.currentGeneration()))
            transport.connect(session, 7)
            val connected = transport.currentGeneration()
            assertTrue(transport.emitTelemetry(first.thingName, reading, 7, connected))
            transport.invalidateForEpoch(7, ConnectivityError.NetworkUnavailable)
            transport.selectDevice(first, 8)
            assertFalse(transport.emitTelemetry(first.thingName, reading, 8, transport.currentGeneration()))
            assertEquals(61, transport.robotState.value.batteryPercentage)
        }
    }
}
