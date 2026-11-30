package com.weback.robot.app.local

import com.weback.robot.core.MonotonicClock
import com.weback.robot.protocol.local.LocalStreamFailureCode
import com.weback.robot.protocol.local.LocalTelemetryEvent
import com.weback.robot.protocol.local.LocalTelemetrySourceKind
import com.weback.robot.protocol.local.LocalTelemetryStreamSource
import com.weback.robot.protocol.local.codec.HoslamTestFixtures
import com.weback.robot.testutils.TestDispatcherProvider
import com.weback.robot.ui.map.MapViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import org.junit.Assert.*
import org.junit.Test

/** Independent monotonic input and scheduler. The fake source deliberately emits even while paused. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class ReplayClockFixture : AutoCloseable {
    val scheduler = TestCoroutineScheduler()
    val dispatchers = TestDispatcherProvider(StandardTestDispatcher(scheduler))
    private var liveMs = 1000L
    private val stream = MutableSharedFlow<LocalTelemetryEvent>(extraBufferCapacity = 8)
    private val source = object : LocalTelemetryStreamSource {
        override val sourceKind = LocalTelemetrySourceKind.SYNTHETIC_REPLAY
        override fun openStream() = stream
        override fun close() = Unit
    }
    val repo = LocalMapRepository(source, dispatchers, MonotonicClock { liveMs })
    val state get() = repo.state.value
    val frame = HoslamTestFixtures.buildMapFrameBytes(2, 2, byteArrayOf(5, 9, 12, 16))

    init {
        repo.startSession()
        scheduler.runCurrent()
    }

    fun event(input: LocalTelemetryEvent) {
        check(stream.tryEmit(input))
        scheduler.runCurrent()
    }

    fun connected() = event(LocalTelemetryEvent.Connected())
    fun bytes(data: ByteArray) = event(LocalTelemetryEvent.BytesChunk(data))
    fun mapped() {
        connected()
        bytes(frame)
    }

    fun advance(ms: Long, schedulerToo: Boolean = false) {
        liveMs += ms
        if (schedulerToo) {
            scheduler.advanceTimeBy(ms)
            scheduler.runCurrent()
        }
    }
    fun refresh(ms: Long) {
        advance(ms)
        repo.refreshClock()
    }
    override fun close() = repo.close()
}

@OptIn(ExperimentalCoroutinesApi::class)
class ReplayClockRepositoryTest {
    @Test fun rep002_exactAgeAtPauseSurvivesWallTime() = ReplayClockFixture().use {
        it.mapped()
        it.refresh(9999)
        assertEquals(9999L, it.state.mapAgeMs)
        it.refresh(1)
        assertEquals(LocalMapConnectionState.STREAMING, it.state.connectionState)
        assertEquals(10000L, it.state.mapAgeMs)
        it.repo.pauseReplay()
        it.refresh(60000)
        assertEquals(LocalMapConnectionState.STREAMING, it.state.connectionState)
        assertEquals(SyntheticReplayPlaybackState.PAUSED, it.state.replayState)
        assertEquals(10000L, it.state.mapAgeMs)
    }

    @Test fun rep003_resumeContinuesAgeWithoutResettingIt() = ReplayClockFixture().use {
        it.mapped()
        it.refresh(10000)
        it.repo.pauseReplay()
        it.advance(60000)
        it.repo.playOrResumeReplay()
        it.repo.refreshClock()
        assertEquals(10000L, it.state.mapAgeMs)
        assertEquals(LocalMapConnectionState.STREAMING, it.state.connectionState)
        it.refresh(1)
        assertEquals(10001L, it.state.mapAgeMs)
        assertEquals(LocalMapConnectionState.STALE, it.state.connectionState)
    }

    @Test fun rep004_threePauseEpochsAccumulateOnlyPlayingTime() = ReplayClockFixture().use {
        it.mapped()
        for (duration in listOf(2000L, 3000L, 4000L)) {
            it.advance(duration)
            it.repo.pauseReplay()
            it.advance(10000)
            it.repo.playOrResumeReplay()
        }
        it.repo.refreshClock()
        assertEquals(9000L, it.state.mapAgeMs)
        assertEquals(LocalMapConnectionState.STREAMING, it.state.connectionState)
    }

    @Test fun rep005_wallTimeCapWhilePausedKeepsAcceptedMap() = ReplayClockFixture().use {
        it.mapped()
        it.refresh(1000)
        it.repo.pauseReplay()
        it.advance(179001, schedulerToo = true)
        it.repo.refreshClock()
        assertEquals(LocalMapConnectionState.STREAMING, it.state.connectionState)
        assertEquals(LocalMapTerminalReason.NONE, it.state.terminalReason)
        assertEquals(SyntheticReplayPlaybackState.PAUSED, it.state.replayState)
        assertEquals(1L, it.state.mapCount)
    }

    @Test fun rep007p_strictStaleBoundaryAfterPause() = ReplayClockFixture().use {
        it.mapped()
        it.advance(10000)
        it.repo.pauseReplay()
        it.advance(60000)
        it.repo.playOrResumeReplay()
        it.repo.refreshClock()
        assertEquals(LocalMapConnectionState.STREAMING, it.state.connectionState)
        it.refresh(1)
        assertEquals(LocalMapConnectionState.STALE, it.state.connectionState)
    }

    @Test fun rep008p_firstMapAtLastPermittedMillisecond() = ReplayClockFixture().use {
        it.connected()
        it.advance(29999)
        it.repo.pauseReplay()
        it.advance(60000)
        it.repo.playOrResumeReplay()
        it.bytes(it.frame)
        assertEquals(1L, it.state.mapCount)
        assertEquals(LocalMapConnectionState.STREAMING, it.state.connectionState)
    }

    @Test fun rep011_partialFrameBudgetFreezesDuringPause() = ReplayClockFixture().use {
        it.mapped()
        it.bytes(it.frame.copyOfRange(0, 1))
        it.advance(14999)
        it.repo.pauseReplay()
        it.advance(60000, schedulerToo = true)
        it.repo.refreshClock()
        assertEquals("terminal reason during pause: ${it.state.terminalReason}",
            LocalMapConnectionState.STREAMING, it.state.connectionState)
        assertEquals(SyntheticReplayPlaybackState.PAUSED, it.state.replayState)
        it.repo.playOrResumeReplay()
        it.advance(1)
        it.bytes(it.frame.copyOfRange(1, it.frame.size))
        assertEquals(LocalMapConnectionState.ERROR, it.state.connectionState)
        assertEquals(LocalMapTerminalReason.IN_FRAME_TIMEOUT, it.state.terminalReason)
    }

    @Test fun rep012_firstMapWatchdogWaitsThroughPause() = ReplayClockFixture().use {
        it.connected()
        it.advance(29999)
        it.repo.pauseReplay()
        it.advance(60000, schedulerToo = true)
        it.repo.refreshClock()
        assertEquals(LocalMapConnectionState.WAITING_FOR_MAP, it.state.connectionState)
        assertEquals(SyntheticReplayPlaybackState.PAUSED, it.state.replayState)
        it.repo.playOrResumeReplay()
        it.bytes(it.frame)
        assertEquals(LocalMapConnectionState.STREAMING, it.state.connectionState)
        assertEquals(1L, it.state.mapCount)
    }

    @Test fun rep014p_partialFrameDeadlineWinsOverCompletionAfterPause() = ReplayClockFixture().use {
        it.mapped()
        it.bytes(it.frame.copyOfRange(0, 12))
        it.advance(14999)
        it.repo.pauseReplay()
        it.advance(60000)
        it.repo.refreshClock()
        assertEquals(LocalMapTerminalReason.NONE, it.state.terminalReason)
        it.repo.playOrResumeReplay()
        it.advance(1)
        it.bytes(it.frame.copyOfRange(12, it.frame.size))
        assertEquals(LocalMapTerminalReason.IN_FRAME_TIMEOUT, it.state.terminalReason)
        assertEquals(1L, it.state.mapCount)
    }

    @Test fun rep018_commandsPreserveGenerationExceptExplicitNewSessions() = ReplayClockFixture().use {
        it.mapped()
        val first = it.state.sessionGeneration
        it.repo.playOrResumeReplay()
        assertEquals(first, it.state.sessionGeneration)
        it.repo.pauseReplay()
        val paused = it.state
        it.repo.pauseReplay()
        assertEquals(paused, it.state)
        it.repo.stopSession()
        it.repo.restartReplay()
        it.scheduler.runCurrent()
        assertTrue(it.state.sessionGeneration > first)
        assertEquals(0L, it.state.mapCount)
        it.repo.stopSession()
        assertEquals(LocalMapTerminalReason.USER_STOPPED, it.state.terminalReason)
        assertNull(it.state.currentSnapshot)
        for (end in listOf(LocalTelemetryEvent.EndOfStream, LocalTelemetryEvent.StreamFailure(LocalStreamFailureCode.IO_FAILURE))) {
            it.repo.playOrResumeReplay()
            it.scheduler.runCurrent()
            it.mapped()
            val generation = it.state.sessionGeneration
            it.event(end)
            it.repo.playOrResumeReplay()
            assertTrue(it.state.sessionGeneration > generation)
            assertEquals(0L, it.state.mapCount)
        }
    }

    @Test fun rep023_rotationKeepsPausedAge() = ReplayClockFixture().use {
        it.mapped()
        it.refresh(5000)
        it.repo.pauseReplay()
        it.repo.onConfigurationChanged()
        it.refresh(60000)
        assertEquals(5000L, it.state.mapAgeMs)
        assertEquals(SyntheticReplayPlaybackState.PAUSED, it.state.replayState)
        assertEquals(LocalMapTerminalReason.NONE, it.state.terminalReason)
    }

    @Test fun rep024_backgroundAndScreenExitKeepPlaybackPaused() = ReplayClockFixture().use {
        it.connected()
        it.advance(1000)
        it.bytes(it.frame)
        it.advance(4000)
        it.repo.onLifecycleBackground()
        assertEquals(4000L, it.state.mapAgeMs)
        it.refresh(60000)
        it.repo.onScreenExit()
        it.repo.refreshClock()
        assertEquals(SyntheticReplayPlaybackState.PAUSED, it.state.replayState)
        assertEquals(LocalMapConnectionState.STREAMING, it.state.connectionState)
        assertEquals(4000L, it.state.mapAgeMs)
        assertEquals(LocalMapTerminalReason.NONE, it.state.terminalReason)
    }

    @Test fun rep034_pauseFromStaleKeepsAgeAndPauseLabel() = ReplayClockFixture().use {
        it.mapped()
        it.refresh(10001)
        assertEquals(LocalMapConnectionState.STALE, it.state.connectionState)
        it.repo.pauseReplay()
        it.refresh(60000)
        assertEquals(10001L, it.state.mapAgeMs)
        assertEquals(SyntheticReplayPlaybackState.PAUSED, it.state.replayState)
        assertTrue(MapViewModel.mapToUiState(it.state).connectionStateLabel.contains("PAUSED (SYNTHETIC REPLAY)"))
    }

    @Test fun rep036_queuedBytesEofAndFailureCannotMutatePausedSession() {
        val map = HoslamTestFixtures.buildMapFrameBytes(1, 1, byteArrayOf(1))
        for (event in listOf(LocalTelemetryEvent.EndOfStream, LocalTelemetryEvent.StreamFailure(LocalStreamFailureCode.IO_FAILURE),
                             LocalTelemetryEvent.BytesChunk(map))) {
            ReplayClockFixture().use {
                it.mapped()
                it.repo.pauseReplay()
                val paused = it.state
                it.event(event)
                assertEquals(paused, it.state)
            }
        }
    }

    @Test fun rep047_resumeReachesCapAtExactly180000() = ReplayClockFixture().use {
        it.mapped()
        it.advance(60000)
        it.repo.pauseReplay()
        it.advance(600000)
        it.repo.playOrResumeReplay()
        it.advance(119999)
        it.bytes(it.frame)
        assertEquals(LocalMapConnectionState.STREAMING, it.state.connectionState)
        assertEquals(LocalMapTerminalReason.NONE, it.state.terminalReason)
        it.refresh(1)
        assertEquals(LocalMapTerminalReason.SESSION_LIMIT_REACHED, it.state.terminalReason)
        assertEquals(SyntheticReplayPlaybackState.COMPLETED, it.state.replayState)
    }

    @Test fun rep048_firstMapDeadlineAtRemainingMillisecond() = ReplayClockFixture().use {
        it.connected()
        it.advance(29999)
        it.repo.pauseReplay()
        it.advance(60000)
        it.repo.playOrResumeReplay()
        it.repo.refreshClock()
        assertEquals(LocalMapConnectionState.WAITING_FOR_MAP, it.state.connectionState)
        it.refresh(1)
        assertEquals(LocalMapTerminalReason.FIRST_MAP_TIMEOUT, it.state.terminalReason)
    }
}
