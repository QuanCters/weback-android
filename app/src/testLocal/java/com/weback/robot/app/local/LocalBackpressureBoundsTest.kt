package com.weback.robot.app.local

import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.core.DefaultDispatcherProvider
import com.weback.robot.core.MonotonicClock
import com.weback.robot.domain.map.RasterSnapshot
import com.weback.robot.protocol.local.ReceiveOnlyTcpSource
import com.weback.robot.protocol.local.codec.HoslamTestFixtures
import com.weback.robot.ui.map.MapCanvas
import com.weback.robot.ui.theme.WeBackTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

@RunWith(AndroidJUnit4::class)
class LocalBackpressureBoundsTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun streamsBurstIncludingMaxCap1024x1024FramesWithSlowCollectorZeroMainThreadIoAndBoundedState() = runBlocking {
        val mainThread = Looper.getMainLooper().thread
        val socketOpenedOnMainThread = AtomicBoolean(false)
        val socketThreadName = AtomicReference<String>("")

        val maxCapWidth = 1024
        val maxCapHeight = 1024
        val frame1Pixels = ByteArray(maxCapWidth * maxCapHeight) { ((it * 13) and 0xFF).toByte() }
        val frame2Pixels = ByteArray(maxCapWidth * maxCapHeight) { (((it * 29) + 7) and 0xFF).toByte() }
        val maxCapFrame1 = HoslamTestFixtures.buildMapFrameBytes(1024L, 1024L, frame1Pixels)
        val maxCapFrame2 = HoslamTestFixtures.buildMapFrameBytes(1024L, 1024L, frame2Pixels)
        val expectedFinalSha = HoslamTestFixtures.sha256Hex(frame2Pixels)

        val smallFrames = (0 until 18).map { idx ->
            HoslamTestFixtures.buildMapFrameBytes(4L, 4L, ByteArray(16) { (idx + it).toByte() })
        }

        // Negative control proving a non-conflating stream would fail the strict < 20 conflation oracle
        val nonConflatingFlow = MutableSharedFlow<Long>(extraBufferCapacity = 32)
        val nonConflatingObserved = mutableListOf<Long>()
        val negFirst = CompletableDeferred<Unit>()
        val negRelease = CompletableDeferred<Unit>()
        val negFinal = CompletableDeferred<Unit>()
        val negCollector = launch(DefaultDispatcherProvider().default) {
            nonConflatingFlow.collect { gen ->
                nonConflatingObserved.add(gen)
                if (gen == 1L && !negFirst.isCompleted) {
                    negFirst.complete(Unit)
                    negRelease.await()
                }
                if (gen == 20L && !negFinal.isCompleted) {
                    negFinal.complete(Unit)
                }
            }
        }
        withTimeout(3_000L) {
            while (nonConflatingFlow.subscriptionCount.value < 1) {
                delay(5)
            }
            assertTrue(nonConflatingFlow.tryEmit(1L))
            negFirst.await()
            for (g in 2L..20L) {
                assertTrue(nonConflatingFlow.tryEmit(g))
            }
            negRelease.complete(Unit)
            negFinal.await()
        }
        negCollector.cancel()
        assertEquals(20, nonConflatingObserved.size)
        assertFalse(
            "Old weak predicate (<= 20L) could not distinguish non-conflating delivery; strict < 20 rejects it",
            nonConflatingObserved.size < 20
        )

        ServerSocket(0, 2, InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))).use { server ->
            val releaseBurst = CompletableDeferred<Unit>()
            val serverThread = Thread {
                server.accept().use { client ->
                    val out = client.getOutputStream()
                    // Send frame 1 first so the slow collector deterministically blocks on gen 1 before burst.
                    out.write(smallFrames[0])
                    out.flush()
                    kotlinx.coroutines.runBlocking { releaseBurst.await() }
                    smallFrames.slice(1 until 10).forEach { out.write(it) }
                    out.write(maxCapFrame1)
                    smallFrames.drop(10).forEach { out.write(it) }
                    out.write(maxCapFrame2)
                    out.flush()
                    client.shutdownOutput()
                }
            }
            serverThread.isDaemon = true
            serverThread.start()

            val tcpSource = ReceiveOnlyTcpSource(
                targetHost = "192.168.10.20",
                targetPort = 9999,
                ioDispatcher = DefaultDispatcherProvider().io,
                socketOpener = { endpoint, timeoutMs ->
                    if (Thread.currentThread() === mainThread) {
                        socketOpenedOnMainThread.set(true)
                    }
                    socketThreadName.set(Thread.currentThread().name)
                    val real = Socket(Proxy.NO_PROXY)
                    real.connect(InetSocketAddress(InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)), server.localPort), timeoutMs)
                    val cls = Class.forName("com.weback.robot.protocol.local.LoopbackTestSocket")
                    cls.getDeclaredConstructor(Socket::class.java, java.net.SocketAddress::class.java)
                        .newInstance(real, endpoint.toSocketAddress()) as Socket
                }
            )
            val logger = LocalDiagnosticLogger()
            val repo = LocalMapRepository(
                streamSource = tcpSource,
                clock = MonotonicClock { System.nanoTime() / 1_000_000L },
                diagnosticLogger = logger
            )
            val observedGenerations = mutableListOf<Long>()
            val firstGenObserved = CompletableDeferred<Unit>()
            val releaseBlockedCollector = CompletableDeferred<Unit>()
            val finalGenObservedByCollector = CompletableDeferred<Unit>()
            val collectorJob = launch(DefaultDispatcherProvider().default) {
                repo.state.collect { state ->
                    val snap = state.currentSnapshot
                    if (snap != null) {
                        synchronized(observedGenerations) {
                            if (observedGenerations.lastOrNull() != snap.frameGeneration) {
                                observedGenerations.add(snap.frameGeneration)
                            }
                        }
                        if (!firstGenObserved.isCompleted) {
                            firstGenObserved.complete(Unit)
                            releaseBlockedCollector.await()
                        } else if (snap.frameGeneration == 20L &&
                            state.connectionState == LocalMapConnectionState.DISCONNECTED &&
                            !finalGenObservedByCollector.isCompleted
                        ) {
                            finalGenObservedByCollector.complete(Unit)
                        }
                    }
                }
            }
            try {
                repo.startSession()
                // Wait deterministically until collector receives generation 1 and is blocked.
                withTimeout(5_000L) { firstGenObserved.await() }
                assertEquals(listOf(1L), synchronized(observedGenerations) { observedGenerations.toList() })

                // Unleash frames 2..20 while collector remains deterministically blocked at generation 1.
                releaseBurst.complete(Unit)
                val deadline = System.currentTimeMillis() + 8_000L
                while (repo.state.value.connectionState != LocalMapConnectionState.DISCONNECTED &&
                    System.currentTimeMillis() < deadline
                ) {
                    delay(10)
                }
                val stateBeforeRelease = repo.state.value
                assertEquals(LocalMapConnectionState.DISCONNECTED, stateBeforeRelease.connectionState)
                assertEquals(LocalMapTerminalReason.REMOTE_EOF, stateBeforeRelease.terminalReason)
                assertEquals(20L, stateBeforeRelease.mapCount)
                assertEquals(20L, stateBeforeRelease.frameGeneration)
                assertEquals(
                    "Collector must still be blocked at gen 1 after full burst completed",
                    listOf(1L),
                    synchronized(observedGenerations) { observedGenerations.toList() }
                )

                // Release slow collector and await deterministic delivery of final latest generation 20L.
                releaseBlockedCollector.complete(Unit)
                withTimeout(5_000L) { finalGenObservedByCollector.await() }

                val finalObserved = synchronized(observedGenerations) { observedGenerations.toList() }
                assertTrue("First observed generation must be 1L", finalObserved.first() == 1L)
                assertEquals("Conflated collector must end at latest generation 20L", 20L, finalObserved.last())
                assertTrue(
                    "StateFlow backpressure must conflate intermediate burst frames (< 20 delivered, got ${finalObserved.size}: $finalObserved)",
                    finalObserved.size < 20
                )

                val finalState = repo.state.value
                assertNotNull(finalState.currentSnapshot)
                assertEquals(1024, finalState.currentSnapshot!!.width)
                assertEquals(1024, finalState.currentSnapshot!!.height)
                assertEquals(expectedFinalSha, finalState.currentSnapshot!!.rasterSha256)
                assertFalse("Socket I/O must never run on Android Main thread", socketOpenedOnMainThread.get())
                assertTrue("Ring buffer stays strictly bounded <= 200", logger.snapshotEntries().size <= 200)
            } finally {
                releaseBurst.complete(Unit)
                releaseBlockedCollector.complete(Unit)
                collectorJob.cancel()
                repo.close()
            }
            serverThread.join(2_000)
        }
    }

    @Test
    fun boundedRingBufferAndGenerationBitmapCachingAcrossRepeatedReconnectCycles() = runBlocking {
        val logger = LocalDiagnosticLogger()
        val sampleMap = HoslamTestFixtures.buildMapFrameBytes(4L, 4L, ByteArray(16) { 0x42 })
        ServerSocket(0, 16, InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))).use { server ->
            val serverThread = Thread {
                repeat(12) {
                    server.accept().use { client ->
                        repeat(25) {
                            client.getOutputStream().write(sampleMap)
                        }
                        client.getOutputStream().flush()
                        client.shutdownOutput()
                    }
                }
            }
            serverThread.isDaemon = true
            serverThread.start()

            val tcpSource = ReceiveOnlyTcpSource(
                targetHost = "10.0.0.42",
                targetPort = 9999,
                ioDispatcher = DefaultDispatcherProvider().io,
                socketOpener = { endpoint, timeoutMs ->
                    val real = Socket(Proxy.NO_PROXY)
                    real.connect(InetSocketAddress(InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)), server.localPort), timeoutMs)
                    val cls = Class.forName("com.weback.robot.protocol.local.LoopbackTestSocket")
                    cls.getDeclaredConstructor(Socket::class.java, java.net.SocketAddress::class.java)
                        .newInstance(real, endpoint.toSocketAddress()) as Socket
                }
            )
            val repo = LocalMapRepository(
                streamSource = tcpSource,
                clock = MonotonicClock { System.nanoTime() / 1_000_000L },
                diagnosticLogger = logger
            )
            try {
                repeat(12) { cycle ->
                    repo.startSession()
                    val deadline = System.currentTimeMillis() + 3_000L
                    while (repo.state.value.connectionState != LocalMapConnectionState.DISCONNECTED &&
                        System.currentTimeMillis() < deadline
                    ) {
                        delay(10)
                    }
                    assertEquals("Cycle $cycle must complete EOF", LocalMapConnectionState.DISCONNECTED, repo.state.value.connectionState)
                    assertTrue(logger.snapshotEntries().size <= LocalDiagnosticLogger.MAX_ENTRIES)
                }
                assertEquals(LocalDiagnosticLogger.MAX_ENTRIES, logger.snapshotEntries().size)
                repo.stopSession()
                assertEquals(LocalMapConnectionState.IDLE, repo.state.value.connectionState)
                assertEquals(null, repo.state.value.currentSnapshot)
            } finally {
                repo.close()
            }
            serverThread.join(3_000)
        }

        // Verify MapCanvas caches at most 1 ImageBitmap keyed strictly by frameGeneration across recompositions
        val createdGenerations = mutableListOf<Long>()
        val snap1 = RasterSnapshot(
            width = 4,
            height = 4,
            pixels = ByteArray(16) { 0x11 },
            frameGeneration = 10L
        )
        val snap2 = RasterSnapshot(
            width = 4,
            height = 4,
            pixels = ByteArray(16) { 0x22 },
            frameGeneration = 11L
        )
        var currentSnap by mutableStateOf<RasterSnapshot?>(snap1)
        var recompositionTick by mutableIntStateOf(0)
        composeRule.setContent {
            WeBackTheme(dynamicColor = false) {
                @Suppress("UNUSED_VARIABLE")
                val tick = recompositionTick
                MapCanvas(
                    snapshot = currentSnap,
                    onBitmapCreatedForGeneration = { gen -> createdGenerations.add(gen) }
                )
            }
        }
        composeRule.waitForIdle()
        assertEquals(listOf(10L), createdGenerations)

        // Trigger unrelated recomposition with identical frameGeneration: must reuse cached bitmap
        composeRule.runOnUiThread { recompositionTick = 1 }
        composeRule.waitForIdle()
        assertEquals(listOf(10L), createdGenerations)

        // Advance frameGeneration: creates exactly 1 bitmap for new generation
        composeRule.runOnUiThread { currentSnap = snap2 }
        composeRule.waitForIdle()
        assertEquals(listOf(10L, 11L), createdGenerations)
    }
}
