package com.weback.robot.protocol.ws

import com.weback.robot.core.AuthMonotonicClock
import com.weback.robot.domain.device.DeviceCapabilityClassifier
import com.weback.robot.domain.model.ConnectionState
import com.weback.robot.domain.model.ConnectivityError
import com.weback.robot.domain.model.DeviceInventoryItem
import com.weback.robot.domain.model.RobotState
import com.weback.robot.domain.model.RobotMode
import com.weback.robot.security.TestLoopbackTrustPolicy
import com.weback.robot.security.UriValidator
import com.weback.robot.testutils.TestDispatcherProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import com.weback.robot.domain.model.SessionCredentials
import kotlinx.coroutines.test.TestCoroutineScheduler
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import java.net.InetAddress
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TelemetryOwnershipTest {

    private class FixtureSocket(val handshake: Request, val listener: WebSocketListener) : WebSocket {
        override fun request() = handshake
        override fun queueSize() = 0L
        val closeCodes = mutableListOf<Int>()
        override fun close(code: Int, reason: String?): Boolean {
            closeCodes += code
            return true
        }
        override fun cancel() = Unit
        var allowedTestMessage: String? = null
        override fun send(text: String): Boolean {
            check(text == allowedTestMessage) { "Unexpected outbound text" }
            return true
        }
        override fun send(bytes: ByteString): Boolean = error("Unexpected outbound bytes")

        fun open() {
            val response = Response.Builder().request(handshake).protocol(Protocol.HTTP_1_1)
                .code(101).message("Switching Protocols").build()
            listener.onOpen(this, response)
        }

        fun receive(fields: String) {
            listener.onMessage(this, """{"notify_info":"thing_status_update","thing_name":"fixture",$fields}""")
        }
    }

    private class ListenerFixture(
        scheduler: TestCoroutineScheduler,
        clock: AuthMonotonicClock = AuthMonotonicClock { 1_000L + scheduler.currentTime }
    ) : AutoCloseable {
        val sockets = mutableListOf<FixtureSocket>()
        val item = DeviceInventoryItem(thingName = "fixture", subType = "xs-x8-eu", nickname = "A",
            isAdmin = true, capability = DeviceCapabilityClassifier.classify("xs-x8-eu"))
        val transport = OkHttpWebSocketTransport(
            trustPolicy = TestLoopbackTrustPolicy(setOf(UriValidator.NormalizedOrigin("ws", "127.0.0.1", 8080))),
            authClock = clock,
            dispatchers = TestDispatcherProvider(StandardTestDispatcher(scheduler)),
            connectionConfig = ConnectionConfig(reconnectDelayMs = 100L),
            client = object : OkHttpClient() {
                override fun newWebSocket(request: Request, listener: WebSocketListener) =
                    FixtureSocket(request, listener).also { sockets += it }
            }
        )
        init {
            transport.selectDevice(item, 1L)
            connect(1L)
        }
        fun connect(epoch: Long) {
            transport.connect(SessionCredentials("fixture", "http://127.0.0.1:8080", "ws://127.0.0.1:8080",
                "fixture", 3600L, 0L), epoch)
            sockets.last().open()
        }
        override fun close() = transport.close()
    }

    @Test fun rejectedUpgradeTargetsNeverReceiveTokenHeaders() = runTest {
        val attempts = mutableListOf<Request>()
        val client = object : OkHttpClient() {
            override fun newWebSocket(request: Request, listener: WebSocketListener): WebSocket {
                attempts += request
                return FixtureSocket(request, listener)
            }
        }
        val policy = TestLoopbackTrustPolicy(setOf(UriValidator.NormalizedOrigin("wss", "127.0.0.1", 443)))
        val session = SessionCredentials("fixture-token", "", "wss://127.0.0.1/events", "fixture", 3600L, 0L)
        OkHttpWebSocketTransport(policy, AuthMonotonicClock { 1000L },
            TestDispatcherProvider(StandardTestDispatcher(testScheduler)), client = client).use { transport ->
            for (url in listOf("wss://127.0.0.1:/events", "wss://127.0.0.1:0/events",
                "wss://127.0.0.1:65536/events", "wss://127.0.0.1:bad/events",
                "wss://127.0.0.1:-1/events", "ws://127.0.0.1/events")) {
                transport.connect(session.copy(wssUrl = url), 1)
                assertEquals(url, ConnectionState.Disconnected(ConnectivityError.UntrustedEndpoint), transport.connectionState.value)
                assertEquals(url, emptyList<Request>(), attempts)
            }
            transport.connect(session, 1)
            assertEquals("fixture-token", attempts.single().header("token"))
        }
    }

    @Test fun redirectDuringUpgradeNeverDeliversATokenToTheSecondPeer() = runBlocking {
        MockWebServer().use { origin ->
            MockWebServer().use { target ->
                val loopback = InetAddress.getByName("127.0.0.1")
                origin.start(loopback, 0)
                target.start(loopback, 0)
                origin.enqueue(MockResponse().setResponseCode(302)
                    .addHeader("Location", "http://127.0.0.1:${target.port}/target"))
                target.enqueue(MockResponse().setResponseCode(403))
                val policy = TestLoopbackTrustPolicy(setOf(UriValidator.NormalizedOrigin("ws", "127.0.0.1", origin.port)))
                val session = SessionCredentials("fixture-token", "", "ws://127.0.0.1:${origin.port}/events", "fixture", 3600L, 0L)
                OkHttpWebSocketTransport(policy, AuthMonotonicClock { 1000L }).use { transport ->
                    transport.connect(session, 1)
                    val state = withTimeout(5000L) { transport.connectionState.first { it is ConnectionState.Disconnected } }
                    assertEquals(ConnectionState.Disconnected(ConnectivityError.RedirectRejected), state)
                    val request = origin.takeRequest(1, TimeUnit.SECONDS)
                    assertEquals("websocket", request?.getHeader("Upgrade"))
                    assertEquals("fixture-token", request?.getHeader("token"))
                    assertEquals(1, origin.requestCount)
                    assertEquals(0, target.requestCount)
                }
            }
        }
    }

    @Test fun initialAdmissionRejectsWrongOriginAndExpiredSessionBeforeOpeningASocket() = runTest {
        val sockets = mutableListOf<FixtureSocket>()
        val client = object : OkHttpClient() {
            override fun newWebSocket(request: Request, listener: WebSocketListener) =
                FixtureSocket(request, listener).also { sockets += it }
        }
        val trusted = TestLoopbackTrustPolicy(setOf(UriValidator.NormalizedOrigin("wss", "127.0.0.1", 8443)))
        val valid = SessionCredentials("fixture", "https://127.0.0.1:8443", "wss://127.0.0.1:8443",
            "fixture", expiresInSeconds = 3600L, issuedAtElapsedMs = 0L)
        val selected = DeviceInventoryItem("fixture", "xs-x8-eu", "Selected", true,
            capability = DeviceCapabilityClassifier.classify("xs-x8-eu"))
        OkHttpWebSocketTransport(
            trustPolicy = trusted, client = client, authClock = AuthMonotonicClock { 1_000L },
            dispatchers = TestDispatcherProvider(StandardTestDispatcher(testScheduler))
        ).use { transport ->
            transport.selectDevice(selected, 1L)
            fun assertRefused(session: SessionCredentials, reason: ConnectivityError) {
                transport.connect(session, 1L)
                assertEquals(ConnectionState.Disconnected(reason), transport.connectionState.value)
                assertFalse(transport.sendOutbound("fixture probe", 1L))
                testScheduler.advanceTimeBy(60_000L)
                testScheduler.runCurrent()
                assertEquals(0, sockets.size)
            }
            assertRefused(valid.copy(wssUrl = "wss://127.0.0.1:8444"), ConnectivityError.UntrustedEndpoint)
            assertRefused(valid.copy(expiresInSeconds = 1L), ConnectivityError.TokenExpired)

            transport.connect(valid, 1L)
            val socket = sockets.single()
            socket.open()
            socket.receive(""" "battery_level":73 """)
            assertEquals(73, transport.robotState.value.batteryPercentage)
            socket.listener.onMessage(socket,
                """{"notify_info":"thing_status_update","thing_name":"other","battery_level":11}""")
            assertEquals(73, transport.robotState.value.batteryPercentage)
            assertEquals(73, transport.pilotObservation.value?.battery?.value)
            assertEquals(1, sockets.size)
        }
    }

    @Test fun peerCloseWithoutStatusReceivesNormalAcknowledgement() = runTest {
        ListenerFixture(testScheduler).use { f ->
            val socket = f.sockets.single()
            socket.listener.onClosing(socket, 1005, "")
            assertEquals(listOf(1000), socket.closeCodes)
            socket.listener.onClosed(socket, 1005, "")
            testScheduler.advanceTimeBy(200L)
            testScheduler.runCurrent()
            assertEquals(ConnectionState.Disconnected(), f.transport.connectionState.value)
            assertEquals(1, f.sockets.size)
        }
    }

    @Test fun supersededPeerCloseAcknowledgesOnlyItsOwnSocket() = runTest {
        ListenerFixture(testScheduler).use { f ->
            val old = f.sockets.single()
            f.connect(2L)
            val current = f.sockets.last()
            val previousCloses = old.closeCodes.toList()
            val connection = f.transport.connectionState.value
            old.listener.onClosing(old, 1005, "")
            old.listener.onClosed(old, 1005, "")
            assertEquals(previousCloses + 1000, old.closeCodes)
            assertEquals(emptyList<Int>(), current.closeCodes)
            assertEquals(connection, f.transport.connectionState.value)
            current.listener.onClosing(current, 1001, "Leaving")
            assertEquals(listOf(1001), current.closeCodes)
        }
    }

    @Test fun cleanCloseDuringReceiptFencesTheOldListenerUntilExplicitReconnect() = runTest {
        var closeDuringRead: (() -> Unit)? = null
        val clock = AuthMonotonicClock {
            val close = closeDuringRead
            closeDuringRead = null
            close?.invoke()
            1_000L + testScheduler.currentTime
        }
        ListenerFixture(testScheduler, clock).use { f ->
            val socket = f.sockets.single()
            socket.receive(""""battery_level":73""")
            val previous = requireNotNull(f.transport.pilotObservation.value)
            assertEquals(73, previous.battery?.value)
            closeDuringRead = { socket.listener.onClosed(socket, 1000, "Fixture complete") }
            socket.receive(""""battery_level":11""")
            assertEquals(ConnectionState.Disconnected(), f.transport.connectionState.value)
            assertEquals(73, f.transport.robotState.value.batteryPercentage)
            assertEquals(previous, f.transport.pilotObservation.value)

            socket.open()
            socket.listener.onFailure(socket, java.io.IOException("Late fixture callback"), null)
            testScheduler.advanceTimeBy(200)
            testScheduler.runCurrent()
            assertEquals(1, f.sockets.size)
            assertEquals(ConnectionState.Disconnected(), f.transport.connectionState.value)
            f.connect(1L)
            f.sockets.last().receive(""""battery_level":62""")
            assertEquals(62, f.transport.pilotObservation.value?.battery?.value)
        }
    }

    @Test fun failedSocketCannotPublishDuringBackoffOrDisplaceItsScheduledRetry() = runTest {
        ListenerFixture(testScheduler).use { f ->
            val old = f.sockets.single()
            old.receive(""""battery_level":73""")
            val previous = requireNotNull(f.transport.pilotObservation.value)
            old.listener.onFailure(old, java.io.IOException("Fixture disconnect"), null)
            val retry = f.transport.connectionState.value as ConnectionState.Reconnecting
            assertEquals(1, retry.attempt)
            testScheduler.advanceTimeBy(50)
            old.receive(""""battery_level":11""")
            assertEquals(73, f.transport.robotState.value.batteryPercentage)
            assertEquals(previous, f.transport.pilotObservation.value)
            old.listener.onClosed(old, 1000, "Late fixture callback")
            old.listener.onFailure(old, java.io.IOException("Duplicate fixture callback"), null)
            assertEquals(retry, f.transport.connectionState.value)
            testScheduler.advanceTimeBy(50)
            testScheduler.runCurrent()
            assertEquals(2, f.sockets.size)
            val next = f.sockets.last()
            next.open()
            old.receive(""""battery_level":12""")
            assertNull(f.transport.pilotObservation.value)
            next.receive(""""battery_level":61""")
            assertEquals(61, f.transport.pilotObservation.value?.battery?.value)

            next.listener.onFailure(next, java.io.IOException("Fixture disconnect"), null)
            f.transport.close()
            testScheduler.advanceTimeBy(200L)
            testScheduler.runCurrent()
            assertEquals(ConnectionState.Closed, f.transport.connectionState.value)
            assertEquals(2, f.sockets.size)
        }
    }

    @Test fun selectionDuringReceiptCannotClaimAnEarlierReport() = runTest {
        var onReceipt: (() -> Unit)? = null
        val clock = AuthMonotonicClock {
            val action = onReceipt
            onReceipt = null
            action?.invoke()
            1_000L
        }
        ListenerFixture(testScheduler, clock).use { f ->
            f.connect(2L)
            val first = f.item.copy(initialState = RobotState(batteryPercentage = 82))
            onReceipt = { f.transport.selectDevice(first, 2L) }
            f.sockets.last().receive(""""battery_level":11""")
            assertNull(f.transport.pilotObservation.value)
            assertEquals(first.initialState, f.transport.robotState.value)
            f.sockets.last().receive(""""battery_level":55""")
            assertEquals(55, f.transport.pilotObservation.value?.battery?.value)
        }
    }

    @Test fun trafficBeforeSelectionKeepsTheConnectionActive() = runTest {
        ListenerFixture(testScheduler).use { f ->
            f.connect(2L)
            val socket = f.sockets.last()
            testScheduler.advanceTimeBy(19_000L)
            socket.receive(""""battery_level":11""")
            assertNull(f.transport.pilotObservation.value)
            f.transport.selectDevice(f.item, 2L)
            testScheduler.advanceTimeBy(1_001L)
            socket.allowedTestMessage = "fixture"
            assertEquals(true, f.transport.sendOutbound("fixture", 2L))
        }
    }

    @Test fun clearingAnEmptySelectionPreservesFirstBinding() = runTest {
        ListenerFixture(testScheduler).use { f ->
            f.connect(2L)
            f.transport.selectDevice(null, 2L)
            f.transport.selectDevice(f.item, 2L)
            f.sockets.last().receive(""""battery_level":55""")
            assertEquals(55, f.transport.robotState.value.batteryPercentage)
            assertEquals(55, f.transport.pilotObservation.value?.battery?.value)
        }
    }

    @Test fun newEpochWaitsForItsOwnFirstSelectionAndRejectsLaterReselection() = runTest {
        ListenerFixture(testScheduler).use { f ->
            f.sockets.single().receive(""""battery_level":73""")
            f.connect(2L)
            val next = f.sockets.last()
            val unselected = f.transport.robotState.value
            next.receive(""""battery_level":11""")
            assertNull("Selection from the previous epoch cannot own this reading", f.transport.pilotObservation.value)
            assertEquals(unselected, f.transport.robotState.value)
            f.transport.selectDevice(f.item, 2L)
            next.receive(""""battery_level":55""")
            assertEquals(55, f.transport.robotState.value.batteryPercentage)
            assertEquals(55, f.transport.pilotObservation.value?.battery?.value)
            f.transport.selectDevice(f.item.copy(thingName = "B"), 2L)
            f.transport.selectDevice(f.item, 2L)
            val reselected = f.transport.robotState.value
            next.receive(""""battery_level":12""")
            assertNull(f.transport.pilotObservation.value)
            assertEquals(reselected, f.transport.robotState.value)
        }
    }

    @Test fun reconnectDropsPriorConnectionFieldsBeforeAnyNewReport() = runTest {
        ListenerFixture(testScheduler).use { f ->
            val original = f.sockets.single()
            original.receive(""""battery_level":73""")
            assertEquals(73, f.transport.pilotObservation.value?.battery?.value)
            original.listener.onFailure(original, java.io.IOException("fixture disconnect"), null)
            testScheduler.advanceTimeBy(100)
            testScheduler.runCurrent()
            assertEquals(2, f.sockets.size)
            val next = f.sockets.last()
            next.open()
            assertNull(f.transport.pilotObservation.value)
            next.receive(""""working_status":"Pause" """)
            val report = requireNotNull(f.transport.pilotObservation.value)
            assertNull(report.battery)
            assertEquals(RobotMode.PAUSED, report.mode?.value)
        }
    }

    @Test fun oldListenerAfterReselectionCannotWriteEitherProjection() = runTest {
        ListenerFixture(testScheduler).use { f ->
            val socket = f.sockets.single()
            socket.receive(""""battery_level":73""")
            assertEquals(73, f.transport.robotState.value.batteryPercentage)
            f.transport.selectDevice(f.item.copy(thingName = "other"), 1L)
            f.transport.selectDevice(f.item, 1L)
            val previous = f.transport.robotState.value
            socket.receive(""""battery_level":11""")
            assertNull(f.transport.pilotObservation.value)
            assertEquals(previous, f.transport.robotState.value)
        }
    }

    private fun selectedTransport(): OkHttpWebSocketTransport {
        val transport = OkHttpWebSocketTransport(
            trustPolicy = TestLoopbackTrustPolicy(setOf(UriValidator.NormalizedOrigin("ws", "127.0.0.1", 8080))),
            authClock = AuthMonotonicClock { 1_000L }
        )
        transport.selectDevice(DeviceInventoryItem(
            thingName = "fixture", subType = "xs-x8-eu", nickname = "Fixture", isAdmin = true,
            capability = DeviceCapabilityClassifier.classify("xs-x8-eu")
        ), epoch = 1L)
        return transport
    }

    private fun report(transport: OkHttpWebSocketTransport, fields: String) {
        transport.onInboundFrameForTest(1L, transport.currentGeneration(),
            """{"notify_info":"thing_status_update","thing_name":"fixture",$fields}""")
    }

    @Test
    fun leadingZeroCannotTurnMalformedJsonIntoADeviceReport() {
        val transport = selectedTransport()
        try {
            report(transport, """"battery_level":64,"error_info":71""")
            val before = transport.robotState.value
            assertEquals(64, before.batteryPercentage)
            assertEquals(71, before.errorCode)
            report(transport, """"battery_level":01,"error_info":0""")
            assertEquals(before, transport.robotState.value)
        } finally {
            transport.close()
        }
    }

    @Test
    fun quotedNumbersCannotReplaceObservedBatteryOrFault() {
        val transport = selectedTransport()
        try {
            report(transport, """"battery_level":64,"error_info":71""")
            report(transport, """"battery_level":"0","error_info":"0","working_status":"charging"""")
            val state = transport.robotState.value
            assertEquals(64, state.batteryPercentage)
            assertEquals(71, state.errorCode)
            assertEquals(RobotMode.CHARGING, state.mode)
        } finally {
            transport.close()
        }
    }

    @Test
    fun mistypedFieldCannotDiscardValidSiblingObservations() {
        val transport = selectedTransport()
        try {
            report(transport, """"battery_level":64,"working_status":"charging","error_info":7""")
            report(transport, """"battery_level":false,"working_status":{},"error_info":71""")
            val state = transport.robotState.value
            assertEquals(64, state.batteryPercentage)
            assertEquals(RobotMode.CHARGING, state.mode)
            assertEquals(71, state.errorCode)
        } finally {
            transport.close()
        }
    }

    @Test
    fun invalidPartialFieldsPreservePriorObservations() {
        val transport = selectedTransport()
        try {
            report(transport, """"working_status":"Pause","battery_level":64""")
            report(transport, """"working_status":"unrecognized","battery_level":-1,"error_info":71""")
            assertEquals(64, transport.robotState.value.batteryPercentage)
            assertEquals(RobotMode.PAUSED, transport.robotState.value.mode)
            assertEquals(71, transport.robotState.value.errorCode)
            report(transport, """"battery_level":101""")
            assertEquals(64, transport.robotState.value.batteryPercentage)
            report(transport, """"battery_level":0""")
            assertEquals(0, transport.robotState.value.batteryPercentage)
            assertEquals(71, transport.robotState.value.errorCode)
        } finally {
            transport.close()
        }
    }

    @Test
    fun reportedStateAboveDecodeBudgetCannotReplaceValidState() {
        val transport = selectedTransport()
        try {
            report(transport, """"battery_level":46""")
            val before = transport.robotState.value
            val padding = " ".repeat(2 * 1024 * 1024)
            report(transport, """"battery_level":9$padding""")
            assertEquals(before, transport.robotState.value)
        } finally {
            transport.close()
        }
    }

    @Test
    fun multibyteReportAtByteLimitAppliesAndOneExtraByteIsRejected() {
        val transport = selectedTransport()
        try {
            val limit = 2_097_152
            val template = """{"notify_info":"thing_status_update","thing_name":"fixture","battery_level":37,"extra":"机器人"}"""
            val atLimit = template + " ".repeat(limit - template.toByteArray(Charsets.UTF_8).size)
            transport.onInboundFrameForTest(1L, transport.currentGeneration(), atLimit)
            assertEquals(37, transport.robotState.value.batteryPercentage)

            val before = transport.robotState.value
            val overLimit = atLimit.replace("37", "38") + " "
            transport.onInboundFrameForTest(1L, transport.currentGeneration(), overLimit)
            assertEquals(before, transport.robotState.value)
        } finally {
            transport.close()
        }
    }

    @Test
    fun partialReportsAcceptFullBatteryAndPreserveAbsentOrNullFields() {
        val transport = selectedTransport()
        try {
            report(transport, """"working_status":"Fault","battery_level":15,"error_info":71""")
            report(transport, """"battery_level":100,"working_status":null""")
            assertEquals(100, transport.robotState.value.batteryPercentage)
            assertEquals(RobotMode.FAULT, transport.robotState.value.mode)
            assertEquals(71, transport.robotState.value.errorCode)

            report(transport, """"working_status":" AutoClean ","battery_level":null,"error_info":0""")
            assertEquals(100, transport.robotState.value.batteryPercentage)
            assertEquals(RobotMode.CLEAN, transport.robotState.value.mode)
            assertEquals(0, transport.robotState.value.errorCode)
        } finally {
            transport.close()
        }
    }

    @Test
    fun malformedReportPreservesStateAndNextValidReportApplies() {
        val transport = selectedTransport()
        try {
            report(transport, """"working_status":"Pause","battery_level":62""")
            val before = transport.robotState.value
            report(transport, """"battery_level":8,"working_status":""")
            assertEquals(before, transport.robotState.value)
            report(transport, """"working_status":"charging"""")
            assertEquals(RobotMode.CHARGING, transport.robotState.value.mode)
            assertEquals(62, transport.robotState.value.batteryPercentage)
        } finally {
            transport.close()
        }
    }

    @Test
    fun testUnselectedUnknownAndUnsupportedTelemetryNeverMutatesRobotState() = runTest {
        val trustPolicy = TestLoopbackTrustPolicy(setOf(UriValidator.NormalizedOrigin("ws", "127.0.0.1", 8080)))
        val transport = OkHttpWebSocketTransport(
            trustPolicy = trustPolicy,
            authClock = AuthMonotonicClock { 1_000L },
            dispatchers = TestDispatcherProvider(StandardTestDispatcher(testScheduler))
        )
        val selectedLaser = DeviceInventoryItem(
            thingName = "selected_laser",
            subType = "yg-yw10001-a",
            nickname = "Selected Laser",
            isAdmin = true,
            capability = DeviceCapabilityClassifier.classify("yg-yw10001-a")
        )
        val unsupportedPeripheral = DeviceInventoryItem(
            thingName = "plug_01",
            subType = "sock-pw-1",
            nickname = "Smart Plug",
            isAdmin = true,
            capability = DeviceCapabilityClassifier.classify("sock-pw-1")
        )

        // Bind epoch 1 and select laser robot
        transport.selectDevice(selectedLaser, epoch = 1L)
        val gen1 = transport.currentGeneration()

        // 1. Unselected thing_name
        transport.onInboundFrameForTest(1L, gen1, """{"notify_info":"thing_status_update","thing_name":"other_robot","working_status":"Fault","battery_level":12}""")
        // 2. Unknown empty/unregistered thing_name
        transport.onInboundFrameForTest(1L, gen1, """{"notify_info":"thing_status_update","thing_name":"unknown_thing","working_status":"AutoClean","battery_level":25}""")
        // Assert unchanged defaults
        assertEquals(100, transport.robotState.value.batteryPercentage)
        assertEquals(RobotMode.DOCK, transport.robotState.value.mode)

        // 3. Valid selected laser frame DOES apply
        transport.onInboundFrameForTest(1L, gen1, """{"notify_info":"thing_status_update","thing_name":"selected_laser","working_status":"Pause","battery_level":64}""")
        assertEquals(64, transport.robotState.value.batteryPercentage)
        assertEquals(RobotMode.PAUSED, transport.robotState.value.mode)

        // 4. Selecting an unsupported peripheral prevents telemetry mutation for that peripheral
        transport.selectDevice(unsupportedPeripheral, epoch = 1L)
        val gen2 = transport.currentGeneration()
        transport.onInboundFrameForTest(1L, gen2, """{"notify_info":"thing_status_update","thing_name":"plug_01","working_status":"Fault","battery_level":10}""")
        assertEquals(100, transport.robotState.value.batteryPercentage)
        transport.close()
    }
}
