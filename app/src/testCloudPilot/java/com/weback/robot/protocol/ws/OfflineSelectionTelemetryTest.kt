package com.weback.robot.protocol.ws

import com.weback.robot.domain.device.DeviceCapabilityClassifier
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
