package com.weback.robot.app.local

import com.weback.robot.core.MonotonicClock
import com.weback.robot.domain.map.HoslamFrameKind
import com.weback.robot.domain.map.LocalCodecError
import com.weback.robot.protocol.local.LocalStreamFailureCode
import com.weback.robot.protocol.local.LocalTelemetryEvent
import com.weback.robot.protocol.local.LocalTelemetrySourceKind
import com.weback.robot.protocol.local.LocalTelemetryStreamSource
import com.weback.robot.protocol.local.codec.HoslamTestFixtures
import com.weback.robot.testutils.TestDispatcherProvider
import com.weback.robot.ui.map.MapViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LocalTimeoutAndEofTest {

    private class MutableClock(var nowMs: Long = 1_000L) : MonotonicClock {
        override fun elapsedMs(): Long = nowMs
    }

    private class ControlledLiveSource : LocalTelemetryStreamSource {
        override val sourceKind: LocalTelemetrySourceKind = LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY
        val stream = MutableSharedFlow<LocalTelemetryEvent>(extraBufferCapacity = 64)
        var closeCount: Int = 0
            private set

        override fun openStream(): Flow<LocalTelemetryEvent> = stream

        override fun close() {
            closeCount++
        }
    }

    private fun buildMapFrame(width: Int = 2, height: Int = 2, fill: Int = 0x55): ByteArray {
        val pixels = ByteArray(width * height) { fill.toByte() }
        return HoslamTestFixtures.buildMapFrameBytes(width.toLong(), height.toLong(), pixels)
    }

    private fun buildAuxFrame(): ByteArray =
        HoslamTestFixtures.buildValidFrame(HoslamFrameKind.AUX, ByteArray(4) { 0x11 })

    private fun buildTrajFrame(): ByteArray =
        HoslamTestFixtures.buildValidFrame(HoslamFrameKind.TRAJECTORY, ByteArray(8) { 0x22 })

    @Test
    fun connectTimeout5sAndUntrustedPeerAndFirstMap30sTimeoutEnforcedWithNonResetByAuxOrTraj() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val dispatchers = TestDispatcherProvider(dispatcher)
        val clock = MutableClock(1_000L)

        // 1. Connect timeout at 5_000 ms
        val connectTimeoutSource = ControlledLiveSource()
        val connectRepo = LocalMapRepository(connectTimeoutSource, dispatchers, clock)
        try {
            connectRepo.startSession()
            runCurrent()
            assertEquals(LocalMapConnectionState.CONNECTING, connectRepo.state.value.connectionState)

            clock.nowMs = 5_999L
            advanceTimeBy(4_999L)
            runCurrent()
            assertEquals(LocalMapConnectionState.CONNECTING, connectRepo.state.value.connectionState)
            assertEquals(0, connectTimeoutSource.closeCount)

            clock.nowMs = 6_000L
            advanceTimeBy(1L)
            runCurrent()
            assertEquals(LocalMapConnectionState.ERROR, connectRepo.state.value.connectionState)
            assertEquals(LocalMapTerminalReason.CONNECT_TIMEOUT, connectRepo.state.value.terminalReason)
            assertEquals(LocalStreamFailureCode.CONNECT_TIMEOUT, connectRepo.state.value.streamErrorCode)
            assertNull(connectRepo.state.value.currentSnapshot)
            assertEquals(1, connectTimeoutSource.closeCount)
        } finally {
            connectRepo.close()
        }

        // 2. Peer verification failure fails closed immediately
        val unverifiedSource = ControlledLiveSource()
        val unverifiedRepo = LocalMapRepository(unverifiedSource, dispatchers, MutableClock(1_000L))
        try {
            unverifiedRepo.startSession()
            runCurrent()
            unverifiedSource.stream.emit(LocalTelemetryEvent.Connected(peerVerified = false))
            runCurrent()
            assertEquals(LocalMapConnectionState.ERROR, unverifiedRepo.state.value.connectionState)
            assertEquals(LocalMapTerminalReason.TRUST_REJECTED, unverifiedRepo.state.value.terminalReason)
            assertNull(unverifiedRepo.state.value.currentSnapshot)
            assertEquals(1, unverifiedSource.closeCount)
        } finally {
            unverifiedRepo.close()
        }

        // 3. First map timeout at 30_000 ms even when AUX and TRAJ keep arriving
        val firstMapClock = MutableClock(1_000L)
        val firstMapSource = ControlledLiveSource()
        val firstMapRepo = LocalMapRepository(firstMapSource, dispatchers, firstMapClock)
        try {
            firstMapRepo.startSession()
            runCurrent()
            firstMapSource.stream.emit(LocalTelemetryEvent.Connected(peerVerified = true))
            runCurrent()
            assertEquals(LocalMapConnectionState.WAITING_FOR_MAP, firstMapRepo.state.value.connectionState)

            firstMapClock.nowMs = 15_000L
            advanceTimeBy(14_000L)
            firstMapSource.stream.emit(LocalTelemetryEvent.BytesChunk(buildAuxFrame()))
            firstMapSource.stream.emit(LocalTelemetryEvent.BytesChunk(buildTrajFrame()))
            runCurrent()
            assertEquals(LocalMapConnectionState.WAITING_FOR_MAP, firstMapRepo.state.value.connectionState)
            assertEquals(1L, firstMapRepo.state.value.auxCount)
            assertEquals(1L, firstMapRepo.state.value.trajectoryCount)

            firstMapClock.nowMs = 31_000L
            advanceTimeBy(16_000L)
            runCurrent()
            assertEquals(LocalMapConnectionState.ERROR, firstMapRepo.state.value.connectionState)
            assertEquals(LocalMapTerminalReason.FIRST_MAP_TIMEOUT, firstMapRepo.state.value.terminalReason)
            assertNull(firstMapRepo.state.value.currentSnapshot)
            assertFalse(firstMapRepo.state.value.mapViewAccepted)
            assertEquals(1, firstMapSource.closeCount)
        } finally {
            firstMapRepo.close()
        }
    }

    @Test
    fun staleTransitionsRecoverOnValidMapAndPreserveStaleAcrossAuxTrajErrorAndEofIncludingClockJump() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val dispatchers = TestDispatcherProvider(dispatcher)

        // Subtest A: G5-P2-3 silent clock jump before stale coroutine fires + Stale -> Error (IO / Codec / InFrame)
        val jumpClock = MutableClock(1_000L)
        val jumpSource = ControlledLiveSource()
        val jumpRepo = LocalMapRepository(jumpSource, dispatchers, jumpClock)
        try {
            jumpRepo.startSession()
            runCurrent()
            jumpSource.stream.emit(LocalTelemetryEvent.Connected(true))
            jumpSource.stream.emit(LocalTelemetryEvent.BytesChunk(buildMapFrame(2, 2, 0x2A)))
            runCurrent()
            assertEquals(LocalMapConnectionState.STREAMING, jumpRepo.state.value.connectionState)

            // Jump monotonic clock > 10s WITHOUT advancing coroutine virtual time first, then receive AUX
            jumpClock.nowMs = 12_500L
            jumpSource.stream.emit(LocalTelemetryEvent.BytesChunk(buildAuxFrame()))
            runCurrent()
            assertEquals(
                "G5-P2-3: Inline staleness check must transition STREAMING -> STALE on AUX after clock jump",
                LocalMapConnectionState.STALE,
                jumpRepo.state.value.connectionState
            )
            assertEquals(11_500L, jumpRepo.state.value.mapAgeMs)
            assertEquals(1L, jumpRepo.state.value.auxCount)

            // Valid MAP while STALE recovers -> STREAMING
            jumpClock.nowMs = 13_000L
            jumpSource.stream.emit(LocalTelemetryEvent.BytesChunk(buildMapFrame(2, 2, 0x7B)))
            runCurrent()
            assertEquals(LocalMapConnectionState.STREAMING, jumpRepo.state.value.connectionState)
            assertEquals(0L, jumpRepo.state.value.mapAgeMs)
            assertEquals(2L, jumpRepo.state.value.mapCount)

            // Move back to STALE and hit StreamFailure -> ERROR / STALE retaining prior map
            jumpClock.nowMs = 23_001L
            advanceTimeBy(10_001L)
            runCurrent()
            assertEquals(LocalMapConnectionState.STALE, jumpRepo.state.value.connectionState)

            jumpSource.stream.emit(LocalTelemetryEvent.StreamFailure(LocalStreamFailureCode.IO_FAILURE))
            runCurrent()
            val errorState = jumpRepo.state.value
            assertEquals(LocalMapConnectionState.ERROR, errorState.connectionState)
            assertEquals(LocalMapTerminalReason.STREAM_IO_ERROR, errorState.terminalReason)
            assertNotNull(errorState.currentSnapshot)
            assertTrue(errorState.isStale)
            assertFalse(errorState.isLive)
            assertEquals(1, jumpSource.closeCount)
            assertTrue(MapViewModel.mapToUiState(errorState).connectionStateLabel.contains("ERROR / STALE"))
        } finally {
            jumpRepo.close()
        }

        // Subtest B: STALE -> CODEC_ERROR and STALE -> Clean EOF
        val eofClock = MutableClock(1_000L)
        val eofSource = ControlledLiveSource()
        val eofRepo = LocalMapRepository(eofSource, dispatchers, eofClock)
        try {
            eofRepo.startSession()
            runCurrent()
            eofSource.stream.emit(LocalTelemetryEvent.Connected(true))
            eofSource.stream.emit(LocalTelemetryEvent.BytesChunk(buildMapFrame(2, 2, 0x44)))
            runCurrent()
            eofClock.nowMs = 12_000L
            advanceTimeBy(11_000L)
            runCurrent()
            assertEquals(LocalMapConnectionState.STALE, eofRepo.state.value.connectionState)

            eofSource.stream.emit(LocalTelemetryEvent.EndOfStream)
            runCurrent()
            assertEquals(LocalMapConnectionState.DISCONNECTED, eofRepo.state.value.connectionState)
            assertEquals(LocalMapTerminalReason.REMOTE_EOF, eofRepo.state.value.terminalReason)
            assertNotNull(eofRepo.state.value.currentSnapshot)
            assertEquals(1, eofSource.closeCount)
            assertEquals("DISCONNECTED / STALE", MapViewModel.mapToUiState(eofRepo.state.value).connectionStateLabel)
        } finally {
            eofRepo.close()
        }
    }

    @Test
    fun enforcesAllEightInFrameDeadlineAndPartialBoundaryCasesAnd180sSessionCapVsErrorRace() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val dispatchers = TestDispatcherProvider(dispatcher)

        // Case 1: Clean frame boundary (0 partial bytes) must NOT trigger in-frame timeout
        val cleanClock = MutableClock(1_000L)
        val cleanSource = ControlledLiveSource()
        val cleanRepo = LocalMapRepository(cleanSource, dispatchers, cleanClock)
        try {
            cleanRepo.startSession()
            runCurrent()
            cleanSource.stream.emit(LocalTelemetryEvent.Connected(true))
            cleanSource.stream.emit(LocalTelemetryEvent.BytesChunk(buildMapFrame(2, 2, 0x10)))
            runCurrent()
            cleanClock.nowMs = 17_000L
            advanceTimeBy(16_000L)
            runCurrent()
            assertEquals(LocalMapConnectionState.STALE, cleanRepo.state.value.connectionState)
        } finally {
            cleanRepo.close()
        }

        // Case 2 & 3: Overdue partial frame cannot be rescued by late completing chunk (inline clock jump)
        val overdueClock = MutableClock(1_000L)
        val overdueSource = ControlledLiveSource()
        val overdueRepo = LocalMapRepository(overdueSource, dispatchers, overdueClock)
        val mapBytes = buildMapFrame(2, 2, 0x20)
        try {
            overdueRepo.startSession()
            runCurrent()
            overdueSource.stream.emit(LocalTelemetryEvent.Connected(true))
            overdueSource.stream.emit(LocalTelemetryEvent.BytesChunk(mapBytes.copyOfRange(0, 1)))
            runCurrent()
            overdueClock.nowMs = 16_000L // >= 15_000 ms elapsed since first partial byte
            overdueSource.stream.emit(LocalTelemetryEvent.BytesChunk(mapBytes.copyOfRange(1, mapBytes.size)))
            runCurrent()
            assertEquals(LocalMapConnectionState.ERROR, overdueRepo.state.value.connectionState)
            assertEquals(LocalMapTerminalReason.IN_FRAME_TIMEOUT, overdueRepo.state.value.terminalReason)
            assertNull(overdueRepo.state.value.currentSnapshot)
            assertEquals(1, overdueSource.closeCount)
        } finally {
            overdueRepo.close()
        }

        // Case 6: Truncated partial bytes + EndOfStream -> CODEC_ERROR (TruncatedFrame)
        val truncSource = ControlledLiveSource()
        val truncRepo = LocalMapRepository(truncSource, dispatchers, MutableClock(1_000L))
        try {
            truncRepo.startSession()
            runCurrent()
            truncSource.stream.emit(LocalTelemetryEvent.Connected(true))
            truncSource.stream.emit(LocalTelemetryEvent.BytesChunk(mapBytes.copyOfRange(0, 7)))
            truncSource.stream.emit(LocalTelemetryEvent.EndOfStream)
            runCurrent()
            assertEquals(LocalMapConnectionState.ERROR, truncRepo.state.value.connectionState)
            assertEquals(LocalMapTerminalReason.CODEC_ERROR, truncRepo.state.value.terminalReason)
            assertTrue(truncRepo.state.value.codecError is LocalCodecError.TruncatedFrame)
            assertEquals(1, truncSource.closeCount)
        } finally {
            truncRepo.close()
        }

        // EOF before first map (AUX-only stream) -> DISCONNECTED(EOF_BEFORE_FIRST_MAP) & mapViewAccepted=false
        val eof0Source = ControlledLiveSource()
        val eof0Repo = LocalMapRepository(eof0Source, dispatchers, MutableClock(1_000L))
        try {
            eof0Repo.startSession()
            runCurrent()
            eof0Source.stream.emit(LocalTelemetryEvent.Connected(true))
            eof0Source.stream.emit(LocalTelemetryEvent.BytesChunk(buildAuxFrame()))
            eof0Source.stream.emit(LocalTelemetryEvent.EndOfStream)
            runCurrent()
            assertEquals(LocalMapConnectionState.DISCONNECTED, eof0Repo.state.value.connectionState)
            assertEquals(LocalMapTerminalReason.EOF_BEFORE_FIRST_MAP, eof0Repo.state.value.terminalReason)
            assertFalse(eof0Repo.state.value.mapViewAccepted)
            assertNull(eof0Repo.state.value.currentSnapshot)
            val ui0 = MapViewModel.mapToUiState(eof0Repo.state.value)
            assertEquals("DISCONNECTED — No valid map received", ui0.connectionStateLabel)
            assertEquals("Map View Not Accepted (0 valid maps received)", ui0.acceptanceStatusLabel)
        } finally {
            eof0Repo.close()
        }

        // 180s session cap while STALE (after Connected) -> DISCONNECTED(SESSION_LIMIT_REACHED) & closes socket
        val capClock = MutableClock(1_000L)
        val capSource = ControlledLiveSource()
        val capRepo = LocalMapRepository(capSource, dispatchers, capClock)
        try {
            capRepo.startSession()
            runCurrent()
            capClock.nowMs = 2_000L
            advanceTimeBy(1_000L)
            capSource.stream.emit(LocalTelemetryEvent.Connected(true))
            capSource.stream.emit(LocalTelemetryEvent.BytesChunk(buildMapFrame(2, 2, 0x33)))
            runCurrent()

            capClock.nowMs = 182_000L // 180_000 ms since Connected
            advanceTimeBy(180_000L)
            runCurrent()
            assertEquals(LocalMapConnectionState.DISCONNECTED, capRepo.state.value.connectionState)
            assertEquals(LocalMapTerminalReason.SESSION_LIMIT_REACHED, capRepo.state.value.terminalReason)
            assertNotNull(capRepo.state.value.currentSnapshot)
            assertEquals(1, capSource.closeCount)
            assertEquals("DISCONNECTED / STALE (180s session limit)", MapViewModel.mapToUiState(capRepo.state.value).connectionStateLabel)
            capSource.stream.emit(LocalTelemetryEvent.EndOfStream) // noop check omitted
        } finally {
            capRepo.close()
        }

        // Remaining L03A-R1-OBS-PARTIAL-FRAME cases (2, 4, 5, 7, 8) + Stale->CodecError + Stale->InFrame + Error vs 180s race
        // Case 2: Trickle completing BEFORE 15_000 ms disarms timer cleanly
        val timelyClock = MutableClock(1_000L)
        val timelySource = ControlledLiveSource()
        val timelyRepo = LocalMapRepository(timelySource, dispatchers, timelyClock)
        try {
            timelyRepo.startSession()
            runCurrent()
            timelySource.stream.emit(LocalTelemetryEvent.Connected(true))
            timelySource.stream.emit(LocalTelemetryEvent.BytesChunk(mapBytes.copyOfRange(0, 10)))
            runCurrent()
            timelyClock.nowMs = 15_500L // +14_500 ms < 15_000 ms
            advanceTimeBy(14_500L)
            timelySource.stream.emit(LocalTelemetryEvent.BytesChunk(mapBytes.copyOfRange(10, mapBytes.size)))
            runCurrent()
            assertEquals(LocalMapConnectionState.STREAMING, timelyRepo.state.value.connectionState)
            // 5s later (past original 15s from t0) NO in-frame timeout fires because frame completed and disarmed!
            timelyClock.nowMs = 18_000L
            advanceTimeBy(2_500L)
            runCurrent()
            assertEquals(LocalMapConnectionState.STREAMING, timelyRepo.state.value.connectionState)

            // Case 5: Subsequent frame starts partial at new t1=18_000 ms, gets full fresh 15_000 ms until 33_000 ms
            timelySource.stream.emit(LocalTelemetryEvent.BytesChunk(mapBytes.copyOfRange(0, 5)))
            runCurrent()
            timelyClock.nowMs = 28_500L // stale (>10s since map at 15_500), but still < 33_000 ms (18_000 + 15_000)
            advanceTimeBy(10_500L)
            runCurrent()
            assertEquals(LocalMapConnectionState.STALE, timelyRepo.state.value.connectionState)

            // Stale -> InFrame(15s) at t1 + 15_000 = 33_000 ms -> ERROR / STALE keeping prior map
            timelyClock.nowMs = 33_000L
            advanceTimeBy(4_500L)
            runCurrent()
            assertEquals(LocalMapConnectionState.ERROR, timelyRepo.state.value.connectionState)
            assertEquals(LocalMapTerminalReason.IN_FRAME_TIMEOUT, timelyRepo.state.value.terminalReason)
            assertNotNull(timelyRepo.state.value.currentSnapshot)
            assertTrue(MapViewModel.mapToUiState(timelyRepo.state.value).connectionStateLabel.contains("ERROR / STALE"))
        } finally {
            timelyRepo.close()
        }

        // Case 7 & Stale -> CodecError + Error vs 180s session cap race
        val raceClock = MutableClock(1_000L)
        val raceSource = ControlledLiveSource()
        val raceRepo = LocalMapRepository(raceSource, dispatchers, raceClock)
        try {
            raceRepo.startSession()
            runCurrent()
            raceSource.stream.emit(LocalTelemetryEvent.Connected(true))
            val mapThenBad = buildMapFrame(2, 2, 0x45) + HoslamTestFixtures.loadResourceBytes("bad_checksum.bin")
            raceSource.stream.emit(LocalTelemetryEvent.BytesChunk(mapThenBad))
            runCurrent()
            assertEquals(1L, raceRepo.state.value.mapCount)
            assertEquals(LocalMapConnectionState.ERROR, raceRepo.state.value.connectionState)
            assertEquals(LocalMapTerminalReason.CODEC_ERROR, raceRepo.state.value.terminalReason)
            assertNotNull(raceRepo.state.value.currentSnapshot)

            // Advancing past 180s cap must NOT overwrite committed ERROR with DISCONNECTED
            raceClock.nowMs = 200_000L
            advanceTimeBy(199_000L)
            runCurrent()
            assertEquals(LocalMapConnectionState.ERROR, raceRepo.state.value.connectionState)
            assertEquals(LocalMapTerminalReason.CODEC_ERROR, raceRepo.state.value.terminalReason)

            // Case 8: New startSession clears prior error & partial frame state cleanly
            raceRepo.startSession()
            runCurrent()
            assertEquals(LocalMapConnectionState.CONNECTING, raceRepo.state.value.connectionState)
            assertNull(raceRepo.state.value.currentSnapshot)
            assertEquals(LocalCodecErrorCode.NONE, raceRepo.state.value.codecErrorCode)
        } finally {
            raceRepo.close()
        }

        // Stale -> CodecError from explicit STALE state retains last valid map
        val staleCodecClock = MutableClock(1_000L)
        val staleCodecSource = ControlledLiveSource()
        val staleCodecRepo = LocalMapRepository(staleCodecSource, dispatchers, staleCodecClock)
        try {
            staleCodecRepo.startSession()
            runCurrent()
            staleCodecSource.stream.emit(LocalTelemetryEvent.Connected(true))
            staleCodecSource.stream.emit(LocalTelemetryEvent.BytesChunk(buildMapFrame(2, 2, 0x56)))
            runCurrent()
            staleCodecClock.nowMs = 12_000L
            advanceTimeBy(11_000L)
            runCurrent()
            assertEquals(LocalMapConnectionState.STALE, staleCodecRepo.state.value.connectionState)
            staleCodecSource.stream.emit(LocalTelemetryEvent.BytesChunk(HoslamTestFixtures.loadResourceBytes("unknown_magic.bin")))
            runCurrent()
            assertEquals(LocalMapConnectionState.ERROR, staleCodecRepo.state.value.connectionState)
            assertEquals(LocalMapTerminalReason.CODEC_ERROR, staleCodecRepo.state.value.terminalReason)
            assertNotNull(staleCodecRepo.state.value.currentSnapshot)
            assertTrue(MapViewModel.mapToUiState(staleCodecRepo.state.value).connectionStateLabel.contains("ERROR / STALE"))
        } finally {
            staleCodecRepo.close()
        }
    }

    @Test
    fun coalescedAuxAndTrajectoryCompletionResetsInFrameDeadlineForTrailingPartialBytes() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val dispatchers = TestDispatcherProvider(dispatcher)
        val clock = MutableClock(1_000L)
        val source = ControlledLiveSource()
        val repo = LocalMapRepository(source, dispatchers, clock)
        val map1 = buildMapFrame(2, 2, 0x11)
        val map2 = buildMapFrame(2, 2, 0x22)
        val map3 = buildMapFrame(2, 2, 0x33)
        val aux = buildAuxFrame()
        val traj = buildTrajFrame()

        try {
            repo.startSession()
            runCurrent()
            source.stream.emit(LocalTelemetryEvent.Connected(true))
            source.stream.emit(LocalTelemetryEvent.BytesChunk(map1))
            runCurrent()
            assertEquals(LocalMapConnectionState.STREAMING, repo.state.value.connectionState)

            // Start partial AUX at t = 1_000 ms, then advance 12_000 ms to t = 13_000 ms
            source.stream.emit(LocalTelemetryEvent.BytesChunk(aux.copyOfRange(0, 5)))
            runCurrent()
            clock.nowMs = 13_000L
            advanceTimeBy(12_000L)
            runCurrent()
            assertEquals(LocalMapConnectionState.STALE, repo.state.value.connectionState)

            // Coalesced chunk completes AUX and begins partial MAP2 at t = 13_000 ms -> new 15s deadline anchors at 13_000 ms (28_000 ms)
            val coalescedAuxAndPartialMap2 = aux.copyOfRange(5, aux.size) + map2.copyOfRange(0, 6)
            source.stream.emit(LocalTelemetryEvent.BytesChunk(coalescedAuxAndPartialMap2))
            runCurrent()
            assertEquals(1L, repo.state.value.auxCount)
            assertEquals(LocalMapConnectionState.STALE, repo.state.value.connectionState)

            // At t = 16_001 ms (> 15s since old AUX started at 1_000 ms, only 3_001 ms into MAP2): MUST NOT time out!
            clock.nowMs = 16_001L
            advanceTimeBy(3_001L)
            runCurrent()
            assertEquals(
                "L03A-R1-OBS-PARTIAL-FRAME: completing AUX must reset partial deadline for trailing MAP2 bytes",
                LocalMapConnectionState.STALE,
                repo.state.value.connectionState
            )

            // Complete MAP2 at t = 27_500 ms (14_500 ms into MAP2): recovers STALE -> STREAMING cleanly
            clock.nowMs = 27_500L
            advanceTimeBy(11_499L)
            source.stream.emit(LocalTelemetryEvent.BytesChunk(map2.copyOfRange(6, map2.size)))
            runCurrent()
            assertEquals(LocalMapConnectionState.STREAMING, repo.state.value.connectionState)
            assertEquals(2L, repo.state.value.mapCount)

            // Repeat for TRAJECTORY: partial TRAJ starts at t = 27_500 ms; coalesced completion + partial MAP3 arrives at t = 40_000 ms
            source.stream.emit(LocalTelemetryEvent.BytesChunk(traj.copyOfRange(0, 4)))
            runCurrent()
            clock.nowMs = 40_000L
            advanceTimeBy(12_500L)
            source.stream.emit(LocalTelemetryEvent.BytesChunk(traj.copyOfRange(4, traj.size) + map3.copyOfRange(0, 4)))
            runCurrent()
            assertEquals(1L, repo.state.value.trajectoryCount)
            assertEquals(LocalMapConnectionState.STALE, repo.state.value.connectionState)

            // At t = 54_999 ms (14_999 ms after MAP3 started at 40_000 ms, well past 27_500 + 15_000): still STALE
            clock.nowMs = 54_999L
            advanceTimeBy(14_999L)
            runCurrent()
            assertEquals(LocalMapConnectionState.STALE, repo.state.value.connectionState)

            // At exact t = 55_000 ms (15_000 ms after MAP3 started at 40_000 ms): IN_FRAME_TIMEOUT fires accurately
            clock.nowMs = 55_000L
            advanceTimeBy(1L)
            runCurrent()
            assertEquals(LocalMapConnectionState.ERROR, repo.state.value.connectionState)
            assertEquals(LocalMapTerminalReason.IN_FRAME_TIMEOUT, repo.state.value.terminalReason)
            assertNotNull(repo.state.value.currentSnapshot)
        } finally {
            repo.close()
        }
    }

    @Test
    fun enforcesAbsoluteDeadlinesAtStreamEventBoundariesBeforeWatchdogCoroutinesResume() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val dispatchers = TestDispatcherProvider(dispatcher)

        // Subcase A: Connected arrives at >= 5_000 ms (and just-before positive control at 4_999 ms)
        // WITHOUT advancing coroutine virtual time first -> must emit ERROR(CONNECT_TIMEOUT), never WAITING_FOR_MAP.
        run {
            val clock = MutableClock(1_000L)
            val source = ControlledLiveSource()
            val repo = LocalMapRepository(source, dispatchers, clock)
            try {
                repo.startSession()
                runCurrent()
                clock.nowMs = 6_000L // +5_000 ms elapsed, connectTimeoutJob NOT advanced
                source.stream.emit(LocalTelemetryEvent.Connected(peerVerified = true))
                runCurrent()
                assertEquals(LocalMapConnectionState.ERROR, repo.state.value.connectionState)
                assertEquals(LocalMapTerminalReason.CONNECT_TIMEOUT, repo.state.value.terminalReason)
                assertEquals(LocalStreamFailureCode.CONNECT_TIMEOUT, repo.state.value.streamErrorCode)
                assertEquals(1, source.closeCount)
            } finally {
                repo.close()
            }
        }
        run {
            val clock = MutableClock(1_000L)
            val source = ControlledLiveSource()
            val repo = LocalMapRepository(source, dispatchers, clock)
            try {
                repo.startSession()
                runCurrent()
                clock.nowMs = 5_999L // +4_999 ms positive control
                source.stream.emit(LocalTelemetryEvent.Connected(peerVerified = true))
                runCurrent()
                assertEquals(LocalMapConnectionState.WAITING_FOR_MAP, repo.state.value.connectionState)

                // Subcase B: First valid MAP arrives at >= 30_000 ms (35_999 ms = 5_999 + 30_000)
                // WITHOUT advancing firstMapJob -> must emit ERROR(FIRST_MAP_TIMEOUT), 0 maps accepted.
                clock.nowMs = 35_999L
                source.stream.emit(LocalTelemetryEvent.BytesChunk(buildMapFrame(2, 2, 0x1A)))
                runCurrent()
                assertEquals(LocalMapConnectionState.ERROR, repo.state.value.connectionState)
                assertEquals(LocalMapTerminalReason.FIRST_MAP_TIMEOUT, repo.state.value.terminalReason)
                assertEquals(0L, repo.state.value.mapCount)
                assertNull(repo.state.value.currentSnapshot)
                assertFalse(repo.state.value.mapViewAccepted)
                assertEquals(1, source.closeCount)
            } finally {
                repo.close()
            }
        }

        // Subcase C: Positive control at +29_999 ms accepts first MAP, then at +179_999 ms accepts MAP 2,
        // then at exact +180_000 ms late valid MAP / EndOfStream is rejected by SESSION_LIMIT_REACHED
        // BEFORE sessionCapJob runs!
        run {
            val clock = MutableClock(1_000L)
            val source = ControlledLiveSource()
            val repo = LocalMapRepository(source, dispatchers, clock)
            val map1 = buildMapFrame(2, 2, 0x2B)
            val map2 = buildMapFrame(2, 2, 0x3C)
            val map3 = buildMapFrame(2, 2, 0x4D)
            try {
                repo.startSession()
                runCurrent()
                clock.nowMs = 2_000L
                source.stream.emit(LocalTelemetryEvent.Connected(peerVerified = true))
                runCurrent()

                // Just before 30s deadline (+29_999 ms from 2_000 = 31_999)
                clock.nowMs = 31_999L
                source.stream.emit(LocalTelemetryEvent.BytesChunk(map1))
                runCurrent()
                assertEquals(LocalMapConnectionState.STREAMING, repo.state.value.connectionState)
                assertEquals(1L, repo.state.value.mapCount)

                // Just before 180s session cap (+179_999 ms from Connected 2_000 = 181_999)
                clock.nowMs = 181_999L
                source.stream.emit(LocalTelemetryEvent.BytesChunk(map2))
                runCurrent()
                assertEquals(LocalMapConnectionState.STREAMING, repo.state.value.connectionState)
                assertEquals(2L, repo.state.value.mapCount)
                val retainedSnapshot = repo.state.value.currentSnapshot
                assertNotNull(retainedSnapshot)

                // At exact 180s session cap (+180_000 ms from Connected 2_000 = 182_000) without watchdog advance
                clock.nowMs = 182_000L
                source.stream.emit(LocalTelemetryEvent.BytesChunk(map3))
                runCurrent()
                assertEquals(LocalMapConnectionState.DISCONNECTED, repo.state.value.connectionState)
                assertEquals(LocalMapTerminalReason.SESSION_LIMIT_REACHED, repo.state.value.terminalReason)
                assertEquals("Post-cap MAP must NOT be accepted", 2L, repo.state.value.mapCount)
                assertEquals(retainedSnapshot, repo.state.value.currentSnapshot)
                assertEquals(1, source.closeCount)
            } finally {
                repo.close()
            }
        }

        // Subcase D1: IO/Codec error arriving AFTER 180_000 ms session cap before watchdog runs ->
        // since no Error had committed yet, expired SESSION_LIMIT_REACHED wins cleanly (`design.md` §3.3).
        run {
            val clock = MutableClock(1_000L)
            val source = ControlledLiveSource()
            val repo = LocalMapRepository(source, dispatchers, clock)
            try {
                repo.startSession()
                runCurrent()
                clock.nowMs = 2_000L
                source.stream.emit(LocalTelemetryEvent.Connected(peerVerified = true))
                source.stream.emit(LocalTelemetryEvent.BytesChunk(buildMapFrame(2, 2, 0x5E)))
                runCurrent()
                val retained = repo.state.value.currentSnapshot
                assertNotNull(retained)

                clock.nowMs = 183_000L // past 180s cap without advancing sessionCapJob
                source.stream.emit(LocalTelemetryEvent.StreamFailure(LocalStreamFailureCode.IO_FAILURE))
                runCurrent()
                assertEquals(LocalMapConnectionState.DISCONNECTED, repo.state.value.connectionState)
                assertEquals(LocalMapTerminalReason.SESSION_LIMIT_REACHED, repo.state.value.terminalReason)
                assertEquals(retained, repo.state.value.currentSnapshot)
            } finally {
                repo.close()
            }
        }

        // Subcase D2: Already-committed Error BEFORE 180_000 ms wins over subsequent session cap & events.
        run {
            val clock = MutableClock(1_000L)
            val source = ControlledLiveSource()
            val repo = LocalMapRepository(source, dispatchers, clock)
            try {
                repo.startSession()
                runCurrent()
                clock.nowMs = 2_000L
                source.stream.emit(LocalTelemetryEvent.Connected(peerVerified = true))
                source.stream.emit(LocalTelemetryEvent.BytesChunk(buildMapFrame(2, 2, 0x6F)))
                runCurrent()

                clock.nowMs = 181_999L
                source.stream.emit(LocalTelemetryEvent.StreamFailure(LocalStreamFailureCode.IO_FAILURE))
                runCurrent()
                assertEquals(LocalMapConnectionState.ERROR, repo.state.value.connectionState)
                assertEquals(LocalMapTerminalReason.STREAM_IO_ERROR, repo.state.value.terminalReason)

                clock.nowMs = 190_000L
                advanceTimeBy(188_000L)
                repo.refreshClock()
                runCurrent()
                assertEquals(LocalMapConnectionState.ERROR, repo.state.value.connectionState)
                assertEquals(LocalMapTerminalReason.STREAM_IO_ERROR, repo.state.value.terminalReason)
            } finally {
                repo.close()
            }
        }

        // Subcase D3 & E: Codec error (bad checksum) arriving AFTER 180s session cap -> SESSION_LIMIT_REACHED wins;
        // EndOfStream after 180s session cap -> SESSION_LIMIT_REACHED wins (not REMOTE_EOF);
        // clock jump + refreshClock() enforces deadline cleanly without corrupting newer generation.
        run {
            val clock = MutableClock(1_000L)
            val source = ControlledLiveSource()
            val repo = LocalMapRepository(source, dispatchers, clock)
            try {
                repo.startSession()
                runCurrent()
                clock.nowMs = 2_000L
                source.stream.emit(LocalTelemetryEvent.Connected(peerVerified = true))
                source.stream.emit(LocalTelemetryEvent.BytesChunk(buildMapFrame(2, 2, 0x7A)))
                runCurrent()
                val retained = repo.state.value.currentSnapshot
                assertNotNull(retained)

                clock.nowMs = 182_000L
                source.stream.emit(LocalTelemetryEvent.BytesChunk(HoslamTestFixtures.loadResourceBytes("bad_checksum.bin")))
                runCurrent()
                assertEquals(LocalMapConnectionState.DISCONNECTED, repo.state.value.connectionState)
                assertEquals(LocalMapTerminalReason.SESSION_LIMIT_REACHED, repo.state.value.terminalReason)
                assertEquals(retained, repo.state.value.currentSnapshot)

                // Restart session (gen 2) and jump clock past 5s connect deadline -> refreshClock fires CONNECT_TIMEOUT
                repo.startSession()
                runCurrent()
                assertEquals(LocalMapConnectionState.CONNECTING, repo.state.value.connectionState)
                clock.nowMs = 187_000L
                repo.refreshClock()
                runCurrent()
                assertEquals(LocalMapConnectionState.ERROR, repo.state.value.connectionState)
                assertEquals(LocalMapTerminalReason.CONNECT_TIMEOUT, repo.state.value.terminalReason)
            } finally {
                repo.close()
            }
        }

        run {
            val clock = MutableClock(1_000L)
            val source = ControlledLiveSource()
            val repo = LocalMapRepository(source, dispatchers, clock)
            try {
                repo.startSession()
                runCurrent()
                clock.nowMs = 2_000L
                source.stream.emit(LocalTelemetryEvent.Connected(peerVerified = true))
                source.stream.emit(LocalTelemetryEvent.BytesChunk(buildMapFrame(2, 2, 0x7B)))
                runCurrent()
                val retained = repo.state.value.currentSnapshot
                clock.nowMs = 182_000L
                source.stream.emit(LocalTelemetryEvent.EndOfStream)
                runCurrent()
                assertEquals(LocalMapConnectionState.DISCONNECTED, repo.state.value.connectionState)
                assertEquals(LocalMapTerminalReason.SESSION_LIMIT_REACHED, repo.state.value.terminalReason)
                assertEquals(retained, repo.state.value.currentSnapshot)
            } finally {
                repo.close()
            }
        }
    }
}
