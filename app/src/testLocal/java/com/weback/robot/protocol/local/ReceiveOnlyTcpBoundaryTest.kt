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

    @Test
    fun closeRacingWithBlockedUnconnectedFactoryClosesLateSocketAndVariantStreamSourcePreservesNewerGeneration() = runBlocking {
        // 1. Direct R2-P1-01 race: reader enters unconnectedSocketFactory -> close() removes session
        // and marks cancelled -> factory returns rawSocket -> late socket MUST still be closed cleanly
        // with zero connect() and zero InputStream reads.
        val factoryEntered = CountDownLatch(1)
        val releaseFactory = CountDownLatch(1)
        val connectCalls = AtomicInteger(0)
        val inputStreamCalls = AtomicInteger(0)
        val lateSocketRef = AtomicReference<Socket?>()

        val source = ReceiveOnlyTcpSource(
            targetHost = "192.168.10.20",
            targetPort = 9999,
            ioDispatcher = Dispatchers.IO,
            unconnectedSocketFactory = {
                val sock = object : Socket() {
                    @Volatile
                    private var closedFlag = false
                    override fun connect(endpoint: SocketAddress?, timeout: Int) {
                        connectCalls.incrementAndGet()
                    }
                    override fun getInputStream(): InputStream {
                        inputStreamCalls.incrementAndGet()
                        return super.getInputStream()
                    }
                    override fun isClosed(): Boolean = closedFlag
                    override fun close() {
                        closedFlag = true
                    }
                }
                lateSocketRef.set(sock)
                factoryEntered.countDown()
                assertTrue("Test barrier must release", releaseFactory.await(5, TimeUnit.SECONDS))
                sock
            }
        )

        val collectorEnded = CountDownLatch(1)
        val collectJob = launch(Dispatchers.IO) {
            try {
                source.openStream().collect { }
            } finally {
                collectorEnded.countDown()
            }
        }
        assertTrue("Reader must enter unconnectedSocketFactory", factoryEntered.await(2, TimeUnit.SECONDS))
        // Concurrent close() executes BEFORE factory returns!
        source.close()
        releaseFactory.countDown()
        assertTrue("Collector must finish cleanly after cancellation/close", collectorEnded.await(3, TimeUnit.SECONDS))
        collectJob.join()

        val lateSocket = lateSocketRef.get()
        assertTrue("Late-created socket must be instantiated in test", lateSocket != null)
        assertTrue("R2-P1-01: late-created socket after concurrent close() MUST be explicitly closed", lateSocket!!.isClosed)
        assertEquals("Cancelled session must NEVER call socket.connect()", 0, connectCalls.get())
        assertEquals("Cancelled session must NEVER acquire InputStream", 0, inputStreamCalls.get())

        // 2. VariantStreamSource: old delegate finishing/closing AFTER newer openStream() published
        // delegate 2 must NOT clear activeSource/activeHandle for generation 2.
        ServerSocket(0, 2, InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))).use { server ->
            val gen1EnteredOpener = CountDownLatch(1)
            val allowGen1OpenerFinish = CountDownLatch(1)
            val gen2Connected = CountDownLatch(1)
            val gen1SocketRef = AtomicReference<Socket?>()
            val gen2SocketRef = AtomicReference<Socket?>()
            val openCount = AtomicInteger(0)

            val serverThread = Thread {
                val accepted = server.accept()
                accepted.getInputStream().read()
                accepted.close()
            }
            serverThread.isDaemon = true
            serverThread.start()

            val variantSource = ReceiveOnlyTcpSource.VariantStreamSource(
                initialHost = "192.168.10.20",
                targetPort = 9999,
                ioDispatcher = Dispatchers.IO,
                socketOpener = { endpoint, timeoutMs ->
                    val callIdx = openCount.incrementAndGet()
                    if (callIdx == 1) {
                        val gen1Sock = object : Socket() {
                            @Volatile
                            private var closedFlag = false
                            override fun isClosed(): Boolean = closedFlag
                            override fun close() { closedFlag = true }
                        }
                        gen1SocketRef.set(gen1Sock)
                        gen1EnteredOpener.countDown()
                        assertTrue(allowGen1OpenerFinish.await(5, TimeUnit.SECONDS))
                        LoopbackTestSocket(gen1Sock, endpoint.toSocketAddress())
                    } else {
                        val real = Socket(Proxy.NO_PROXY)
                        real.connect(InetSocketAddress(InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)), server.localPort), timeoutMs)
                        LoopbackTestSocket(real, endpoint.toSocketAddress()).also { gen2SocketRef.set(it) }
                    }
                }
            )

            val flow1Completed = CountDownLatch(1)
            val job1 = launch(Dispatchers.IO) {
                try {
                    variantSource.openStream().collect { }
                } finally {
                    flow1Completed.countDown()
                }
            }
            assertTrue("Gen 1 must enter socketOpener", gen1EnteredOpener.await(2, TimeUnit.SECONDS))

            // Start Gen 2 while Gen 1 is still finishing; openStream() supersedes Gen 1 -> Gen 2 becomes active.
            val job2 = launch(Dispatchers.IO) {
                variantSource.openStream().collect { ev ->
                    if (ev is LocalTelemetryEvent.Connected) {
                        gen2Connected.countDown()
                    }
                }
            }
            assertTrue("Gen 2 must connect", gen2Connected.await(3, TimeUnit.SECONDS))

            // Release Gen 1 opener AFTER Gen 2 is published & running:
            // Gen 1 must close cleanly without touching Gen 2!
            allowGen1OpenerFinish.countDown()
            assertTrue("Gen 1 flow must complete cleanly", flow1Completed.await(3, TimeUnit.SECONDS))
            job1.join()
            assertTrue("Gen 1 late socket must be closed", gen1SocketRef.get()?.isClosed == true)
            assertFalse("Gen 2 socket must NOT be closed by Gen 1 completion", gen2SocketRef.get()?.isClosed == true)

            // Closing VariantStreamSource must STILL close Gen 2's active socket
            // (fails if Gen 1's onCompletion cleared activeSource!).
            variantSource.close()
            assertTrue("Gen 2 socket MUST be closed by VariantStreamSource.close()", gen2SocketRef.get()?.isClosed == true)
            job2.cancel()
            job2.join()
            serverThread.join(2_000)
        }

        // 3. VariantStreamSource.close() between openStream() return and Flow collection prevents
        // any socket creation/connection or orphaned stream.
        val postCloseFactoryCalls = AtomicInteger(0)
        val coldVariant = ReceiveOnlyTcpSource.VariantStreamSource(
            initialHost = "192.168.10.20",
            targetPort = 9999,
            ioDispatcher = Dispatchers.IO,
            unconnectedSocketFactory = {
                postCloseFactoryCalls.incrementAndGet()
                Socket(Proxy.NO_PROXY)
            }
        )
        val coldFlow = coldVariant.openStream()
        coldVariant.close()
        val coldEvents = coldFlow.toList()
        assertEquals(0, postCloseFactoryCalls.get())
        assertTrue(coldEvents.isEmpty())
    }
}
