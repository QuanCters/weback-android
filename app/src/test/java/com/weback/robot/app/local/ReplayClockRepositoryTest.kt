package com.weback.robot.app.local

import com.weback.robot.core.DispatcherProvider
import com.weback.robot.core.MonotonicClock
import com.weback.robot.core.OfflineAppContainer
import com.weback.robot.core.AppContainerDependency
import com.weback.robot.domain.map.HoslamFrameKind
import com.weback.robot.protocol.local.SyntheticReplayTelemetrySource
import com.weback.robot.protocol.local.LocalStreamFailureCode
import com.weback.robot.protocol.local.LocalTelemetryEvent
import com.weback.robot.protocol.local.LocalTelemetrySourceKind
import com.weback.robot.protocol.local.LocalTelemetryStreamSource
import com.weback.robot.protocol.local.codec.HoslamTestFixtures
import com.weback.robot.testutils.TestDispatcherProvider
import com.weback.robot.ui.map.MapViewModel
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Delay
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import org.junit.Assert.*
import org.junit.Test

/** Independent monotonic input and scheduler. The fake source deliberately emits even while paused. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class ReplayClockFixture(kind: LocalTelemetrySourceKind = LocalTelemetrySourceKind.SYNTHETIC_REPLAY) : AutoCloseable {
    val scheduler = TestCoroutineScheduler()
    val dispatchers = TestDispatcherProvider(StandardTestDispatcher(scheduler))
    private var liveMs = 1000L
    private val stream = MutableSharedFlow<LocalTelemetryEvent>(extraBufferCapacity = 8)
    private val source = object : LocalTelemetryStreamSource {
        override val sourceKind = kind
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

    @OptIn(InternalCoroutinesApi::class)
    @Test fun rep005_pausedSchedulerDoesNotPoll() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        var scheduledDelays = 0
        val observed = object : CoroutineDispatcher(), Delay by testDispatcher {
            override fun dispatch(context: CoroutineContext, block: Runnable) {
                testDispatcher.dispatch(context, block)
            }
            override fun scheduleResumeAfterDelay(timeMillis: Long, continuation: CancellableContinuation<Unit>) {
                scheduledDelays++
                testDispatcher.scheduleResumeAfterDelay(timeMillis, continuation)
            }
        }
        val provider = object : DispatcherProvider {
            override val main = observed
            override val io = observed
            override val default = observed
        }
        val stream = MutableSharedFlow<LocalTelemetryEvent>()
        val source = object : LocalTelemetryStreamSource {
            override val sourceKind = LocalTelemetrySourceKind.SYNTHETIC_REPLAY
            override fun openStream() = stream
            override fun close() = Unit
        }
        LocalMapRepository(source, provider, MonotonicClock { 0L }).use { repo ->
            repo.startSession()
            testScheduler.runCurrent()
            stream.emit(LocalTelemetryEvent.Connected())
            stream.emit(LocalTelemetryEvent.BytesChunk(HoslamTestFixtures.buildMapFrameBytes(1, 1, byteArrayOf(1))))
            testScheduler.runCurrent()
            assertEquals(1L, repo.state.value.mapCount)
            assertTrue(scheduledDelays > 0)
            repo.pauseReplay()
            testScheduler.runCurrent()
            val delaysAtPause = scheduledDelays
            testScheduler.advanceTimeBy(60000)
            testScheduler.runCurrent()
            assertEquals(SyntheticReplayPlaybackState.PAUSED, repo.state.value.replayState)
            assertEquals(delaysAtPause, scheduledDelays)
        }
    }

    @Test fun rep040_alreadyDispatchedCallbackCannotEnterRestartedGeneration() = runTest {
        val callbacks = mutableListOf<FlowCollector<LocalTelemetryEvent>>()
        val source = object : LocalTelemetryStreamSource {
            override val sourceKind = LocalTelemetrySourceKind.SYNTHETIC_REPLAY
            override fun openStream() = object : Flow<LocalTelemetryEvent> {
                override suspend fun collect(collector: FlowCollector<LocalTelemetryEvent>) {
                    callbacks.add(collector)
                    awaitCancellation()
                }
            }
            override fun close() = Unit
        }
        val provider = TestDispatcherProvider(StandardTestDispatcher(testScheduler))
        LocalMapRepository(source, provider, MonotonicClock { 0L }).use { repo ->
            repo.startSession()
            testScheduler.runCurrent()
            callbacks.single().emit(LocalTelemetryEvent.Connected())
            repo.restartReplay()
            testScheduler.runCurrent()
            assertEquals(2, callbacks.size)
            val restarted = repo.state.value
            callbacks.first().emit(LocalTelemetryEvent.Connected())
            assertEquals(restarted, repo.state.value)
            callbacks.last().emit(LocalTelemetryEvent.Connected())
            assertEquals(LocalMapConnectionState.WAITING_FOR_MAP, repo.state.value.connectionState)
        }
    }

    @Test fun concreteReplayResumesWithQueuedMapAndEof() {
        verifyPausedConcreteDelivery(loadFails = false)
    }

    @Test fun concreteReplayResumesWithTypedLoadFailure() {
        verifyPausedConcreteDelivery(loadFails = true)
    }

    @Test fun concreteReplayRetainsAlreadyDispatchedEofThroughPause() {
        val producer = TestCoroutineScheduler()
        val consumer = TestCoroutineScheduler()
        var reads = 0
        val frame = HoslamTestFixtures.buildMapFrameBytes(1, 1, byteArrayOf(13))
        val source = SyntheticReplayTelemetrySource(
            fixtureBytesProvider = { reads++; frame }, expectedSha256Hex = null,
            ioDispatcher = StandardTestDispatcher(producer), stepDelayMs = 0
        )
        LocalMapRepository(source, TestDispatcherProvider(StandardTestDispatcher(consumer)), MonotonicClock { 0L }).use { repo ->
            repo.startSession()
            consumer.runCurrent()
            producer.runCurrent()
            consumer.runCurrent()
            assertEquals(1L, repo.state.value.mapCount)
            producer.runCurrent()
            repo.pauseReplay()
            consumer.runCurrent()
            assertEquals(SyntheticReplayPlaybackState.PAUSED, repo.state.value.replayState)
            assertEquals(LocalMapTerminalReason.NONE, repo.state.value.terminalReason)
            repo.playOrResumeReplay()
            consumer.runCurrent()
            assertEquals(SyntheticReplayPlaybackState.COMPLETED, repo.state.value.replayState)
            assertEquals(LocalMapTerminalReason.REMOTE_EOF, repo.state.value.terminalReason)
            assertEquals(1L, repo.state.value.mapCount)
            assertEquals(1, reads)
        }
    }

    private fun verifyPausedConcreteDelivery(loadFails: Boolean) {
        val producer = TestCoroutineScheduler()
        val consumer = TestCoroutineScheduler()
        val frame = HoslamTestFixtures.buildMapFrameBytes(1, 1, byteArrayOf(13))
        var reads = 0
        val source = SyntheticReplayTelemetrySource(
            fixtureBytesProvider = {
                reads++
                if (loadFails) throw java.io.IOException()
                frame
            },
            expectedSha256Hex = null,
            ioDispatcher = StandardTestDispatcher(producer),
            stepDelayMs = 0
        )
        val provider = TestDispatcherProvider(StandardTestDispatcher(consumer))
        LocalMapRepository(source, provider, MonotonicClock { 0L }).use { repo ->
            repo.startSession()
            consumer.runCurrent()
            producer.runCurrent()
            repo.pauseReplay()
            consumer.runCurrent()
            assertEquals(1, reads)
            assertEquals(SyntheticReplayPlaybackState.PAUSED, repo.state.value.replayState)
            assertEquals(0L, repo.state.value.mapCount)
            repo.playOrResumeReplay()
            repeat(4) {
                producer.runCurrent()
                consumer.runCurrent()
            }
            assertEquals(1, reads)
            val state = repo.state.value
            if (loadFails) {
                assertEquals(LocalMapTerminalReason.ASSET_LOAD_FAILED, state.terminalReason)
                assertEquals(SyntheticReplayPlaybackState.FAILED, state.replayState)
            } else {
                assertEquals(1L, state.mapCount)
                assertEquals(LocalMapTerminalReason.REMOTE_EOF, state.terminalReason)
                assertEquals(SyntheticReplayPlaybackState.COMPLETED, state.replayState)
            }
        }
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

    private val aux = HoslamTestFixtures.buildValidFrame(HoslamFrameKind.AUX, ByteArray(4))
    private val trajectory = HoslamTestFixtures.buildValidFrame(HoslamFrameKind.TRAJECTORY, ByteArray(8))

    @Test fun rep006_rep040_restartResetsEveryActiveAndTerminalState() {
        val setups = listOf<ReplayClockFixture.() -> Unit>(
            { bytes(frame.copyOf(1)) }, { repo.pauseReplay() }, { refresh(10001) },
            { event(LocalTelemetryEvent.EndOfStream) }, { bytes(HoslamTestFixtures.loadResourceBytes("bad_checksum.bin")) }
        )
        for (setup in setups) ReplayClockFixture().use {
            it.mapped()
            it.bytes(aux + trajectory)
            it.advance(5)
            it.setup()
            val generation = it.state.sessionGeneration
            it.repo.restartReplay()
            assertTrue(it.state.sessionGeneration > generation)
            assertEquals(LocalMapConnectionState.CONNECTING, it.state.connectionState)
            assertEquals(SyntheticReplayPlaybackState.PLAYING, it.state.replayState)
            assertEquals(0L, it.state.sessionClockElapsedMs)
            assertEquals(0L, it.state.mapCount)
            assertEquals(0L, it.state.auxCount)
            assertEquals(0L, it.state.trajectoryCount)
            assertEquals(0L, it.state.mapAgeMs)
            assertFalse(it.state.mapViewAccepted)
            assertNull(it.state.currentSnapshot)
            it.scheduler.runCurrent()
            it.mapped()
            assertEquals(1L, it.state.mapCount)
        }
    }

    @Test fun rep007_rep039_staleEqualityAndRecovery() = ReplayClockFixture().use {
        it.mapped()
        it.refresh(9999)
        assertEquals(LocalMapConnectionState.STREAMING, it.state.connectionState)
        it.refresh(1)
        assertEquals(LocalMapConnectionState.STREAMING, it.state.connectionState)
        it.refresh(1)
        assertEquals(LocalMapConnectionState.STALE, it.state.connectionState)
        it.bytes(it.frame)
        assertEquals(LocalMapConnectionState.STREAMING, it.state.connectionState)
        assertEquals(0L, it.state.mapAgeMs)
        assertEquals(2L, it.state.mapCount)
    }

    @Test fun rep008_rep009_rep010_rep014_competingBytesAtExactDeadline() {
        fun checkBoundary(
            limit: Long, reason: LocalMapTerminalReason, acceptedMaps: Long,
            arrange: ReplayClockFixture.() -> ByteArray
        ) {
            for (atLimit in listOf(false, true)) ReplayClockFixture().use {
                val bytes = it.arrange()
                val snapshot = it.state.currentSnapshot
                it.advance(if (atLimit) limit else limit - 1)
                it.bytes(bytes)
                if (atLimit) {
                    assertEquals(reason, it.state.terminalReason)
                    assertSame(snapshot, it.state.currentSnapshot)
                    assertEquals(acceptedMaps - 1, it.state.mapCount)
                    val cap = reason == LocalMapTerminalReason.SESSION_LIMIT_REACHED
                    assertEquals(if (cap) LocalMapConnectionState.DISCONNECTED else LocalMapConnectionState.ERROR,
                        it.state.connectionState)
                    assertEquals(if (cap) SyntheticReplayPlaybackState.COMPLETED else SyntheticReplayPlaybackState.FAILED,
                        it.state.replayState)
                } else {
                    assertEquals(LocalMapConnectionState.STREAMING, it.state.connectionState)
                    assertEquals(acceptedMaps, it.state.mapCount)
                }
            }
        }
        checkBoundary(30000, LocalMapTerminalReason.FIRST_MAP_TIMEOUT, 1) { connected(); frame }
        checkBoundary(15000, LocalMapTerminalReason.IN_FRAME_TIMEOUT, 1) {
            connected()
            bytes(frame.copyOf(1))
            frame.copyOfRange(1, frame.size)
        }
        checkBoundary(180000, LocalMapTerminalReason.SESSION_LIMIT_REACHED, 2) { mapped(); frame }
    }

    @Test fun rep013_nonMapFramesNeverRenewFreshnessOrFirstMapBudget() {
        for (withMap in listOf(true, false)) ReplayClockFixture().use {
            it.connected()
            if (withMap) it.bytes(it.frame)
            it.advance(9999)
            it.bytes(aux)
            it.advance(1)
            it.bytes(aux + trajectory)
            assertEquals(2L, it.state.auxCount)
            assertEquals(1L, it.state.trajectoryCount)
            if (withMap) {
                it.refresh(1)
                assertEquals(LocalMapConnectionState.STALE, it.state.connectionState)
            } else {
                it.refresh(20000)
                assertEquals(LocalMapTerminalReason.FIRST_MAP_TIMEOUT, it.state.terminalReason)
            }
        }
    }

    @Test fun rep015_rep016_rep017_rep043_terminalSnapshotAndClockStayCommitted() {
        for (withMap in listOf(true, false)) for (malformed in listOf(true, false)) ReplayClockFixture().use {
            it.connected()
            if (withMap) it.bytes(it.frame) else it.bytes(aux + trajectory)
            val snapshot = it.state.currentSnapshot
            val elapsed = if (withMap) 40000L else 10000L
            it.advance(elapsed)
            if (malformed) {
                it.bytes(HoslamTestFixtures.loadResourceBytes("bad_checksum.bin"))
                assertEquals(LocalMapConnectionState.ERROR, it.state.connectionState)
                assertEquals(LocalCodecErrorCode.INVALID_CHECKSUM, it.state.codecErrorCode)
            } else {
                it.event(LocalTelemetryEvent.EndOfStream)
                assertEquals(LocalMapConnectionState.DISCONNECTED, it.state.connectionState)
                assertEquals(if (withMap) LocalMapTerminalReason.REMOTE_EOF else LocalMapTerminalReason.EOF_BEFORE_FIRST_MAP,
                    it.state.terminalReason)
            }
            assertEquals(if (withMap && !malformed) SyntheticReplayPlaybackState.COMPLETED else SyntheticReplayPlaybackState.FAILED,
                it.state.replayState)
            assertSame(snapshot, it.state.currentSnapshot)
            assertEquals(withMap, it.state.mapViewAccepted)
            assertFalse(it.state.isLive)
            val terminal = it.state
            assertEquals(elapsed, terminal.sessionClockElapsedMs)
            it.advance(600000, schedulerToo = true)
            it.repo.refreshClock()
            assertEquals(terminal, it.state)
        }
    }

    @Test fun rep038_firstMapTimeoutPrecedesCapAfterOnlyAuxAndTrajectory() = ReplayClockFixture().use {
        it.connected()
        it.bytes(aux + trajectory)
        it.refresh(180000)
        assertEquals(LocalMapTerminalReason.FIRST_MAP_TIMEOUT, it.state.terminalReason)
        assertEquals(LocalMapConnectionState.ERROR, it.state.connectionState)
        assertEquals(SyntheticReplayPlaybackState.FAILED, it.state.replayState)
        assertNull(it.state.currentSnapshot)
        assertFalse(it.state.mapViewAccepted)
    }

    @Test fun rep042_assetFailuresStayTypedAcrossClockJumps() {
        val scheduler = TestCoroutineScheduler()
        val dispatcher = StandardTestDispatcher(scheduler)
        for (missing in listOf(false, true)) {
            var now = 0L
            val source = SyntheticReplayTelemetrySource(
                fixtureBytesProvider = { if (missing) throw java.io.IOException() else byteArrayOf(1) },
                ioDispatcher = dispatcher
            )
            LocalMapRepository(source, TestDispatcherProvider(dispatcher), MonotonicClock { now }).use {
                it.startSession()
                scheduler.runCurrent()
                now = 30001
                it.refreshClock()
                assertEquals(LocalMapConnectionState.ERROR, it.state.value.connectionState)
                assertEquals(LocalMapTerminalReason.ASSET_LOAD_FAILED, it.state.value.terminalReason)
                assertEquals(SyntheticReplayPlaybackState.FAILED, it.state.value.replayState)
            }
        }
    }

    @Test fun rep046_connectedWhilePausedInstallsCapAtFrozenInstant() = ReplayClockFixture().use {
        it.repo.pauseReplay()
        it.connected()
        it.refresh(60000)
        assertEquals(LocalMapConnectionState.WAITING_FOR_MAP, it.state.connectionState)
        assertEquals(SyntheticReplayPlaybackState.PAUSED, it.state.replayState)
        assertEquals(0L, it.state.sessionClockElapsedMs)
        it.repo.playOrResumeReplay()
        it.bytes(it.frame)
        it.advance(180000, schedulerToo = true)
        assertEquals(LocalMapTerminalReason.SESSION_LIMIT_REACHED, it.state.terminalReason)
    }

    @Test fun rep032_replayCommandsNeverResolveOtherTransports() {
        val scheduler = TestCoroutineScheduler()
        val dispatcher = StandardTestDispatcher(scheduler)
        var corrupt = false
        var lanCollections = 0
        val source = object : LocalTelemetryStreamSource, LocalLiveLanCapability {
            override val sourceKind = LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY
            override fun openStream() = kotlinx.coroutines.flow.flow<LocalTelemetryEvent> { lanCollections++ }
            override fun close() = Unit
            override fun currentTargetPort() = 9999
            override fun validateTargetHost(host: String): String? = null
            override fun setTargetHost(host: String) = Unit
            override fun createSyntheticFallbackReplaySource() = SyntheticReplayTelemetrySource(
                fixtureBytesProvider = {
                    HoslamTestFixtures.loadResourceBytes(if (corrupt) "bad_checksum.bin" else "valid_mixed.bin")
                },
                expectedSha256Hex = null,
                ioDispatcher = dispatcher
            )
        }
        val resolutions = mutableListOf<AppContainerDependency>()
        var simulatorRequests = 0
        OfflineAppContainer(dispatcherProvider = TestDispatcherProvider(dispatcher),
            clock = MonotonicClock { 0L }, localStreamSourceOverride = source,
            robotTransportProvider = { simulatorRequests++; error("Unexpected simulator request") },
            dependencyResolutionObserver = { resolutions.add(it) }).use { container ->
            val repo = container.localMapRepository
            repo.playOrResumeReplay()
            scheduler.runCurrent()
            repo.pauseReplay()
            scheduler.advanceTimeBy(1000)
            repo.playOrResumeReplay()
            scheduler.advanceUntilIdle()
            assertEquals(SyntheticReplayPlaybackState.COMPLETED, repo.state.value.replayState)
            corrupt = true
            repo.restartReplay()
            scheduler.advanceUntilIdle()
            assertEquals(SyntheticReplayPlaybackState.FAILED, repo.state.value.replayState)
            assertEquals(0, simulatorRequests)
            assertEquals(0, lanCollections)
            assertEquals(setOf(AppContainerDependency.LOCAL_MAP_REPOSITORY, AppContainerDependency.LOCAL_TELEMETRY_SOURCE),
                resolutions.toSet())
        }
    }
}
