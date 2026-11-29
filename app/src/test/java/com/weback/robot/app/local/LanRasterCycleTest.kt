package com.weback.robot.app.local

import com.weback.robot.core.MonotonicClock
import com.weback.robot.protocol.local.LocalTelemetryEvent
import com.weback.robot.protocol.local.LocalTelemetrySourceKind
import com.weback.robot.protocol.local.LocalTelemetryStreamSource
import com.weback.robot.protocol.local.codec.HoslamTestFixtures
import com.weback.robot.testutils.TestDispatcherProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LanRasterCycleTest {
    @Test fun sixtyFourSplitMapsKeepTheLastVerifiedRasterOnTruncatedEof() = runTest {
        val events = MutableSharedFlow<LocalTelemetryEvent>(extraBufferCapacity = 2)
        val source = object : LocalTelemetryStreamSource {
            override val sourceKind = LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY
            override fun openStream() = events
            override fun close() = Unit
        }
        val repo = LocalMapRepository(streamSource = source,
            dispatcherProvider = TestDispatcherProvider(StandardTestDispatcher(testScheduler)),
            clock = MonotonicClock { 1000L })
        try {
            repo.startSession()
            runCurrent()
            events.emit(LocalTelemetryEvent.Connected())
            runCurrent()
            repeat(64) { cycle ->
                val pixels = ByteArray(308 * 325) { i -> ((i / 308) * 3 + (i % 308) + cycle).toByte() }
                val frame = HoslamTestFixtures.buildMapFrameBytes(308, 325, pixels)
                val split = frame.size - 1
                events.emit(LocalTelemetryEvent.BytesChunk(frame.copyOfRange(0, split)))
                runCurrent()
                assertEquals(cycle.toLong(), repo.state.value.mapCount)
                events.emit(LocalTelemetryEvent.BytesChunk(frame.copyOfRange(split, frame.size)))
                runCurrent()
                val state = repo.state.value
                val snapshot = requireNotNull(state.currentSnapshot)
                assertEquals(cycle + 1L, state.mapCount)
                assertEquals(308, snapshot.width)
                assertEquals(325, snapshot.height)
                assertEquals(HoslamTestFixtures.sha256Hex(pixels), snapshot.rasterSha256)
                assertArrayEquals(pixels, snapshot.copyPixels())
                assertTrue(state.isLive)
            }
            val complete = repo.state.value.currentSnapshot
            events.emit(LocalTelemetryEvent.BytesChunk(HoslamTestFixtures.MAGIC_MAP))
            events.emit(LocalTelemetryEvent.EndOfStream)
            runCurrent()
            val end = repo.state.value
            assertEquals(LocalMapConnectionState.ERROR, end.connectionState)
            assertEquals(LocalMapTerminalReason.CODEC_ERROR, end.terminalReason)
            assertEquals(LocalCodecErrorCode.TRUNCATED_FRAME, end.codecErrorCode)
            assertEquals(64L, end.mapCount)
            assertSame(complete, end.currentSnapshot)
            assertTrue(end.isStale)
            assertFalse(end.isLive)
        } finally {
            repo.close()
        }
    }
}
