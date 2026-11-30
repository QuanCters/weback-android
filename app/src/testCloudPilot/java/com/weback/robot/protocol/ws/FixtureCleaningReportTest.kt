package com.weback.robot.protocol.ws

import com.weback.robot.domain.device.DeviceCapabilityClassifier
import com.weback.robot.domain.model.ConnectivityError
import com.weback.robot.domain.model.DeviceInventoryItem
import com.weback.robot.domain.model.SessionCredentials
import com.weback.robot.domain.pilot.CleaningMetrics
import org.junit.Assert.*
import org.junit.Test

class FixtureCleaningReportTest {
    private val a = DeviceInventoryItem("A", "xs-x8", "first", true,
        capability = DeviceCapabilityClassifier.classify("xs-x8"))
    private val b = a.copy(thingName = "B")
    private val credentials = SessionCredentials("fixture", "", "", "", 60, 0)
    private val source = "training-cleaning-v1"
    private val first = FixtureCleaningReport(1, FixtureMetric("60", "s", source),
        FixtureMetric("2.5", "m²", source), FixtureMetric("25", "%", source))
    private val totals = CleaningMetrics(60L, 2.5, 25)
    private val empty = CleaningMetrics(null, null, null)

    @Test fun reportsRequireKnownUnitsRangesAndProvenanceForEachField() {
        OfflineFixtureRealtimeTransport().use { transport ->
            transport.selectDevice(a, 7)
            transport.connect(credentials, 7)
            val start = transport.bindCleaningStart("A", 7)
            val send = transport.bindCleaningReport("A", 7)
            assertFalse(send(first))
            assertFalse(start(0))
            assertTrue(start(1))
            for ((report, expected) in listOf(
                first to totals,
                first.copy(duration = null) to totals.copy(durationSeconds = null),
                first.copy(area = FixtureMetric("2.5", "m²", null)) to totals.copy(squareMetres = null),
                first.copy(progress = FixtureMetric("25", "%", "unknown")) to totals.copy(progressPercent = null),
                first.copy(duration = FixtureMetric("9223372036854775808", "s", source)) to totals.copy(durationSeconds = null),
                first.copy(area = FixtureMetric("-1", "m²", source)) to totals.copy(squareMetres = null),
                first.copy(area = FixtureMetric("1e9999", "m²", source)) to totals.copy(squareMetres = null),
                first.copy(duration = FixtureMetric("60", "min", source)) to totals.copy(durationSeconds = null),
                first.copy(progress = FixtureMetric("101", "%", source)) to totals.copy(progressPercent = null),
                first.copy(duration = FixtureMetric("0", "s", source), area = FixtureMetric("0", "m²", source),
                    progress = FixtureMetric("100", "%", source)) to CleaningMetrics(0L, 0.0, 100)
            )) {
                assertTrue(send(report))
                assertEquals(expected, transport.pilotObservation.value?.cleaning)
            }
        }
    }

    @Test fun reconnectRetainsTheRunAndNewConfirmationFencesObsoleteReadings() {
        OfflineFixtureRealtimeTransport().use { transport ->
            transport.selectDevice(a, 7)
            transport.connect(credentials, 7)
            val oldStart = transport.bindCleaningStart("A", 7)
            val oldSend = transport.bindCleaningReport("A", 7)
            assertTrue(oldStart(1))
            assertTrue(oldSend(first))
            transport.connect(credentials, 7)
            assertEquals(totals, transport.pilotObservation.value?.cleaning)
            assertFalse(oldStart(2))
            assertFalse(oldSend(first.copy(duration = null)))
            val start = transport.bindCleaningStart("A", 7)
            val send = transport.bindCleaningReport("A", 7)
            assertTrue(start(1))
            assertEquals(totals, transport.pilotObservation.value?.cleaning)
            assertTrue(start(2))
            assertEquals(empty, transport.pilotObservation.value?.cleaning)
            val next = first.copy(run = 2, duration = FixtureMetric("5", "s", source),
                area = FixtureMetric("0.5", "m²", source), progress = FixtureMetric("2", "%", source))
            assertTrue(send(next))
            assertFalse(start(1))
            assertFalse(send(first))
            assertFalse(transport.bindCleaningReport("B", 7)(next))
            assertEquals(CleaningMetrics(5, 0.5, 2), transport.pilotObservation.value?.cleaning)
            transport.selectDevice(b, 7)
            assertNull(transport.pilotObservation.value?.cleaning)
            transport.selectDevice(a, 7)
            assertFalse(send(next))
            assertNull(transport.pilotObservation.value?.cleaning)
            transport.forceInvalidate(ConnectivityError.NetworkUnavailable, 7)
            assertFalse(start(3))
            assertNull(transport.pilotObservation.value)
        }
    }
}
