package com.weback.robot.protocol.ws

import com.weback.robot.core.AuthMonotonicClock
import com.weback.robot.domain.device.DeviceCapabilityClassifier
import com.weback.robot.domain.model.AuthFailureReason
import com.weback.robot.domain.model.ConnectionState
import com.weback.robot.domain.model.DeviceInventoryItem
import com.weback.robot.domain.model.RobotState
import com.weback.robot.domain.model.SessionCredentials
import com.weback.robot.security.TestLoopbackTrustPolicy
import com.weback.robot.security.UriValidator
import com.weback.robot.testutils.TestDispatcherProvider
import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Offline literal traces from oracle3998: socket enqueue is never a physical command or ACK. */
@OptIn(ExperimentalCoroutinesApi::class)
class R8sTransportEpochLifecycleTest {

    @Test
    fun crossEpochSelectionRetiresOldSocketAndRequiresFreshConnect() = runTest {
        Fixture(testScheduler).use { f ->
            f.transport.connect(f.sessionA, 1L)
            val socketA = f.sockets.single()
            socketA.open()
            f.transport.selectDevice(f.itemA, 1L)
            assertEquals(1, f.sockets.size)
            assertEquals(1L, (f.transport.connectionState.value as ConnectionState.Connected).epoch)

            f.transport.selectDevice(f.itemB, 2L)
            // Capture both effects before retirement assertions can hide the semantic RED witness.
            val crossEpochAccepted = f.transport.sendOutbound(PAYLOAD, 2L)
            val oldSocketSendsAtAttempt = socketA.sentTexts.toList()
            val allSendsAtAttempt = f.sentTexts()
            assertFalse(
                "Epoch 2 must not enqueue on A: old=$oldSocketSendsAtAttempt, all=$allSendsAtAttempt",
                crossEpochAccepted
            )
            assertEquals(emptyList<String>(), oldSocketSendsAtAttempt)
            assertEquals(emptyList<String>(), allSendsAtAttempt)
            assertTrue("A must receive a retirement request", socketA.closeCodes.isNotEmpty() || socketA.cancelCount > 0)
            f.assertOnlySelectedBRemains()

            // Report B from the stale A listener so wrong-device filtering cannot mask epoch fencing.
            val staleCallbacks = listOf<() -> Unit>(
                { socketA.open() },
                { socketA.reportB(99) },
                { socketA.fail() },
                { socketA.closing() },
                { socketA.closed() }
            )
            staleCallbacks.forEach { callback ->
                callback()
                f.assertOnlySelectedBRemains()
            }
            testScheduler.advanceTimeBy(1_000L)
            testScheduler.runCurrent()
            f.assertOnlySelectedBRemains()

            f.transport.connect(f.sessionB, 2L)
            assertEquals(2, f.sockets.size)
            val socketB = f.sockets[1]
            assertEquals("fixture-token-B", socketB.handshake.header("token"))
            assertEquals("fixture-region-B", socketB.handshake.header("region"))
            assertFalse(f.transport.sendOutbound(PAYLOAD, 2L))
            assertEquals(emptyList<String>(), f.sentTexts())

            socketB.open()
            val connectedB = f.transport.connectionState.value as ConnectionState.Connected
            assertEquals(2L, connectedB.epoch)
            assertTrue(f.transport.sendOutbound(PAYLOAD, 2L))
            assertFalse(f.transport.sendOutbound(PAYLOAD, 1L))
            assertEquals(emptyList<String>(), socketA.sentTexts)
            assertEquals(listOf(PAYLOAD), socketB.sentTexts)

            socketB.reportB(55)
            assertEquals(55, f.transport.robotState.value.batteryPercentage)
            assertEquals(55, f.transport.pilotObservation.value?.battery?.value)
            val currentRobot = f.transport.robotState.value
            val currentObservation = f.transport.pilotObservation.value
            staleCallbacks.forEach { callback ->
                callback()
                assertEquals(connectedB, f.transport.connectionState.value)
                assertEquals(currentRobot, f.transport.robotState.value)
                assertEquals(currentObservation, f.transport.pilotObservation.value)
                assertEquals(2, f.sockets.size)
                assertEquals(emptyList<String>(), socketA.sentTexts)
                assertEquals(listOf(PAYLOAD), socketB.sentTexts)
                assertTrue(f.invalidations.isEmpty())
            }
            testScheduler.advanceTimeBy(1_000L)
            testScheduler.runCurrent()
            assertEquals(connectedB, f.transport.connectionState.value)
            assertEquals(currentRobot, f.transport.robotState.value)
            assertEquals(currentObservation, f.transport.pilotObservation.value)
            assertEquals(2, f.sockets.size)
            assertEquals(emptyList<String>(), socketA.sentTexts)
            assertEquals(listOf(PAYLOAD), socketB.sentTexts)
            assertTrue(f.invalidations.isEmpty())
        }
    }

    @Test
    fun epochChangeCancelsQueuedOldReconnect() = runTest {
        Fixture(testScheduler).use { f ->
            f.transport.connect(f.sessionA, 1L)
            val socketA = f.sockets.single()
            socketA.open()
            f.transport.selectDevice(f.itemA, 1L)
            socketA.fail()
            val retryA = f.transport.connectionState.value as ConnectionState.Reconnecting
            assertEquals(1L, retryA.epoch)
            assertEquals(1, f.sockets.size)
            assertEquals(emptyList<String>(), f.sentTexts())
            // Start the queued coroutine, leaving its 100 ms delay pending before the epoch switch.
            testScheduler.runCurrent()

            f.transport.selectDevice(f.itemB, 2L)
            assertFalse(f.transport.sendOutbound(PAYLOAD, 2L))
            f.assertOnlySelectedBRemains()
            testScheduler.advanceTimeBy(1_000L)
            testScheduler.runCurrent()
            f.assertOnlySelectedBRemains()

            f.transport.connect(f.sessionB, 2L)
            assertEquals(2, f.sockets.size)
            val socketB = f.sockets[1]
            assertEquals("fixture-token-B", socketB.handshake.header("token"))
            assertEquals("fixture-region-B", socketB.handshake.header("region"))
            assertFalse(f.transport.sendOutbound(PAYLOAD, 2L))
            assertEquals(emptyList<String>(), f.sentTexts())
            socketB.open()
            assertEquals(2L, (f.transport.connectionState.value as ConnectionState.Connected).epoch)
            assertTrue(f.transport.sendOutbound(PAYLOAD, 2L))
            assertFalse(f.transport.sendOutbound(PAYLOAD, 1L))
            assertEquals(emptyList<String>(), socketA.sentTexts)
            assertEquals(listOf(PAYLOAD), socketB.sentTexts)
            assertTrue(f.invalidations.isEmpty())
        }
    }

    private class Fixture(scheduler: TestCoroutineScheduler) : AutoCloseable {
        val sockets = mutableListOf<RecordingSocket>()
        val invalidations = mutableListOf<Pair<Long, AuthFailureReason>>()
        val itemA = item("fixture-A", 40)
        val itemB = item("fixture-B", 20)
        val sessionA = session("fixture-token-A", "fixture-region-A")
        val sessionB = session("fixture-token-B", "fixture-region-B")
        val transport = OkHttpWebSocketTransport(
            trustPolicy = TestLoopbackTrustPolicy(
                setOf(UriValidator.NormalizedOrigin("ws", "127.0.0.1", 8080))
            ),
            authClock = AuthMonotonicClock { 1_000L + scheduler.currentTime },
            dispatchers = TestDispatcherProvider(StandardTestDispatcher(scheduler)),
            connectionConfig = ConnectionConfig(reconnectDelayMs = 100L, maxReconnectAttempts = 2),
            client = object : OkHttpClient() {
                override fun newWebSocket(request: Request, listener: WebSocketListener): WebSocket =
                    RecordingSocket(request, listener).also { sockets += it }
            },
            onSessionInvalidated = { epoch, reason -> invalidations += epoch to reason }
        )

        fun sentTexts(): List<String> = sockets.flatMap { it.sentTexts }.toList()

        fun assertOnlySelectedBRemains() {
            assertEquals(1, sockets.size)
            assertEquals(emptyList<String>(), sentTexts())
            assertFalse(transport.connectionState.value is ConnectionState.Connected)
            assertEquals(20, transport.robotState.value.batteryPercentage)
            assertNull(transport.pilotObservation.value)
            assertTrue(invalidations.isEmpty())
        }

        override fun close() = transport.close()

        private fun item(thingName: String, battery: Int) = DeviceInventoryItem(
            thingName = thingName,
            subType = "xs-x8-eu",
            nickname = thingName,
            isAdmin = true,
            capability = DeviceCapabilityClassifier.classify("xs-x8-eu"),
            initialState = RobotState(name = thingName, batteryPercentage = battery)
        )

        private fun session(token: String, region: String) = SessionCredentials(
            jwtToken = token,
            apiUrl = "http://127.0.0.1:8080",
            wssUrl = "ws://127.0.0.1:8080",
            regionName = region,
            expiresInSeconds = 3_600L,
            issuedAtElapsedMs = 0L
        )
    }

    private class RecordingSocket(
        val handshake: Request,
        private val listener: WebSocketListener
    ) : WebSocket {
        val sentTexts = mutableListOf<String>()
        val closeCodes = mutableListOf<Int>()
        var cancelCount = 0
            private set

        override fun request(): Request = handshake
        override fun queueSize(): Long = 0L

        override fun send(text: String): Boolean {
            check(text == PAYLOAD) { "Only the harmless fixture literal may be enqueued" }
            sentTexts += text
            return true
        }

        override fun send(bytes: ByteString): Boolean = error("No binary fixture sends")

        override fun close(code: Int, reason: String?): Boolean {
            closeCodes += code
            return true
        }

        override fun cancel() {
            cancelCount++
        }

        fun open() {
            val response = Response.Builder().request(handshake).protocol(Protocol.HTTP_1_1)
                .code(101).message("Switching Protocols").build()
            listener.onOpen(this, response)
        }

        fun reportB(battery: Int) {
            listener.onMessage(
                this,
                """{"notify_info":"thing_status_update","thing_name":"fixture-B","battery_level":$battery}"""
            )
        }

        fun fail() = listener.onFailure(this, IOException("Fixture disconnect"), null)
        fun closing() = listener.onClosing(this, 1000, "Fixture complete")
        fun closed() = listener.onClosed(this, 1000, "Fixture complete")
    }

    private companion object {
        const val PAYLOAD = """{"fixture":"epoch-2"}"""
    }
}
