package com.weback.robot.app.local

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.MainActivity
import com.weback.robot.WeBackApplication
import com.weback.robot.core.MonotonicClock
import com.weback.robot.core.OfflineAppContainer
import com.weback.robot.domain.map.HoslamFrameKind
import com.weback.robot.protocol.local.LocalTelemetryEvent
import com.weback.robot.protocol.local.LocalTelemetrySourceKind
import com.weback.robot.protocol.local.ReceiveOnlyTcpSource
import com.weback.robot.protocol.local.codec.HoslamTestFixtures
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class LocalLifecycleTeardownTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private fun buildMapFrame(width: Int = 2, height: Int = 2, fill: Int = 0x6A): ByteArray {
        val pixels = ByteArray(width * height) { fill.toByte() }
        return HoslamTestFixtures.buildMapFrameBytes(width.toLong(), height.toLong(), pixels)
    }

    private fun openLoopback(endpoint: com.weback.robot.security.LocalLanTrustPolicy.ValidatedEndpoint, timeoutMs: Int, serverPort: Int): Socket {
        val real = Socket(Proxy.NO_PROXY)
        real.connect(InetSocketAddress(InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)), serverPort), timeoutMs)
        val cls = Class.forName("com.weback.robot.protocol.local.LoopbackTestSocket")
        return cls.getDeclaredConstructor(Socket::class.java, java.net.SocketAddress::class.java)
            .newInstance(real, endpoint.toSocketAddress()) as Socket
    }

    @Test
    fun blockedLoopbackReadTearsDownWithin1000msAcrossStopTargetExitBackgroundRotationAndPreventsStaleCodecTags() = runBlocking {
        ServerSocket(0, 8, InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))).use { server ->
            val connectedCount = AtomicInteger(0)
            val peerAcceptedLatches = mutableListOf<CountDownLatch>()
            val peerEofLatches = mutableListOf<CountDownLatch>()

            fun armServerAccept(sendMapFrame: Boolean = true): Pair<CountDownLatch, CountDownLatch> {
                val accepted = CountDownLatch(1)
                val eof = CountDownLatch(1)
                val thread = Thread {
                    server.accept().use { client ->
                        accepted.countDown()
                        connectedCount.incrementAndGet()
                        if (sendMapFrame) {
                            client.getOutputStream().write(buildMapFrame())
                            client.getOutputStream().flush()
                        }
                        client.getInputStream().read() // blocks until client closes socket
                        eof.countDown()
                    }
                }
                thread.isDaemon = true
                thread.start()
                peerAcceptedLatches.add(accepted)
                peerEofLatches.add(eof)
                return accepted to eof
            }

            var currentNowMs = 1_000L
            val variantSource = ReceiveOnlyTcpSource.VariantStreamSource(
                initialHost = "192.168.10.20",
                ioDispatcher = Dispatchers.IO,
                socketOpener = { ep, timeoutMs -> openLoopback(ep, timeoutMs, server.localPort) }
            )
            val logger = LocalDiagnosticLogger()
            val repo = LocalMapRepository(
                streamSource = variantSource,
                clock = MonotonicClock { currentNowMs },
                diagnosticLogger = logger
            )

            try {
                // 1. UserStop from STREAMING closes blocked read <= 1000ms -> IDLE & clears snapshot
                val (acc1, eof1) = armServerAccept(sendMapFrame = true)
                repo.startLiveSession()
                assertTrue(acc1.await(2, TimeUnit.SECONDS))
                waitUntil("STREAMING active") { repo.state.value.connectionState == LocalMapConnectionState.STREAMING }
                val stopStart = System.nanoTime()
                repo.stopSession()
                assertTrue("Peer must see close <= 1000ms on stop", eof1.await(1, TimeUnit.SECONDS))
                val stopMs = (System.nanoTime() - stopStart) / 1_000_000L
                assertTrue("Teardown took ${stopMs}ms (>1000ms)", stopMs <= 1_000L)
                assertEquals(LocalMapConnectionState.IDLE, repo.state.value.connectionState)
                assertNull(repo.state.value.currentSnapshot)

                // 2. TargetChange from WAITING_FOR_MAP -> IDLE
                val (acc2, eof2) = armServerAccept(sendMapFrame = false)
                repo.startLiveSession()
                assertTrue(acc2.await(2, TimeUnit.SECONDS))
                waitUntil("WAITING_FOR_MAP active") { repo.state.value.connectionState == LocalMapConnectionState.WAITING_FOR_MAP }
                repo.updateTargetHost("192.168.10.21")
                assertTrue("Peer must see close <= 1000ms on target change", eof2.await(1, TimeUnit.SECONDS))
                assertEquals(LocalMapConnectionState.IDLE, repo.state.value.connectionState)
                assertNull(repo.state.value.currentSnapshot)

                // 3. Background from STREAMING -> DISCONNECTED(BACKGROUNDED) + cleared snapshot
                val (acc3, eof3) = armServerAccept(sendMapFrame = true)
                repo.startLiveSession()
                assertTrue(acc3.await(2, TimeUnit.SECONDS))
                waitUntil("STREAMING active before background") { repo.state.value.connectionState == LocalMapConnectionState.STREAMING }
                repo.onLifecycleBackground()
                assertTrue("Peer must see close <= 1000ms on background", eof3.await(1, TimeUnit.SECONDS))
                assertEquals(LocalMapConnectionState.DISCONNECTED, repo.state.value.connectionState)
                assertEquals(LocalMapTerminalReason.BACKGROUNDED, repo.state.value.terminalReason)
                assertNull(repo.state.value.currentSnapshot)

                // 4. Rotation after ERROR must clear stale codecErrorCode on Disconnected (G5-P2-1)
                val badSource = ReceiveOnlyTcpSource(
                    targetHost = "8.8.8.8", // TRUST_REJECTED or simulated codec error before config change
                    targetPort = 9999
                )
                assertEquals(LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY, badSource.sourceKind)
                // Simulate Error(CODEC_ERROR) then config change on variant repo by feeding malformed frame then rotating
                val serverMalformed = armServerAcceptRaw(server, HoslamTestFixtures.loadResourceBytes("bad_checksum.bin"))
                repo.updateTargetHost("192.168.10.22")
                repo.startLiveSession()
                assertTrue(serverMalformed.first.await(2, TimeUnit.SECONDS))
                waitUntil("CODEC_ERROR committed") { repo.state.value.connectionState == LocalMapConnectionState.ERROR }
                logger.clear()
                repo.onConfigurationChanged()
                val disconnectedAfterError = repo.state.value
                assertEquals(LocalMapConnectionState.DISCONNECTED, disconnectedAfterError.connectionState)
                assertEquals(LocalMapTerminalReason.CONFIG_CHANGE_RECONNECT_REQUIRED, disconnectedAfterError.terminalReason)
                assertEquals(LocalCodecErrorCode.NONE, disconnectedAfterError.codecErrorCode)
                assertNull(disconnectedAfterError.codecError)
                assertNull(disconnectedAfterError.streamErrorCode)
                val discLogs = logger.snapshotEntries()
                assertTrue(discLogs.isNotEmpty())
                assertFalse("G5-P2-1: Disconnected log must never retain stale codec= tag: $discLogs", discLogs.last().contains("codec="))
            } finally {
                repo.close()
            }
        }
    }

    private fun armServerAcceptRaw(server: ServerSocket, payload: ByteArray): Pair<CountDownLatch, CountDownLatch> {
        val accepted = CountDownLatch(1)
        val eof = CountDownLatch(1)
        val t = Thread {
            server.accept().use { client ->
                accepted.countDown()
                client.getOutputStream().write(payload)
                client.getOutputStream().flush()
                client.getInputStream().read()
                eof.countDown()
            }
        }
        t.isDaemon = true
        t.start()
        return accepted to eof
    }

    @Test
    fun activityNavigationSystemBackRotationAndBackgroundRequireExplicitConsentAndZeroAutoConnect() {
        val app = ApplicationProvider.getApplicationContext<WeBackApplication>()
            ServerSocket(0, 6, InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))).use { server ->
            val socketOpenCount = AtomicInteger(0)
            val eofLatches = List(4) { CountDownLatch(1) }
            val serverThread = Thread {
                for (i in 0 until 4) {
                    val client = server.accept()
                    val idx = socketOpenCount.getAndIncrement()
                    val t = Thread {
                        client.use { s ->
                            s.getOutputStream().write(buildMapFrame(2, 2, 0x77 + i))
                            s.getOutputStream().flush()
                            s.getInputStream().read()
                            eofLatches[idx].countDown()
                        }
                    }
                    t.isDaemon = true
                    t.start()
                }
            }
            serverThread.isDaemon = true
            serverThread.start()

            val container = OfflineAppContainer(
                context = app,
                localStreamSourceProvider = {
                    ReceiveOnlyTcpSource.VariantStreamSource(
                        syntheticReplayFactory = {
                            com.weback.robot.protocol.local.SyntheticReplayTelemetrySource(
                                fixtureBytesProvider = { HoslamTestFixtures.loadResourceBytes("valid_mixed.bin") },
                                expectedSha256Hex = com.weback.robot.protocol.local.SyntheticReplayTelemetrySource.DEFAULT_VALID_MIXED_SHA256,
                                stepDelayMs = 0L
                            )
                        },
                        ioDispatcher = Dispatchers.IO,
                        socketOpener = { ep, timeoutMs -> openLoopback(ep, timeoutMs, server.localPort) }
                    )
                }
            )
            app.replaceContainerForTesting(container)

            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                composeRule.waitForIdle()
                // Staying on Dashboard: background & recreate keep IDLE with 0 sockets opened
                scenario.moveToState(Lifecycle.State.CREATED)
                scenario.moveToState(Lifecycle.State.RESUMED)
                assertEquals(LocalMapConnectionState.IDLE, container.localMapRepository.state.value.connectionState)
                assertEquals(0, socketOpenCount.get())

                composeRule.onNodeWithTag("btn_open_local_map").performScrollTo().performClick()
                composeRule.waitForIdle()

                composeRule.onNodeWithTag("local_live_security_warning").performScrollTo().assertIsDisplayed()
                composeRule.onNodeWithTag("local_live_isolation_disclosure").performScrollTo().assertIsDisplayed()
                composeRule.onNodeWithTag("btn_live_connect").performScrollTo().assertIsNotEnabled()

                // Invalid host rejected even with checkbox attempt
                composeRule.onNodeWithTag("input_live_target_ip").performScrollTo().performTextReplacement("8.8.8.8")
                composeRule.onNodeWithTag("checkbox_live_confirm").performScrollTo().performClick()
                composeRule.onNodeWithTag("btn_live_connect").performScrollTo().assertIsNotEnabled()

                // Session 1: Valid RFC1918 host -> STREAMING -> system Back closes live socket <= 1000ms
                composeRule.onNodeWithTag("input_live_target_ip").performScrollTo().performTextReplacement("192.168.10.20")
                composeRule.onNodeWithTag("btn_live_connect").performScrollTo().assertIsNotEnabled() // typing unchecks confirmation!
                composeRule.onNodeWithTag("checkbox_live_confirm").performScrollTo().performClick()
                composeRule.onNodeWithTag("btn_live_connect").performScrollTo().assertIsEnabled().performClick()

                waitUntil("live STREAMING reached in UI (session 1)") {
                    container.localMapRepository.state.value.connectionState == LocalMapConnectionState.STREAMING
                }
                composeRule.waitForIdle()
                composeRule.onNodeWithTag("local_map_source_badge").assertTextContains("LOCAL READ-ONLY")
                assertNotNull(container.localMapRepository.state.value.currentSnapshot)

                // G5-P2-2: System Back inside MapScreen MUST stop live LAN & clear snapshot (ScreenExit -> Idle)
                scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
                composeRule.waitForIdle()
                assertTrue("System Back must close live socket <= 1000ms", eofLatches[0].await(1, TimeUnit.SECONDS))
                assertEquals(LocalMapConnectionState.IDLE, container.localMapRepository.state.value.connectionState)
                assertNull(container.localMapRepository.state.value.currentSnapshot)
                composeRule.onNodeWithTag("simulator_badge").assertIsDisplayed()

                // Session 2: Rotation (recreate) clears map, closes socket, requires manual confirmation & reconnect
                composeRule.onNodeWithTag("btn_open_local_map").performScrollTo().performClick()
                composeRule.waitForIdle()
                composeRule.onNodeWithTag("btn_live_connect").performScrollTo().assertIsNotEnabled()
                composeRule.onNodeWithTag("checkbox_live_confirm").performScrollTo().performClick()
                composeRule.onNodeWithTag("btn_live_connect").performScrollTo().assertIsEnabled().performClick()
                waitUntil("live STREAMING reached (session 2)") {
                    container.localMapRepository.state.value.connectionState == LocalMapConnectionState.STREAMING
                }
                scenario.recreate()
                composeRule.waitForIdle()
                assertTrue("Rotation must close live socket <= 1000ms", eofLatches[1].await(1, TimeUnit.SECONDS))
                assertEquals(LocalMapConnectionState.DISCONNECTED, container.localMapRepository.state.value.connectionState)
                assertEquals(
                    LocalMapTerminalReason.CONFIG_CHANGE_RECONNECT_REQUIRED,
                    container.localMapRepository.state.value.terminalReason
                )
                assertNull(container.localMapRepository.state.value.currentSnapshot)
                assertEquals(2, socketOpenCount.get()) // zero auto-reconnect

                // Session 3: Background (ON_STOP) closes socket & clears map; btn_back_to_simulator or manual reconnect required
                composeRule.onNodeWithTag("btn_live_reconnect").performScrollTo().assertIsNotEnabled()
                composeRule.onNodeWithTag("checkbox_live_confirm").performScrollTo().performClick()
                composeRule.onNodeWithTag("btn_live_reconnect").performScrollTo().assertIsEnabled().performClick()
                waitUntil("live STREAMING reached (session 3)") {
                    container.localMapRepository.state.value.connectionState == LocalMapConnectionState.STREAMING
                }
                scenario.moveToState(Lifecycle.State.CREATED)
                assertTrue("Background must close live socket <= 1000ms", eofLatches[2].await(1, TimeUnit.SECONDS))
                assertEquals(LocalMapConnectionState.DISCONNECTED, container.localMapRepository.state.value.connectionState)
                assertEquals(LocalMapTerminalReason.BACKGROUNDED, container.localMapRepository.state.value.terminalReason)
                assertNull(container.localMapRepository.state.value.currentSnapshot)
                scenario.moveToState(Lifecycle.State.RESUMED)
                composeRule.waitForIdle()
                assertEquals(3, socketOpenCount.get()) // zero auto-reconnect on resume

                // Session 4: Explicit Back-to-Simulator button stops live LAN <= 1000ms and clears snapshot (G5-P2-2)
                composeRule.onNodeWithTag("checkbox_live_confirm").performScrollTo().performClick()
                composeRule.onNodeWithTag("btn_live_reconnect").performScrollTo().assertIsEnabled().performClick()
                waitUntil("live STREAMING reached (session 4)") {
                    container.localMapRepository.state.value.connectionState == LocalMapConnectionState.STREAMING
                }
                composeRule.onNodeWithTag("btn_back_to_simulator").performClick()
                composeRule.waitForIdle()
                assertTrue("btn_back_to_simulator must close live socket <= 1000ms", eofLatches[3].await(1, TimeUnit.SECONDS))
                assertEquals(LocalMapConnectionState.IDLE, container.localMapRepository.state.value.connectionState)
                assertNull(container.localMapRepository.state.value.currentSnapshot)
                composeRule.onNodeWithTag("simulator_badge").assertIsDisplayed()

                composeRule.onNodeWithTag("btn_open_local_map").performScrollTo().performClick()
                composeRule.waitForIdle()

                // Explicit synthetic replay still works in local variant without opening a socket
                composeRule.onNodeWithTag("btn_replay_play").performScrollTo().performClick()
                waitUntil("explicit synthetic replay completes in local variant") {
                    container.localMapRepository.state.value.sourceKind == LocalTelemetrySourceKind.SYNTHETIC_REPLAY &&
                        container.localMapRepository.state.value.connectionState == LocalMapConnectionState.DISCONNECTED &&
                        container.localMapRepository.state.value.mapCount == 4L
                }
                assertEquals(4, socketOpenCount.get())
            }
            serverThread.join(2_000)
        }
    }

    @Test
    fun supersededGenerationCallbacksAreDroppedWithoutMutatingNewerSession() = runBlocking {
        val gen1Source = object : com.weback.robot.protocol.local.LocalTelemetryStreamSource {
            override val sourceKind = LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY
            val flow1 = kotlinx.coroutines.flow.MutableSharedFlow<LocalTelemetryEvent>(extraBufferCapacity = 16)
            var currentFlow = flow1
            override fun openStream() = currentFlow
            override fun close() = Unit
        }
        val repo = LocalMapRepository(gen1Source, clock = MonotonicClock { 1_000L })
        try {
            repo.startSession()
            val firstGen = repo.state.value.sessionGeneration
            val flow2 = kotlinx.coroutines.flow.MutableSharedFlow<LocalTelemetryEvent>(extraBufferCapacity = 16)
            gen1Source.currentFlow = flow2
            repo.startSession()
            val secondGen = repo.state.value.sessionGeneration
            assertTrue(secondGen > firstGen)

            // Late emission into gen 1 flow must be completely ignored
            gen1Source.flow1.emit(LocalTelemetryEvent.Connected(peerVerified = true))
            gen1Source.flow1.emit(LocalTelemetryEvent.StreamFailure(com.weback.robot.protocol.local.LocalStreamFailureCode.IO_FAILURE))
            kotlinx.coroutines.delay(50)
            assertEquals(LocalMapConnectionState.CONNECTING, repo.state.value.connectionState)
            assertEquals(secondGen, repo.state.value.sessionGeneration)

            flow2.emit(LocalTelemetryEvent.Connected(peerVerified = true))
            kotlinx.coroutines.delay(50)
            assertEquals(LocalMapConnectionState.WAITING_FOR_MAP, repo.state.value.connectionState)
        } finally {
            repo.close()
        }
    }

    @Test
    fun connectingTeardownWithin1000msConsentResetsOnIdleOrDisconnectedTransitionsAndReplayPlayDisabledWhilePlaying() = runBlocking {
        val connectEntered = CountDownLatch(1)
        val closeCalled = CountDownLatch(1)
        val blockingConnectSocket = object : Socket() {
            @Volatile
            private var closedFlag = false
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
        val variantSource = ReceiveOnlyTcpSource.VariantStreamSource(
            initialHost = "192.168.10.20",
            ioDispatcher = Dispatchers.IO,
            unconnectedSocketFactory = { blockingConnectSocket }
        )
        val repo = LocalMapRepository(variantSource, clock = MonotonicClock { 1_000L })
        try {
            repo.startLiveSession()
            assertEquals(LocalMapConnectionState.CONNECTING, repo.state.value.connectionState)
            assertTrue("Socket connect must start", connectEntered.await(2, TimeUnit.SECONDS))
            val t0 = System.nanoTime()
            repo.stopSession()
            assertTrue("Close must interrupt CONNECTING <= 1000ms", closeCalled.await(1, TimeUnit.SECONDS))
            val elapsedMs = (System.nanoTime() - t0) / 1_000_000L
            assertTrue("CONNECTING teardown took ${elapsedMs}ms (>1000ms)", elapsedMs <= 1_000L)
            assertEquals(LocalMapConnectionState.IDLE, repo.state.value.connectionState)
            assertTrue(blockingConnectSocket.isClosed)
        } finally {
            repo.close()
        }

        // UI checks: P2-1 (consent reset on IDLE recreate, DISCONNECTED->DISCONNECTED, & P2-2 replay button + clean reconnect log)
        val app = ApplicationProvider.getApplicationContext<WeBackApplication>()
        ServerSocket(0, 4, InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))).use { server ->
            val thread = Thread {
                // Connection 1: sends valid map + immediate clean EOF -> DISCONNECTED(REMOTE_EOF)
                server.accept().use { s ->
                    s.getOutputStream().write(buildMapFrame(2, 2, 0x55))
                    s.getOutputStream().flush()
                    s.shutdownOutput()
                }
                // Connection 2: manual reconnect -> waits until stopped
                server.accept().use { s ->
                    s.getOutputStream().write(buildMapFrame(2, 2, 0x66))
                    s.getOutputStream().flush()
                    s.getInputStream().read()
                }
            }
            thread.isDaemon = true
            thread.start()

            val logger = LocalDiagnosticLogger()
            val container = OfflineAppContainer(
                context = app,
                localDiagnosticLoggerOverride = logger,
                localStreamSourceProvider = {
                    ReceiveOnlyTcpSource.VariantStreamSource(
                        syntheticReplayFactory = {
                            com.weback.robot.protocol.local.SyntheticReplayTelemetrySource(
                                fixtureBytesProvider = { HoslamTestFixtures.loadResourceBytes("valid_mixed.bin") },
                                expectedSha256Hex = com.weback.robot.protocol.local.SyntheticReplayTelemetrySource.DEFAULT_VALID_MIXED_SHA256,
                                chunkSizeBytes = 20,
                                stepDelayMs = 150L
                            )
                        },
                        ioDispatcher = Dispatchers.IO,
                        socketOpener = { ep, timeoutMs -> openLoopback(ep, timeoutMs, server.localPort) }
                    )
                }
            )
            app.replaceContainerForTesting(container)

            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                composeRule.waitForIdle()
                composeRule.onNodeWithTag("btn_open_local_map").performScrollTo().performClick()
                composeRule.waitForIdle()

                // P2-1a: Checking consent while IDLE on MapScreen, then rotating MUST clear checkbox
                composeRule.onNodeWithTag("input_live_target_ip").performScrollTo().performTextReplacement("192.168.10.20")
                composeRule.onNodeWithTag("checkbox_live_confirm").performScrollTo().performClick()
                composeRule.onNodeWithTag("btn_live_connect").performScrollTo().assertIsEnabled()
                scenario.recreate()
                composeRule.waitForIdle()
                composeRule.onNodeWithTag("btn_live_connect").performScrollTo().assertIsNotEnabled()

                // Connect -> REMOTE_EOF (DISCONNECTED)
                composeRule.onNodeWithTag("checkbox_live_confirm").performScrollTo().performClick()
                composeRule.onNodeWithTag("btn_live_connect").performScrollTo().assertIsEnabled().performClick()
                waitUntil("REMOTE_EOF reached") {
                    container.localMapRepository.state.value.connectionState == LocalMapConnectionState.DISCONNECTED &&
                        container.localMapRepository.state.value.terminalReason == LocalMapTerminalReason.REMOTE_EOF
                }
                composeRule.waitForIdle()

                // P2-1b: Checking consent in DISCONNECTED(REMOTE_EOF) then recreating -> DISCONNECTED(CONFIG_CHANGE...) resets checkbox!
                composeRule.onNodeWithTag("checkbox_live_confirm").performScrollTo().performClick()
                composeRule.onNodeWithTag("btn_live_reconnect").performScrollTo().assertIsEnabled()
                scenario.recreate()
                composeRule.waitForIdle()
                composeRule.onNodeWithTag("btn_live_reconnect").performScrollTo().assertIsNotEnabled()

                // P2-2a: Reconnecting directly from DISCONNECTED must NOT log spurious SESSION_STOPPED
                logger.clear()
                composeRule.onNodeWithTag("checkbox_live_confirm").performScrollTo().performClick()
                composeRule.onNodeWithTag("btn_live_reconnect").performScrollTo().assertIsEnabled().performClick()
                waitUntil("STREAMING after reconnect") {
                    container.localMapRepository.state.value.connectionState == LocalMapConnectionState.STREAMING
                }
                val reconnectEntries = logger.snapshotEntries()
                assertFalse("P2-2: Reconnect must not emit spurious SESSION_STOPPED: $reconnectEntries", reconnectEntries.any { it.contains("cat=SESSION_STOPPED") })

                // P2-2b: Switch explicitly to synthetic replay and assert btn_replay_play is DISABLED while PLAYING
                composeRule.onNodeWithTag("btn_live_stop").assertIsDisplayed().assertIsEnabled().performClick()
                composeRule.onNodeWithTag("btn_replay_play").performScrollTo().assertIsEnabled().performClick()
                waitUntil("Synthetic replay actively STREAMING") {
                    container.localMapRepository.state.value.sourceKind == LocalTelemetrySourceKind.SYNTHETIC_REPLAY &&
                        container.localMapRepository.state.value.replayState == SyntheticReplayPlaybackState.PLAYING &&
                        container.localMapRepository.state.value.connectionState == LocalMapConnectionState.STREAMING
                }
                composeRule.waitForIdle()
                composeRule.onNodeWithTag("btn_replay_play").performScrollTo().assertIsNotEnabled()
            }
            thread.join(2_000)
        }
    }

    private fun waitUntil(label: String, timeoutMs: Long = 3_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!predicate()) {
            if (System.currentTimeMillis() >= deadline) {
                throw AssertionError("Timed out after ${timeoutMs}ms waiting for: $label")
            }
            Thread.sleep(10)
        }
    }
}
