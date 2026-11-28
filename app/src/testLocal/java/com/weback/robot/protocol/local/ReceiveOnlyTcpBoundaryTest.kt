package com.weback.robot.protocol.local

import com.weback.robot.app.local.LocalMapConnectionState
import com.weback.robot.app.local.LocalMapRepository
import com.weback.robot.app.local.LocalMapTerminalReason
import com.weback.robot.core.AppContainerDependency
import com.weback.robot.core.OfflineAppContainer
import com.weback.robot.domain.model.CommandRejectionReason
import com.weback.robot.domain.model.CommandResult
import com.weback.robot.domain.model.RobotCommand
import com.weback.robot.domain.model.RobotState
import com.weback.robot.protocol.RobotTransport
import com.weback.robot.protocol.local.codec.HoslamTestFixtures
import com.weback.robot.security.LocalDiagnosticSanitizer
import com.weback.robot.security.LocalLanTrustPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * Test-only loopback socket delegate living strictly in `app/src/testLocal/`.
 * Delegates real OS TCP I/O to a loopback socket while reporting a controlled remote SocketAddress.
 */
internal class LoopbackTestSocket(
    private val realSocket: Socket,
    private val reportedRemoteAddress: SocketAddress?
) : Socket() {
    override fun connect(endpoint: SocketAddress?) = Unit
    override fun connect(endpoint: SocketAddress?, timeout: Int) = Unit
    override fun getInputStream(): InputStream = realSocket.getInputStream()
    override fun getOutputStream(): OutputStream = realSocket.getOutputStream()
    override fun getRemoteSocketAddress(): SocketAddress? = reportedRemoteAddress
    override fun getInetAddress(): InetAddress? = (reportedRemoteAddress as? InetSocketAddress)?.address
    override fun getPort(): Int = (reportedRemoteAddress as? InetSocketAddress)?.port ?: 0
    override fun setSoTimeout(timeout: Int) { realSocket.soTimeout = timeout }
    override fun getSoTimeout(): Int = realSocket.soTimeout
    override fun isClosed(): Boolean = realSocket.isClosed
    override fun isConnected(): Boolean = realSocket.isConnected
    override fun close() = realSocket.close()
}

@OptIn(ExperimentalCoroutinesApi::class)
class ReceiveOnlyTcpBoundaryTest {

    @Test
    fun loopbackServerReceivesZeroApplicationBytesAcrossValidStreamEofAndCodecErrors() = runBlocking {
        val validBytes = HoslamTestFixtures.loadResourceBytes("valid_mixed.bin")
        val receivedFromClient = AtomicInteger(0)
        val peerObservedEof = CountDownLatch(1)

        ServerSocket(0, 1, InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))).use { server ->
            val serverThread = Thread {
                server.accept().use { client ->
                    val reader = Thread {
                        val buf = ByteArray(256)
                        val n = client.getInputStream().read(buf)
                        if (n > 0) receivedFromClient.addAndGet(n)
                        peerObservedEof.countDown()
                    }
                    reader.start()
                    val out = client.getOutputStream()
                    out.write(validBytes, 0, 40)
                    out.flush()
                    Thread.sleep(15)
                    out.write(validBytes, 40, validBytes.size - 40)
                    out.flush()
                    client.shutdownOutput()
                    reader.join(2_000)
                }
            }
            serverThread.start()

            val source = ReceiveOnlyTcpSource(
                targetHost = "192.168.10.20",
                targetPort = 9999,
                trustPolicy = LocalLanTrustPolicy(),
                sanitizer = LocalDiagnosticSanitizer(),
                ioDispatcher = Dispatchers.IO,
                socketOpener = { endpoint, timeoutMs ->
                    val real = Socket(Proxy.NO_PROXY)
                    real.connect(InetSocketAddress(InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)), server.localPort), timeoutMs)
                    LoopbackTestSocket(real, endpoint.toSocketAddress())
                }
            )

            val events = source.openStream().toList()
            assertTrue(events.first() is LocalTelemetryEvent.Connected)
            assertTrue((events.first() as LocalTelemetryEvent.Connected).peerVerified)
            assertEquals(LocalTelemetryEvent.EndOfStream, events.last())
            val reassembled = events.filterIsInstance<LocalTelemetryEvent.BytesChunk>()
                .flatMap { it.copyBytes().toList() }
                .toByteArray()
            assertEquals(validBytes.size, reassembled.size)
            assertTrue("Peer must observe clean EOF", peerObservedEof.await(2, TimeUnit.SECONDS))
            assertEquals("ReceiveOnlyTcpSource must write ZERO application bytes", 0, receivedFromClient.get())
            serverThread.join(2_000)
        }
    }

    @Test
    fun cancellationAndCloseUnblockBlockedReadPromptlyWithZeroOutboundBytes() = runBlocking {
        val peerAccepted = CountDownLatch(1)
        val peerObservedEof = CountDownLatch(1)
        val bytesWrittenByApp = AtomicInteger(0)

        ServerSocket(0, 1, InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))).use { server ->
            val serverThread = Thread {
                server.accept().use { client ->
                    peerAccepted.countDown()
                    val buf = ByteArray(128)
                    val n = client.getInputStream().read(buf)
                    if (n > 0) bytesWrittenByApp.addAndGet(n)
                    peerObservedEof.countDown()
                }
            }
            serverThread.start()

            val source = ReceiveOnlyTcpSource(
                targetHost = "10.0.0.42",
                targetPort = 9999,
                ioDispatcher = Dispatchers.IO,
                socketOpener = { endpoint, timeoutMs ->
                    val real = Socket(Proxy.NO_PROXY)
                    real.connect(InetSocketAddress(InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)), server.localPort), timeoutMs)
                    LoopbackTestSocket(real, endpoint.toSocketAddress())
                }
            )

            val job = launch(Dispatchers.IO) {
                source.openStream().collect { }
            }
            assertTrue("Server must accept connection", peerAccepted.await(2, TimeUnit.SECONDS))
            val cancelStart = System.nanoTime()
            job.cancel()
            job.join()
            val elapsedMs = (System.nanoTime() - cancelStart) / 1_000_000L
            assertTrue("Cancelling blocked TCP collector must close socket <= 1_000 ms (took ${elapsedMs}ms)", elapsedMs <= 1_000L)
            assertTrue("Peer must observe EOF upon cancellation", peerObservedEof.await(2, TimeUnit.SECONDS))
            assertEquals(0, bytesWrittenByApp.get())
            serverThread.join(2_000)
        }
    }

    @Test
    fun generationSafeCloseDoesNotCloseNewerSessionSocketAndMismatchedPeerIsRejected() = runBlocking {
        val invalidEndpointOpenCalls = AtomicInteger(0)
        val invalidSource = ReceiveOnlyTcpSource(
            targetHost = "8.8.8.8",
            targetPort = 9999,
            socketOpener = { _, _ ->
                invalidEndpointOpenCalls.incrementAndGet()
                error("socketOpener must not be called for invalid endpoint")
            }
        )
        val invalidEvents = invalidSource.openStream().toList()
        assertEquals(0, invalidEndpointOpenCalls.get())
        assertEquals(listOf(LocalTelemetryEvent.StreamFailure(LocalStreamFailureCode.TRUST_REJECTED)), invalidEvents)

        // Mismatched post-connect peer address must fail closed and close socket immediately
        ServerSocket(0, 1, InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))).use { server ->
            val socketRef = AtomicReference<Socket?>()
            val serverThread = Thread {
                server.accept().use { client ->
                    client.getInputStream().read()
                }
            }
            serverThread.start()

            val spoofedSource = ReceiveOnlyTcpSource(
                targetHost = "192.168.10.20",
                targetPort = 9999,
                ioDispatcher = Dispatchers.IO,
                socketOpener = { _, timeoutMs ->
                    val real = Socket(Proxy.NO_PROXY)
                    real.connect(InetSocketAddress(InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)), server.localPort), timeoutMs)
                    LoopbackTestSocket(
                        real,
                        InetSocketAddress(InetAddress.getByAddress(byteArrayOf(192.toByte(), 168.toByte(), 10, 99)), 9999)
                    ).also { socketRef.set(it) }
                }
            )
            val mismatchEvents = spoofedSource.openStream().toList()
            assertEquals(listOf(LocalTelemetryEvent.StreamFailure(LocalStreamFailureCode.TRUST_REJECTED)), mismatchEvents)
            assertTrue("Socket must be closed after peer mismatch", socketRef.get()?.isClosed == true)
            serverThread.join(2_000)
        }

        // Generation safety: closing gen 1 must not close gen 2's open socket
        ServerSocket(0, 2, InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))).use { server ->
            val gen2Connected = CountDownLatch(1)
            val serverThread = Thread {
                val s1 = server.accept()
                val s2 = server.accept()
                s1.getInputStream().read()
                s2.getInputStream().read()
                s1.close()
                s2.close()
            }
            serverThread.start()
            val sockets = mutableListOf<Socket>()
            val source = ReceiveOnlyTcpSource(
                targetHost = "192.168.10.20",
                targetPort = 9999,
                ioDispatcher = Dispatchers.IO,
                socketOpener = { endpoint, timeoutMs ->
                    val real = Socket(Proxy.NO_PROXY)
                    real.connect(InetSocketAddress(InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)), server.localPort), timeoutMs)
                    LoopbackTestSocket(real, endpoint.toSocketAddress()).also { synchronized(sockets) { sockets.add(it) } }
                }
            )
            val job1 = launch(Dispatchers.IO) { source.openStream().collect { } }
            delay(50)
            val job2 = launch(Dispatchers.IO) {
                source.openStream().collect { ev ->
                    if (ev is LocalTelemetryEvent.Connected) gen2Connected.countDown()
                }
            }
            assertTrue(gen2Connected.await(2, TimeUnit.SECONDS))
            job1.cancel()
            job1.join()
            assertTrue("Gen 1 socket must be closed", sockets[0].isClosed)
            assertFalse("Closing Gen 1 must NOT close Gen 2 active socket", sockets[1].isClosed)
            job2.cancel()
            job2.join()
            serverThread.join(2_000)
        }
    }

    @Test
    fun structuralApiHasZeroOutboundWriteMethodsAndZeroSimulatorOrCloudFallbackWithPositiveControl() = runBlocking {
        val methods = (LocalTelemetryStreamSource::class.java.methods + ReceiveOnlyTcpSource::class.java.methods)
            .map { it.name }
        assertFalse(methods.any { it.contains("sendCommand") || it.contains("write") || it.contains("OutputStream") })

        val sendCount = AtomicInteger(0)
        val robotProviderCount = AtomicInteger(0)
        val resolutions = mutableListOf<AppContainerDependency>()
        val spyRobot = object : RobotTransport, AutoCloseable {
            override val robotState: StateFlow<RobotState> = MutableStateFlow(RobotState()).asStateFlow()
            override suspend fun sendCommand(command: RobotCommand): CommandResult {
                sendCount.incrementAndGet()
                return CommandResult.Rejected(CommandRejectionReason.TRANSPORT_ERROR, "spy", 0L)
            }
            override fun close() = Unit
        }
        val container = OfflineAppContainer(
            robotTransportProvider = {
                robotProviderCount.incrementAndGet()
                spyRobot
            },
            localStreamSourceProvider = {
                ReceiveOnlyTcpSource(
                    targetHost = "8.8.8.8", // triggers TRUST_REJECTED error
                    targetPort = 9999
                )
            },
            dependencyResolutionObserver = { resolutions.add(it) }
        )
        try {
            val repo = container.localMapRepository
            repo.startSession()
            delay(80)
            assertEquals(LocalMapConnectionState.ERROR, repo.state.value.connectionState)
            assertEquals(LocalMapTerminalReason.TRUST_REJECTED, repo.state.value.terminalReason)
            assertEquals(0, robotProviderCount.get())
            assertEquals(0, sendCount.get())
            assertFalse(resolutions.contains(AppContainerDependency.ROBOT_TRANSPORT))

            // Positive control proving spy records when simulator is explicitly invoked
            val explicitResult = container.robotTransport.sendCommand(RobotCommand.CLEAN)
            assertTrue(explicitResult is CommandResult.Rejected)
            assertEquals(1, robotProviderCount.get())
            assertEquals(1, sendCount.get())
        } finally {
            container.close()
        }
    }

    @Test
    fun connectingBlockedSocketClosesWithin1000msOnCancellationAndFailingConnectClosesSocket() = runBlocking {
        val connectEntered = CountDownLatch(1)
        val closeCalled = CountDownLatch(1)
        val blockingSocket = object : Socket() {
            @Volatile
            private var closedFlag = false
            override fun connect(endpoint: SocketAddress?) = connect(endpoint, 0)
            override fun connect(endpoint: SocketAddress?, timeout: Int) {
                connectEntered.countDown()
                if (!closeCalled.await(5, TimeUnit.SECONDS)) {
                    throw java.net.SocketTimeoutException("connect timed out")
                }
                throw java.net.SocketException("Socket closed")
            }
            override fun isClosed(): Boolean = closedFlag
            override fun close() {
                closedFlag = true
                closeCalled.countDown()
            }
        }

        val source = ReceiveOnlyTcpSource(
            targetHost = "192.168.10.20",
            targetPort = 9999,
            ioDispatcher = Dispatchers.IO,
            unconnectedSocketFactory = { blockingSocket }
        )
        val job = launch(Dispatchers.IO) {
            source.openStream().collect { }
        }
        assertTrue("connect() must be entered", connectEntered.await(2, TimeUnit.SECONDS))
        val cancelStart = System.nanoTime()
        job.cancel()
        job.join()
        val elapsedMs = (System.nanoTime() - cancelStart) / 1_000_000L
        assertTrue("CONNECTING close() must interrupt connect <= 1_000 ms (took ${elapsedMs}ms)", elapsedMs <= 1_000L)
        assertTrue("Socket must be closed on CONNECTING cancellation", blockingSocket.isClosed)

        // Default connect failure path must close socket before returning failure (zero FD leak)
        val failingSocket = object : Socket() {
            @Volatile
            private var closedFlag = false
            override fun connect(endpoint: SocketAddress?, timeout: Int) {
                throw java.io.IOException("simulated unreachable host")
            }
            override fun isClosed(): Boolean = closedFlag
            override fun close() {
                closedFlag = true
            }
        }
        val failingSource = ReceiveOnlyTcpSource(
            targetHost = "192.168.10.20",
            targetPort = 9999,
            ioDispatcher = Dispatchers.IO,
            unconnectedSocketFactory = { failingSocket }
        )
        val events = failingSource.openStream().toList()
        assertEquals(listOf(LocalTelemetryEvent.StreamFailure(LocalStreamFailureCode.IO_FAILURE)), events)
        assertTrue("Socket must be closed when connect() throws", failingSocket.isClosed)
    }
}
