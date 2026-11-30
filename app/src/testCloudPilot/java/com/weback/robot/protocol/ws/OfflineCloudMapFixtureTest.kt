package com.weback.robot.protocol.ws

import com.weback.robot.domain.device.DeviceCapabilityClassifier
import com.weback.robot.domain.model.ConnectionState
import com.weback.robot.domain.model.ConnectivityError
import com.weback.robot.domain.model.DeviceInventoryItem
import com.weback.robot.domain.model.SessionCredentials
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.DeflaterOutputStream
import java.util.zip.GZIPOutputStream

class OfflineCloudMapFixtureTest {
    private val expected = """{"MapWidth":4,"MapHigh":2,"MapData":"G+Q="}"""
    private val fixtureDevice = DeviceInventoryItem("offline_laser_01", "xs-x8-eu", "Mock", true,
        capability = DeviceCapabilityClassifier.classify("xs-x8-eu"))
    private val session = SessionCredentials("fixture", "", "", "", 60, 0)
    private fun envelope(payload: String) =
        """{"thing_name":"offline_laser_01","map_data":"$payload","notify_info":"map_data"}"""
    private fun decode(frame: String) = OfflineCloudMapFixture.decode(frame, "offline_laser_01", 7, 9)
    private fun encoded(bytes: ByteArray) = Base64.getEncoder().encodeToString(bytes)
    private fun compressed(bytes: ByteArray) = ByteArrayOutputStream().also { buffer ->
        DeflaterOutputStream(buffer).use { it.write(bytes) }
    }.toByteArray()

    @Test fun normalSelectionExposesAsymmetricSyntheticDescriptor() {
        val transport = OfflineFixtureRealtimeTransport()
        transport.selectDevice(fixtureDevice, 7)
        assertNull(transport.fixtureMap.value)
        transport.connect(session, 7)
        val map = requireNotNull(transport.fixtureMap.value)
        assertEquals(expected, map.descriptorJson)
        assertEquals(7L, map.epoch)
        assertEquals(1L, map.generation)
        assertFalse(map.toString().contains("MapData"))
    }

    @Test fun replacementDisconnectAndReconnectFenceTheFixture() {
        val transport = OfflineFixtureRealtimeTransport()
        transport.connect(session, 1)
        transport.selectDevice(fixtureDevice, 1)
        assertNotNull(transport.fixtureMap.value)
        transport.selectDevice(fixtureDevice.copy(thingName = "other"), 1)
        assertNull(transport.fixtureMap.value)
        transport.selectDevice(fixtureDevice.copy(subType = "unknown"), 1)
        assertNull(transport.fixtureMap.value)
        transport.selectDevice(fixtureDevice, 1)
        transport.connect(session, 2)
        assertNull(transport.fixtureMap.value)
        transport.selectDevice(fixtureDevice, 2)
        assertEquals(2L, transport.fixtureMap.value?.generation)
        transport.invalidateForEpoch(2, ConnectivityError.NetworkUnavailable)
        assertNull(transport.fixtureMap.value)
        transport.connect(session, 3)
        assertNull(transport.fixtureMap.value)
        transport.selectDevice(fixtureDevice, 3)
        assertNotNull(transport.fixtureMap.value)
        transport.close()
        assertNull(transport.fixtureMap.value)
    }

    @Test fun delayedConnectCannotReplaceNewerDeviceSelection() {
        val transport = OfflineFixtureRealtimeTransport()
        transport.connect(session, 7)
        transport.selectDevice(fixtureDevice, 7)
        val current = requireNotNull(transport.fixtureMap.value)
        transport.connect(session, 6)
        transport.selectDevice(fixtureDevice, 6)
        assertSame(current, transport.fixtureMap.value)
        assertEquals(1L, transport.currentGeneration())
    }

    @Test fun delayedConnectCannotReviveAnInvalidatedMap() {
        val transport = OfflineFixtureRealtimeTransport()
        transport.connect(session, 7)
        transport.selectDevice(fixtureDevice, 7)
        assertNotNull(transport.fixtureMap.value)
        transport.forceInvalidate(ConnectivityError.NetworkUnavailable)
        transport.connect(session, 7)
        transport.selectDevice(fixtureDevice, 7)
        assertNull(transport.fixtureMap.value)
        assertEquals(2L, transport.currentGeneration())
    }

    @Test fun rejectsMalformedEnvelopeAndBase64() {
        val frame = OfflineCloudMapFixture.SAMPLE
        for (bad in listOf(frame.replace("notify_info", "op"), frame.replace("offline_laser_01", "other"),
            frame.replace("\"notify_info\":", "\"notify_info\":0,\"notify_info\":"),
            frame.replace("\"map_data\":", "\"map_data\":false,\"ignored\":"),
            frame.replace("\"notify_info\":\"map_data\"", "\"notify_info\":\"other\""),
            frame.replace("{", """{"extra":true,"""),
            envelope("%%%"), "[]", "{", " ".repeat(68 * 1024) + frame
        )) assertNull(decode(bad))
    }

    private val connection = ConnectionState.Connected(7, 9)

    private fun grid(descriptor: String) =
        decode(envelope(encoded(compressed(descriptor.toByteArray()))))?.gridFor(fixtureDevice, connection)

    @Test fun laserPackingUsesContiguousMsbFirstCellsAcrossOddWidthRows() {
        assertEquals(listOf("0 1 2 3", "3 2 1 0"), grid(expected)?.rows)
        assertEquals(listOf("0 1 2", "3 3 2"), grid(expected.replace(":4,", ":3,"))?.rows)
    }

    @Test fun largestPreviewAcceptsExactlySixtyFourPackedBytes() {
        val descriptor = """{"MapWidth":16,"MapHigh":16,"MapData":"${encoded(ByteArray(64) { -1 })}"}"""
        val solidRow = "3 3 3 3 3 3 3 3 3 3 3 3 3 3 3 3"
        assertEquals(List(16) { solidRow }, grid(descriptor)?.rows)
    }

    @Test fun rejectsMalformedLaserDimensionsAndPackedPayload() {
        for (dimension in listOf("0", "-1", "1.5", "17", "2147483647", "2147483648", "null", "\"4\"")) {
            assertNull(grid(expected.replace(":4,", ":$dimension,")))
            assertNull(grid(expected.replace(":2,", ":$dimension,")))
        }
        for (payload in listOf("\"???=\"", "\"Gw==\"", "\"G+QA\"", "null", "42")) {
            assertNull(grid(expected.replace("\"G+Q=\"", payload)))
        }
        for (field in listOf("MapWidth", "MapHigh", "MapData")) {
            assertNull(grid(expected.replace(field, "Other")))
        }
    }

    @Test fun displayRequiresMatchingSelectedLaserAndConnectedGeneration() {
        val map = requireNotNull(decode(OfflineCloudMapFixture.SAMPLE))
        assertNotNull(map.gridFor(fixtureDevice, connection))
        assertNull(map.gridFor(null, connection))
        assertNull(map.gridFor(fixtureDevice.copy(thingName = "other"), connection))
        assertNull(map.gridFor(fixtureDevice.copy(subType = "unknown"), connection))
        assertNull(map.gridFor(fixtureDevice, connection.copy(epoch = 6)))
        assertNull(map.gridFor(fixtureDevice, connection.copy(generation = 8)))
        assertNull(map.gridFor(fixtureDevice, ConnectionState.Disconnected()))
    }

    @Test fun rejectsWrongWrapperIncompleteCorruptAndTrailingStream() {
        val bytes = expected.toByteArray()
        val good = compressed(bytes)
        val gzip = ByteArrayOutputStream().also { GZIPOutputStream(it).use { stream -> stream.write(bytes) } }
        for (bad in listOf(gzip.toByteArray(), good.copyOfRange(2, good.size - 4),
            good.copyOf(good.size - 1), good + 0, good + good,
            good.clone().apply { this[lastIndex] = (last().toInt() xor 1).toByte() }
        )) assertNull(decode(envelope(encoded(bad))))
    }

    @Test fun enforcesEncodedAndInflatedBudgets() {
        // Independently produce hard-to-compress JSON close to the encoded ingress limit.
        val random = java.util.Random(22)
        val noise = ByteArray(50_000).also(random::nextBytes)
        val large = encoded(compressed("""{"noise":"${encoded(noise)}"}""".toByteArray()))
        assertTrue(large.length in 65537..69000)
        assertNull(decode(envelope(large)))
        val exact = """{"x":"""" + "a".repeat(262144 - 8) + "\"}"
        assertEquals(262144, exact.length)
        assertEquals(exact, decode(envelope(encoded(compressed(exact.toByteArray()))))?.descriptorJson)
        assertNull(decode(envelope(encoded(compressed((exact + " ").toByteArray())))))
    }

    @Test fun unicodeEscapesRequireAsciiHexDigitsInCompressedDescriptors() {
        val valid = """{"x":"\uFf09"}"""
        assertEquals(valid, decode(envelope(encoded(compressed(valid.toByteArray()))))?.descriptorJson)
        for (invalid in listOf("""{"x":"\uＦf09"}""", """{"x":"\uFf０9"}""")) {
            assertNull(decode(envelope(encoded(compressed(invalid.toByteArray())))))
        }
    }

    @Test fun rejectsInvalidUtf8AndNonDescriptorJson() {
        for (bad in listOf(byteArrayOf(123, 34, -1, 34, 58, 48, 125), "[]".toByteArray(),
            "{bad}".toByteArray(), "{}{}".toByteArray(), """{"x":false,"x":true}""".toByteArray()
        )) assertNull(decode(envelope(encoded(compressed(bad)))))
    }
}
