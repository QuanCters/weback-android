package com.weback.robot.app.local

import com.weback.robot.core.MonotonicClock
import com.weback.robot.domain.map.LocalCodecError
import com.weback.robot.protocol.local.LocalStreamFailureCode
import com.weback.robot.protocol.local.LocalTelemetryEvent
import com.weback.robot.protocol.local.LocalTelemetrySourceKind
import com.weback.robot.protocol.local.LocalTelemetryStreamSource
import com.weback.robot.protocol.local.codec.HoslamTestFixtures
import com.weback.robot.testutils.TestDispatcherProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LocalLanReconnectTest {
    @Test
    fun cleanEofAfterMapRequiresManualReconnect() = verifyReconnect(
        terminal = LocalTelemetryEvent.EndOfStream,
        connection = LocalMapConnectionState.DISCONNECTED,
        reason = LocalMapTerminalReason.REMOTE_EOF
    )

    @Test
    fun invalidChecksumRequiresManualReconnect() = verifyReconnect(
        terminal = LocalTelemetryEvent.BytesChunk(HoslamTestFixtures.loadResourceBytes("bad_checksum.bin")),
        connection = LocalMapConnectionState.ERROR,
        reason = LocalMapTerminalReason.CODEC_ERROR,
        codecCode = LocalCodecErrorCode.INVALID_CHECKSUM,
        codecError = LocalCodecError.InvalidChecksum(220L)
    )

    @Test
    fun truncatedFrameAtEofRequiresManualReconnect() = verifyReconnect(
        partialFrame = HoslamTestFixtures.loadResourceBytes("truncated.bin"),
        terminal = LocalTelemetryEvent.EndOfStream,
        connection = LocalMapConnectionState.ERROR,
        reason = LocalMapTerminalReason.CODEC_ERROR,
        codecCode = LocalCodecErrorCode.TRUNCATED_FRAME,
        codecError = LocalCodecError.TruncatedFrame(220L, 43)
    )

    @Test
    fun ioFailureRequiresManualReconnect() = verifyReconnect(
        terminal = LocalTelemetryEvent.StreamFailure(LocalStreamFailureCode.IO_FAILURE),
        connection = LocalMapConnectionState.ERROR,
        reason = LocalMapTerminalReason.STREAM_IO_ERROR,
        streamError = LocalStreamFailureCode.IO_FAILURE
    )

    private fun verifyReconnect(
        terminal: LocalTelemetryEvent,
        connection: LocalMapConnectionState,
        reason: LocalMapTerminalReason,
        codecCode: LocalCodecErrorCode = LocalCodecErrorCode.NONE,
        codecError: LocalCodecError? = null,
        streamError: LocalStreamFailureCode? = null,
        partialFrame: ByteArray? = null
    ) = runTest {
        val source = CapturingLanSource()
        val dispatchers = TestDispatcherProvider(StandardTestDispatcher(testScheduler))
        LocalMapRepository(source, dispatchers, MonotonicClock { testScheduler.currentTime }).use { repo ->
            repo.startLiveSession()
            runCurrent()
            val old = source.collectors.single()
            old.emit(LocalTelemetryEvent.Connected())
            old.emit(LocalTelemetryEvent.BytesChunk(HoslamTestFixtures.loadResourceBytes("valid_mixed.bin")))
            val streaming = repo.state.value
            assertTrue(streaming.isLive)
            assertEquals(4L, streaming.mapCount)
            assertEquals(1L, streaming.auxCount)
            assertEquals(1L, streaming.trajectoryCount)
            assertArrayEquals(byteArrayOf(-1), streaming.currentSnapshot?.copyPixels())
            if (partialFrame != null) {
                old.emit(LocalTelemetryEvent.BytesChunk(partialFrame))
                assertEquals(LocalMapConnectionState.STREAMING, repo.state.value.connectionState)
            }
            old.emit(terminal)
            runCurrent()
            val ended = repo.state.value
            assertEquals(connection, ended.connectionState)
            assertEquals(reason, ended.terminalReason)
            assertEquals(codecCode, ended.codecErrorCode)
            assertEquals(codecError, ended.codecError)
            assertEquals(streamError, ended.streamErrorCode)
            assertEquals(streaming.sessionGeneration, ended.sessionGeneration)
            assertEquals(streaming.currentSnapshot, ended.currentSnapshot)
            assertEquals(4L, ended.mapCount)
            assertTrue(ended.isStale)
            assertFalse(ended.isLive)
            assertEquals(1, source.closes)

            advanceTimeBy(180_001L)
            runCurrent()
            repo.refreshClock()
            assertEquals(ended, repo.state.value)
            assertEquals(1, source.opens)
            assertEquals(1, source.closes)

            repo.startLiveSession()
            runCurrent()
            assertEquals(2, source.opens)
            assertEquals(2, source.collectors.size)
            val reconnecting = repo.state.value
            assertTrue(reconnecting.sessionGeneration > ended.sessionGeneration)
            assertEquals(LocalMapConnectionState.CONNECTING, reconnecting.connectionState)
            assertEquals(LocalMapTerminalReason.NONE, reconnecting.terminalReason)
            assertEquals(LocalCodecErrorCode.NONE, reconnecting.codecErrorCode)
            assertNull(reconnecting.codecError)
            assertNull(reconnecting.streamErrorCode)
            assertNull(reconnecting.currentSnapshot)
            assertEquals(0L, reconnecting.mapCount)
            assertEquals(0L, reconnecting.auxCount)
            assertEquals(0L, reconnecting.trajectoryCount)

            val current = source.collectors.last()
            current.emit(LocalTelemetryEvent.Connected())
            assertEquals(LocalMapConnectionState.WAITING_FOR_MAP, repo.state.value.connectionState)
            val pixels = byteArrayOf(5, 9, 12, 16)
            current.emit(LocalTelemetryEvent.BytesChunk(HoslamTestFixtures.buildMapFrameBytes(2, 2, pixels)))
            val reconnected = repo.state.value
            assertTrue(reconnected.isLive)
            assertEquals(reconnecting.sessionGeneration, reconnected.sessionGeneration)
            assertEquals(1L, reconnected.mapCount)
            assertArrayEquals(pixels, reconnected.currentSnapshot?.copyPixels())

            val update = LocalTelemetryEvent.BytesChunk(HoslamTestFixtures.buildMapFrameBytes(1, 1, byteArrayOf(42)))
            val lateEvents = listOf(
                update,
                LocalTelemetryEvent.EndOfStream,
                LocalTelemetryEvent.StreamFailure(LocalStreamFailureCode.IO_FAILURE)
            )
            for (late in lateEvents) {
                old.emit(late)
                runCurrent()
                assertEquals("Superseded callback: $late", reconnected, repo.state.value)
                assertArrayEquals(pixels, repo.state.value.currentSnapshot?.copyPixels())
                assertEquals(2, source.opens)
                assertEquals(1, source.closes)
            }
            current.emit(update)
            val updated = repo.state.value
            assertTrue(updated.isLive)
            assertEquals(reconnected.sessionGeneration, updated.sessionGeneration)
            assertEquals(2L, updated.mapCount)
            assertArrayEquals(byteArrayOf(42), updated.currentSnapshot?.copyPixels())
        }
    }

    private class CapturingLanSource : LocalTelemetryStreamSource {
        override val sourceKind = LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY
        val collectors = mutableListOf<FlowCollector<LocalTelemetryEvent>>()
        var opens = 0
        var closes = 0

        override fun openStream(): Flow<LocalTelemetryEvent> {
            opens++
            return object : Flow<LocalTelemetryEvent> {
                override suspend fun collect(collector: FlowCollector<LocalTelemetryEvent>) {
                    collectors.add(collector)
                    awaitCancellation()
                }
            }
        }

        override fun close() {
            closes++
        }
    }
}
