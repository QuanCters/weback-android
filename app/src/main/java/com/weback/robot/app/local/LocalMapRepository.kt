package com.weback.robot.app.local

import com.weback.robot.app.local.storage.LocalSnapshotDeleteResult
import com.weback.robot.app.local.storage.LocalSnapshotListResult
import com.weback.robot.app.local.storage.LocalSnapshotLoadResult
import com.weback.robot.app.local.storage.LocalSnapshotSaveResult
import com.weback.robot.app.local.storage.LocalSnapshotStore
import com.weback.robot.app.local.storage.SafLocalOnlyUnavailable
import com.weback.robot.app.local.storage.WbmapProvenance
import com.weback.robot.app.local.storage.WbmapSnapshot
import com.weback.robot.core.DefaultDispatcherProvider
import com.weback.robot.core.DispatcherProvider
import com.weback.robot.core.MonotonicClock
import com.weback.robot.core.SystemMonotonicClock
import com.weback.robot.domain.map.HoslamFrame
import com.weback.robot.domain.map.HoslamFrameKind
import com.weback.robot.domain.map.LocalCodecError
import com.weback.robot.domain.map.RasterSnapshot
import com.weback.robot.domain.map.RawHoslamFrame
import com.weback.robot.protocol.local.LocalStreamFailureCode
import com.weback.robot.protocol.local.LocalTelemetryEvent
import com.weback.robot.protocol.local.LocalTelemetrySourceKind
import com.weback.robot.protocol.local.LocalTelemetryStreamSource
import com.weback.robot.protocol.local.SyntheticReplayTelemetrySource
import com.weback.robot.protocol.local.codec.HoslamDecodeResult
import com.weback.robot.protocol.local.codec.HoslamFeedResult
import com.weback.robot.protocol.local.codec.HoslamFinishResult
import com.weback.robot.protocol.local.codec.HoslamFrameDecoder
import com.weback.robot.protocol.local.codec.HoslamStreamFramer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Single-source-of-truth lifecycle FSM, generation fencing, monotonic timeout tracker, and
 * conflated latest-frame owner for local read-only HOSLAM telemetry (`design.md` §3.1).
 *
 * Holds zero simulator/cloud gateway references and performs zero automatic fallback (`AC-501.3`).
 */
class LocalMapRepository(
    private val streamSource: LocalTelemetryStreamSource,
    private val dispatcherProvider: DispatcherProvider = DefaultDispatcherProvider(),
    private val clock: MonotonicClock = SystemMonotonicClock,
    private val diagnosticLogger: LocalDiagnosticSink = LocalDiagnosticLogger(),
    private val framerFactory: () -> HoslamStreamFramer = { HoslamStreamFramer() },
    private val decoderFactory: () -> HoslamFrameDecoder = { HoslamFrameDecoder() },
    private val snapshotStore: LocalSnapshotStore? = null
) : AutoCloseable {

    private val stateLock = Any()
    private val scope = CoroutineScope(SupervisorJob() + dispatcherProvider.default)

    private val primarySource: LocalTelemetryStreamSource = streamSource
    private var activeSource: LocalTelemetryStreamSource = streamSource
    private val liveCapability: LocalLiveLanCapability? = streamSource as? LocalLiveLanCapability
    private var cachedSyntheticReplaySource: LocalTelemetryStreamSource? = null
    private val supportsLiveLanFlag: Boolean =
        (streamSource is LocalLiveLanCapability) ||
            (streamSource.sourceKind == LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY)

    private val _state = MutableStateFlow(
        LocalMapRepositoryState(
            sourceKind = streamSource.sourceKind,
            supportsLiveLan = supportsLiveLanFlag
        )
    )
    val state: StateFlow<LocalMapRepositoryState> = _state.asStateFlow()

    private var activeGenerationId: Long = 0L
    private var frameGenerationCounter: Long = 0L
    private var lastMapSessionTimeMs: Long? = null
    private var generationClock: MonotonicClock = clock
    private var sessionStartedElapsedMs: Long = 0L
    private var connectDeadlineStartedElapsedMs: Long? = null
    private var connectedElapsedMs: Long? = null
    private var partialFrameStartedElapsedMs: Long? = null
    private var activeFramer: HoslamStreamFramer = framerFactory()
    private var activeDecoder: HoslamFrameDecoder = decoderFactory()

    private var collectionJob: Job? = null
    private var connectTimeoutJob: Job? = null
    private var firstMapJob: Job? = null
    private var staleJob: Job? = null
    private var inFrameJob: Job? = null
    private var sessionCapJob: Job? = null

    private var closed: Boolean = false

    val diagnosticSink: LocalDiagnosticSink
        get() = diagnosticLogger

    /** Serializes a prepared diagnostic clipboard write with session transitions. */
    internal fun withDiagnosticGeneration(generation: Long, deliver: () -> Unit): Boolean =
        synchronized(stateLock) {
            if (closed || _state.value.sessionGeneration != generation) return@synchronized false
            deliver()
            true
        }

    fun validateTargetHost(host: String): String? = liveCapability?.validateTargetHost(host)

    fun currentTargetPort(): Int = liveCapability?.currentTargetPort() ?: DEFAULT_LIVE_PORT

    fun updateTargetHost(host: String) {
        synchronized(stateLock) {
            if (closed) return
            liveCapability?.setTargetHost(host)
            if (activeSource.sourceKind != LocalTelemetrySourceKind.SYNTHETIC_REPLAY &&
                _state.value.connectionState != LocalMapConnectionState.IDLE
            ) {
                transitionToIdleLocked(LocalMapTerminalReason.USER_STOPPED)
            }
        }
    }

    fun startLiveSession(targetHost: String? = null) {
        synchronized(stateLock) {
            if (closed || _state.value.mapProvenance == LocalMapProvenance.IMPORTED_OFFLINE_SNAPSHOT) return
            if (targetHost != null) {
                liveCapability?.setTargetHost(targetHost)
            }
            if (activeSource !== primarySource) {
                if (_state.value.connectionState != LocalMapConnectionState.IDLE) {
                    transitionToIdleLocked(LocalMapTerminalReason.USER_STOPPED)
                }
                activeSource = primarySource
            }
            startSessionWithActiveSourceLocked()
        }
    }

    fun selectLiveLan() {
        synchronized(stateLock) {
            if (closed || !supportsLiveLanFlag) return
            if (_state.value.connectionState != LocalMapConnectionState.IDLE) {
                transitionToIdleLocked(LocalMapTerminalReason.USER_STOPPED)
            }
            activeSource = primarySource
            _state.value = LocalMapRepositoryState(
                sourceKind = activeSource.sourceKind,
                connectionState = LocalMapConnectionState.IDLE,
                sessionGeneration = activeGenerationId,
                supportsLiveLan = supportsLiveLanFlag,
                mapProvenance = LocalMapProvenance.STREAM_SOURCE,
                importedSnapshotId = null
            )
        }
    }

    fun selectSyntheticReplay() {
        synchronized(stateLock) {
            if (closed || liveCapability == null) return
            if (activeSource.sourceKind == LocalTelemetrySourceKind.SYNTHETIC_REPLAY &&
                _state.value.mapProvenance != LocalMapProvenance.IMPORTED_OFFLINE_SNAPSHOT
            ) {
                return
            }
            if (_state.value.connectionState != LocalMapConnectionState.IDLE) {
                transitionToIdleLocked(LocalMapTerminalReason.USER_STOPPED)
            }
            activeSource = obtainSyntheticReplaySourceLocked()
            _state.value = LocalMapRepositoryState(
                sourceKind = LocalTelemetrySourceKind.SYNTHETIC_REPLAY,
                connectionState = LocalMapConnectionState.IDLE,
                sessionGeneration = activeGenerationId,
                supportsLiveLan = supportsLiveLanFlag,
                mapProvenance = LocalMapProvenance.STREAM_SOURCE,
                importedSnapshotId = null
            )
        }
    }

    fun startSession() {
        synchronized(stateLock) {
            if (closed || _state.value.mapProvenance == LocalMapProvenance.IMPORTED_OFFLINE_SNAPSHOT) return
            startSessionWithActiveSourceLocked()
        }
    }

    private fun startSessionWithActiveSourceLocked() {
        val wasActive = _state.value.connectionState.isActiveSessionState()
        val sourceToCollect = activeSource
        val startedGen = ++activeGenerationId
        cancelAllJobsLocked()
        if (wasActive) {
            closeActiveLiveSourceLocked()
        }
        activeFramer = framerFactory()
        activeDecoder = decoderFactory()
        lastMapSessionTimeMs = null
        generationClock = when (sourceToCollect.sourceKind) {
            LocalTelemetrySourceKind.SYNTHETIC_REPLAY -> ReplayPlaybackClock(clock)
            LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY -> clock
        }
        sessionStartedElapsedMs = if (generationClock is ReplayPlaybackClock) 0L else clock.elapsedMs()
        connectDeadlineStartedElapsedMs = if (sourceToCollect.sourceKind == LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY) {
            sessionStartedElapsedMs
        } else {
            null
        }
        connectedElapsedMs = null
        partialFrameStartedElapsedMs = null
        if (sourceToCollect is SyntheticReplayTelemetrySource) {
            sourceToCollect.resetPauseForReplay()
        }
        val nextReplay = if (sourceToCollect.sourceKind == LocalTelemetrySourceKind.SYNTHETIC_REPLAY) {
            SyntheticReplayPlaybackState.PLAYING
        } else {
            SyntheticReplayPlaybackState.IDLE
        }
        val next = LocalMapRepositoryState(
            sourceKind = sourceToCollect.sourceKind,
            connectionState = LocalMapConnectionState.CONNECTING,
            replayState = nextReplay,
            sessionGeneration = startedGen,
            supportsLiveLan = supportsLiveLanFlag
        )
        _state.value = next
        logLocked(LocalDiagnosticCategory.SESSION_START, next)

        if (sourceToCollect.sourceKind == LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY) {
            val startedAt = sessionStartedElapsedMs
            connectTimeoutJob = scope.launch {
                waitAndFireConnectTimeout(startedGen, startedAt)
            }
        }
        collectionJob = scope.launch {
            val stream = sourceToCollect.openStream()
            if (sourceToCollect is SyntheticReplayTelemetrySource) {
                stream.buffer(0).collect { event -> deliverFixtureEvent(startedGen, event) }
            } else {
                stream.collect { event -> handleStreamEvent(startedGen, event) }
            }
        }
    }

    fun playOrResumeReplay() {
        synchronized(stateLock) {
            if (closed || _state.value.mapProvenance == LocalMapProvenance.IMPORTED_OFFLINE_SNAPSHOT) return
            if (activeSource.sourceKind != LocalTelemetrySourceKind.SYNTHETIC_REPLAY) {
                if (liveCapability == null) return
                if (_state.value.connectionState != LocalMapConnectionState.IDLE) {
                    transitionToIdleLocked(LocalMapTerminalReason.USER_STOPPED)
                }
                activeSource = obtainSyntheticReplaySourceLocked()
            }
            val current = _state.value
            if (current.sourceKind == LocalTelemetrySourceKind.SYNTHETIC_REPLAY &&
                current.replayState == SyntheticReplayPlaybackState.PAUSED &&
                current.connectionState.isActiveSessionState()
            ) {
                (generationClock as ReplayPlaybackClock).resume()
                val nowMs = generationClock.elapsedMs()
                if (evaluateDueDeadlinesLocked(activeGenerationId, nowMs)) return
                val resumed = current.copy(replayState = SyntheticReplayPlaybackState.PLAYING)
                _state.value = resumed
                logLocked(LocalDiagnosticCategory.REPLAY_RESUMED, resumed)
                armReplayWatchdogsLocked(activeGenerationId)
                (activeSource as? SyntheticReplayTelemetrySource)?.resume()
            } else if (current.replayState != SyntheticReplayPlaybackState.PLAYING) {
                startSessionWithActiveSourceLocked()
            }
        }
    }

    fun pauseReplay() {
        synchronized(stateLock) {
            if (closed || activeSource.sourceKind != LocalTelemetrySourceKind.SYNTHETIC_REPLAY) {
                return
            }
            pauseReplayLocked()
        }
    }

    private fun pauseReplayLocked() {
        val current = _state.value
        if (current.replayState != SyntheticReplayPlaybackState.PLAYING ||
            !current.connectionState.isActiveSessionState()) return
        val playback = generationClock as ReplayPlaybackClock
        val nowMs = playback.elapsedMs()
        if (evaluateDueDeadlinesLocked(activeGenerationId, nowMs)) return
        playback.freeze()
        cancelWatchdogJobsLocked()
        (activeSource as? SyntheticReplayTelemetrySource)?.pause()
        val paused = current.copy(
            replayState = SyntheticReplayPlaybackState.PAUSED,
            mapAgeMs = currentMapAgeMsLocked(nowMs),
            sessionClockElapsedMs = nowMs
        )
        _state.value = paused
        logLocked(LocalDiagnosticCategory.REPLAY_PAUSED, paused)
    }

    private fun armReplayWatchdogsLocked(gen: Long) {
        val current = _state.value
        connectedElapsedMs?.let { connected ->
            sessionCapJob = scope.launch { waitAndFireSessionCap(gen, connected) }
            if (current.connectionState == LocalMapConnectionState.WAITING_FOR_MAP) {
                firstMapJob = scope.launch { waitAndFireFirstMapTimeout(gen, connected) }
            }
        }
        partialFrameStartedElapsedMs?.let { partial ->
            inFrameJob = scope.launch { waitAndFireInFrameTimeout(gen, partial) }
        }
        if (current.connectionState == LocalMapConnectionState.STREAMING) {
            staleJob = scope.launch { monitorStaleness(gen) }
        }
    }

    fun restartReplay() {
        synchronized(stateLock) {
            if (closed || _state.value.mapProvenance == LocalMapProvenance.IMPORTED_OFFLINE_SNAPSHOT) return
            if (activeSource.sourceKind != LocalTelemetrySourceKind.SYNTHETIC_REPLAY) {
                if (liveCapability == null) return
                if (_state.value.connectionState != LocalMapConnectionState.IDLE) {
                    transitionToIdleLocked(LocalMapTerminalReason.USER_STOPPED)
                }
                activeSource = obtainSyntheticReplaySourceLocked()
            }
            logLocked(LocalDiagnosticCategory.REPLAY_RESTARTED, _state.value)
            startSessionWithActiveSourceLocked()
        }
    }

    fun stopSession() {
        synchronized(stateLock) {
            if (closed) return
            transitionToIdleLocked(LocalMapTerminalReason.USER_STOPPED)
        }
    }

    fun onScreenExit() {
        synchronized(stateLock) {
            if (closed || _state.value.mapProvenance == LocalMapProvenance.IMPORTED_OFFLINE_SNAPSHOT) return
            if (activeSource.sourceKind == LocalTelemetrySourceKind.SYNTHETIC_REPLAY) {
                pauseReplayLocked()
                return
            }
            if (_state.value.connectionState != LocalMapConnectionState.IDLE) {
                transitionToIdleLocked(LocalMapTerminalReason.USER_STOPPED)
            }
        }
    }

    fun onLifecycleBackground() {
        synchronized(stateLock) {
            if (closed || _state.value.mapProvenance == LocalMapProvenance.IMPORTED_OFFLINE_SNAPSHOT) return
            val current = _state.value
            if (current.connectionState == LocalMapConnectionState.IDLE) return
            if (activeSource.sourceKind == LocalTelemetrySourceKind.SYNTHETIC_REPLAY) {
                pauseReplayLocked()
                return
            }
            disconnectAndClearSnapshotLocked(LocalMapTerminalReason.BACKGROUNDED)
        }
    }

    fun onConfigurationChanged() {
        synchronized(stateLock) {
            if (closed || _state.value.mapProvenance == LocalMapProvenance.IMPORTED_OFFLINE_SNAPSHOT) return
            val current = _state.value
            if (current.connectionState == LocalMapConnectionState.IDLE) return
            if (activeSource.sourceKind == LocalTelemetrySourceKind.SYNTHETIC_REPLAY) {
                return
            }
            disconnectAndClearSnapshotLocked(LocalMapTerminalReason.CONFIG_CHANGE_RECONNECT_REQUIRED)
        }
    }

    fun saveCurrentSnapshot(
        snapshotId: String,
        userConsentedSave: Boolean,
        capturedEpochMs: Long = clock.elapsedMs()
    ): LocalSnapshotSaveResult {
        if (!userConsentedSave) {
            return LocalSnapshotSaveResult.ConsentRequired
        }
        val store = snapshotStore ?: return LocalSnapshotSaveResult.IoFailure("SNAPSHOT_STORE_UNAVAILABLE")
        val document = synchronized(stateLock) {
            if (closed) return LocalSnapshotSaveResult.IoFailure("REPOSITORY_CLOSED")
            val current = _state.value
            val snapshot = current.currentSnapshot ?: return LocalSnapshotSaveResult.NoActiveSnapshot
            val provenance = when {
                current.mapProvenance == LocalMapProvenance.IMPORTED_OFFLINE_SNAPSHOT ->
                    WbmapProvenance.IMPORTED_OFFLINE_SNAPSHOT
                current.sourceKind == LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY ->
                    WbmapProvenance.LIVE_LAN_READ_ONLY
                else -> WbmapProvenance.SYNTHETIC_REPLAY
            }
            WbmapSnapshot(
                width = snapshot.width,
                height = snapshot.height,
                pixels = snapshot.copyPixels(),
                provenance = provenance,
                capturedEpochMs = capturedEpochMs
            )
        }
        return store.save(snapshotId = snapshotId, snapshot = document, userConsentedSave = true)
    }

    fun listSavedSnapshots(): LocalSnapshotListResult =
        snapshotStore?.list() ?: LocalSnapshotListResult.IoFailure("SNAPSHOT_STORE_UNAVAILABLE")

    fun loadImportedSnapshot(snapshotId: String): LocalSnapshotLoadResult {
        val store = snapshotStore ?: return LocalSnapshotLoadResult.IoFailure("SNAPSHOT_STORE_UNAVAILABLE")
        val loaded = store.load(snapshotId)
        val doc = when (loaded) {
            is LocalSnapshotLoadResult.Loaded -> loaded.snapshot
            else -> return loaded
        }
        val pixelCount = doc.width.toLong() * doc.height.toLong()
        if (doc.width > RasterSnapshot.MAX_DIMENSION ||
            doc.height > RasterSnapshot.MAX_DIMENSION ||
            pixelCount > RasterSnapshot.MAX_PIXEL_COUNT.toLong()
        ) {
            return LocalSnapshotLoadResult.ViewerRasterLimitExceeded(
                width = doc.width,
                height = doc.height,
                maxDimension = RasterSnapshot.MAX_DIMENSION,
                maxPixelCount = RasterSnapshot.MAX_PIXEL_COUNT
            )
        }
        synchronized(stateLock) {
            if (closed) return LocalSnapshotLoadResult.IoFailure("REPOSITORY_CLOSED")
            val wasActive = _state.value.connectionState.isActiveSessionState()
            activeGenerationId++
            val nextFrameGen = ++frameGenerationCounter
            val raster = RasterSnapshot(
                width = doc.width,
                height = doc.height,
                pixels = doc.copyPixels(),
                opaqueMetadata = ByteArray(RasterSnapshot.OPAQUE_METADATA_BYTES),
                frameGeneration = nextFrameGen
            )
            cancelAllJobsLocked()
            if (wasActive) {
                closeActiveLiveSourceLocked()
            }
            clearDeadlineAnchorsLocked()
            activeFramer = framerFactory()
            lastMapSessionTimeMs = null
            _state.value = LocalMapRepositoryState(
                sourceKind = activeSource.sourceKind,
                connectionState = LocalMapConnectionState.IDLE,
                terminalReason = LocalMapTerminalReason.NONE,
                replayState = SyntheticReplayPlaybackState.IDLE,
                currentSnapshot = raster,
                frameGeneration = nextFrameGen,
                sessionGeneration = activeGenerationId,
                mapCount = 1L,
                auxCount = 0L,
                trajectoryCount = 0L,
                lastValidMapElapsedMs = null,
                mapAgeMs = 0L,
                mapViewAccepted = true,
                supportsLiveLan = supportsLiveLanFlag,
                mapProvenance = LocalMapProvenance.IMPORTED_OFFLINE_SNAPSHOT,
                importedSnapshotId = snapshotId
            )
        }
        return loaded
    }

    fun deleteSavedSnapshot(snapshotId: String): LocalSnapshotDeleteResult =
        snapshotStore?.delete(snapshotId) ?: LocalSnapshotDeleteResult.DeleteFailed(
            fileDeleted = false,
            keyCleanupSucceeded = false
        )

    fun clearImportedSnapshot() {
        synchronized(stateLock) {
            if (closed || _state.value.mapProvenance != LocalMapProvenance.IMPORTED_OFFLINE_SNAPSHOT) return
            activeGenerationId++
            _state.value = LocalMapRepositoryState(
                sourceKind = activeSource.sourceKind,
                connectionState = LocalMapConnectionState.IDLE,
                terminalReason = LocalMapTerminalReason.NONE,
                replayState = SyntheticReplayPlaybackState.IDLE,
                currentSnapshot = null,
                frameGeneration = 0L,
                sessionGeneration = activeGenerationId,
                mapCount = 0L,
                auxCount = 0L,
                trajectoryCount = 0L,
                lastValidMapElapsedMs = null,
                mapAgeMs = 0L,
                mapViewAccepted = false,
                supportsLiveLan = supportsLiveLanFlag,
                mapProvenance = LocalMapProvenance.STREAM_SOURCE,
                importedSnapshotId = null
            )
        }
    }

    fun safExportStatus(): SafLocalOnlyUnavailable =
        snapshotStore?.safAvailability() ?: SafLocalOnlyUnavailable()

    fun refreshClock() {
        synchronized(stateLock) {
            if (closed) return
            val currentGen = _state.value.sessionGeneration
            val current = _state.value
            if (!current.connectionState.isActiveSessionState() || current.replayState == SyntheticReplayPlaybackState.PAUSED) return
            val nowMs = generationClock.elapsedMs()
            if (evaluateDueDeadlinesLocked(currentGen, nowMs)) return
            updateMapAgeAndStalenessLocked(currentGen, nowMs)
        }
    }

    override fun close() {
        synchronized(stateLock) {
            if (closed) return
            closed = true
            transitionToIdleLocked(LocalMapTerminalReason.USER_STOPPED)
            primarySource.close()
            cachedSyntheticReplaySource?.close()
        }
        scope.cancel()
    }

    private fun obtainSyntheticReplaySourceLocked(): LocalTelemetryStreamSource {
        cachedSyntheticReplaySource?.let { return it }
        val created = liveCapability?.createSyntheticFallbackReplaySource()
            ?: SyntheticReplayTelemetrySource(fixtureBytesProvider = { byteArrayOf() }, expectedSha256Hex = null)
        cachedSyntheticReplaySource = created
        return created
    }

    private fun closeActiveLiveSourceLocked() {
        if (activeSource.sourceKind != LocalTelemetrySourceKind.SYNTHETIC_REPLAY) {
            activeSource.close()
        }
    }

    private suspend fun deliverFixtureEvent(generation: Long, event: LocalTelemetryEvent) {
        while (true) {
            synchronized(stateLock) {
                if (closed || generation != activeGenerationId) return
                if (event is LocalTelemetryEvent.Connected ||
                    _state.value.replayState != SyntheticReplayPlaybackState.PAUSED
                ) {
                    handleStreamEvent(generation, event)
                    return
                }
            }
            state.first { it.sessionGeneration != generation || it.replayState != SyntheticReplayPlaybackState.PAUSED }
        }
    }

    private fun handleStreamEvent(expectedGen: Long, event: LocalTelemetryEvent) {
        synchronized(stateLock) {
            if (closed || expectedGen != activeGenerationId) return
            if (_state.value.replayState == SyntheticReplayPlaybackState.PAUSED && event !is LocalTelemetryEvent.Connected) return
            val nowMs = generationClock.elapsedMs()
            if (evaluateDueDeadlinesLocked(expectedGen, nowMs)) return
            when (event) {
                is LocalTelemetryEvent.Connected -> {
                    connectTimeoutJob?.cancel()
                    connectTimeoutJob = null
                    connectDeadlineStartedElapsedMs = null
                    val current = _state.value
                    if (current.connectionState == LocalMapConnectionState.CONNECTING) {
                        if (!event.peerVerified) {
                            handleStreamFailureLocked(LocalStreamFailureCode.TRUST_REJECTED, nowMs)
                            return
                        }
                        connectedElapsedMs = nowMs
                        val waiting = current.copy(
                            sessionClockElapsedMs = elapsedSessionMs(nowMs),
                            connectionState = LocalMapConnectionState.WAITING_FOR_MAP,
                            terminalReason = LocalMapTerminalReason.NONE,
                            streamErrorCode = null
                        )
                        _state.value = waiting
                        logLocked(LocalDiagnosticCategory.SOURCE_CONNECTED, waiting)
                        if (waiting.replayState == SyntheticReplayPlaybackState.PAUSED) return
                        firstMapJob?.cancel()
                        firstMapJob = scope.launch {
                            waitAndFireFirstMapTimeout(expectedGen, nowMs)
                        }
                        sessionCapJob?.cancel()
                        sessionCapJob = scope.launch {
                            waitAndFireSessionCap(expectedGen, nowMs)
                        }
                    }
                }

                is LocalTelemetryEvent.BytesChunk -> {
                    handleBytesChunkLocked(expectedGen, event.copyBytes(), nowMs)
                }

                LocalTelemetryEvent.EndOfStream -> {
                    handleEndOfStreamLocked(expectedGen, nowMs)
                }

                is LocalTelemetryEvent.StreamFailure -> {
                    handleStreamFailureLocked(event.errorCode, nowMs)
                }
            }
        }
    }

    private fun handleBytesChunkLocked(expectedGen: Long, bytes: ByteArray, nowMs: Long) {
        val currentBefore = _state.value
        if (!currentBefore.connectionState.isActiveSessionState()) return

        when (val feedResult = activeFramer.feed(bytes)) {
            is HoslamFeedResult.Frames -> {
                for (rawFrame in feedResult.frames) {
                    if (!processDecodedFrameLocked(expectedGen, rawFrame, nowMs)) {
                        return
                    }
                }
                evaluatePartialFrameDeadlineLocked(expectedGen, nowMs)
                updateMapAgeAndStalenessLocked(expectedGen, nowMs)
            }

            is HoslamFeedResult.Failed -> {
                for (rawFrame in feedResult.validFramesBeforeFailure) {
                    if (!processDecodedFrameLocked(expectedGen, rawFrame, nowMs)) {
                        return
                    }
                }
                transitionToCodecErrorLocked(feedResult.error, nowMs)
            }
        }
    }

    private fun processDecodedFrameLocked(
        expectedGen: Long,
        rawFrame: RawHoslamFrame,
        nowMs: Long
    ): Boolean {
        val current = _state.value
        val candidateGeneration = frameGenerationCounter + 1L
        return when (val decoded = activeDecoder.decode(rawFrame, candidateGeneration)) {
            is HoslamDecodeResult.Failed -> {
                transitionToCodecErrorLocked(decoded.error, nowMs)
                false
            }

            is HoslamDecodeResult.Decoded -> {
                // Any previously accumulated partial frame just completed; clear its deadline so
                // evaluatePartialFrameDeadlineLocked anchors any trailing bytes to the new frame.
                partialFrameStartedElapsedMs = null
                inFrameJob?.cancel()
                inFrameJob = null
                when (val frame = decoded.frame) {
                    is HoslamFrame.Map -> {
                        frameGenerationCounter = candidateGeneration
                        firstMapJob?.cancel()
                        firstMapJob = null

                        lastMapSessionTimeMs = nowMs
                        val wasStale = current.connectionState == LocalMapConnectionState.STALE
                        val nextState = current.copy(
                            sessionClockElapsedMs = elapsedSessionMs(nowMs),
                            connectionState = LocalMapConnectionState.STREAMING,
                            terminalReason = LocalMapTerminalReason.NONE,
                            codecError = null,
                            codecErrorCode = LocalCodecErrorCode.NONE,
                            streamErrorCode = null,
                            currentSnapshot = frame.snapshot,
                            frameGeneration = frame.snapshot.frameGeneration,
                            mapCount = current.mapCount + 1L,
                            lastValidMapElapsedMs = if (generationClock is ReplayPlaybackClock) clock.elapsedMs() else nowMs,
                            mapAgeMs = 0L,
                            mapViewAccepted = true
                        )
                        _state.value = nextState
                        if (wasStale) {
                            logLocked(LocalDiagnosticCategory.STALE_RECOVERED, nextState)
                        }
                        logLocked(
                            category = LocalDiagnosticCategory.MAP_DECODED,
                            snapshot = nextState,
                            kind = HoslamFrameKind.MAP,
                            offset = frame.frameStartOffset,
                            width = frame.snapshot.width,
                            height = frame.snapshot.height
                        )
                        staleJob?.cancel()
                        staleJob = scope.launch {
                            monitorStaleness(expectedGen)
                        }
                    }

                    is HoslamFrame.Aux -> {
                        // Increment auxCount ONLY; NEVER update lastValidMapElapsedMs or clear STALE.
                        val ageMs = currentMapAgeMsLocked(nowMs)
                        val nextState = current.copy(
                            auxCount = current.auxCount + 1L,
                            sessionClockElapsedMs = elapsedSessionMs(nowMs),
                            mapAgeMs = ageMs
                        )
                        _state.value = nextState
                        logLocked(
                            category = LocalDiagnosticCategory.AUX_COUNTED,
                            snapshot = nextState,
                            kind = HoslamFrameKind.AUX,
                            offset = frame.frameStartOffset
                        )
                    }

                    is HoslamFrame.Trajectory -> {
                        // Increment trajectoryCount ONLY; NEVER update lastValidMapElapsedMs or clear STALE.
                        val ageMs = currentMapAgeMsLocked(nowMs)
                        val nextState = current.copy(
                            trajectoryCount = current.trajectoryCount + 1L,
                            sessionClockElapsedMs = elapsedSessionMs(nowMs),
                            mapAgeMs = ageMs
                        )
                        _state.value = nextState
                        logLocked(
                            category = LocalDiagnosticCategory.TRAJ_COUNTED,
                            snapshot = nextState,
                            kind = HoslamFrameKind.TRAJECTORY,
                            offset = frame.frameStartOffset
                        )
                    }
                }
                true
            }
        }
    }

    private fun evaluatePartialFrameDeadlineLocked(expectedGen: Long, nowMs: Long) {
        val current = _state.value
        if (!current.connectionState.isActiveSessionState()) return

        val hasPartialBytes = activeFramer.bufferedHeaderByteCount > 0 ||
            activeFramer.activeFrameBufferCapacity > 0
        if (!hasPartialBytes) {
            partialFrameStartedElapsedMs = null
            inFrameJob?.cancel()
            inFrameJob = null
        } else if (partialFrameStartedElapsedMs == null) {
            val startedAt = nowMs
            partialFrameStartedElapsedMs = startedAt
            inFrameJob?.cancel()
            inFrameJob = scope.launch {
                waitAndFireInFrameTimeout(expectedGen, startedAt)
            }
        }
    }

    private fun handleEndOfStreamLocked(expectedGen: Long, nowMs: Long) {
        if (expectedGen != activeGenerationId) return
        val current = _state.value
        if (!current.connectionState.isActiveSessionState()) return

        cancelWatchdogJobsLocked()
        when (val finishResult = activeFramer.finish()) {
            is HoslamFinishResult.Failed -> {
                transitionToCodecErrorLocked(finishResult.error, nowMs)
            }

            is HoslamFinishResult.EndOfStream -> {
                closeActiveLiveSourceLocked()
                clearDeadlineAnchorsLocked()
                val hasAcceptedMap = current.mapCount > 0L && current.currentSnapshot != null
                val reason = if (hasAcceptedMap) {
                    LocalMapTerminalReason.REMOTE_EOF
                } else {
                    LocalMapTerminalReason.EOF_BEFORE_FIRST_MAP
                }
                val replayState = if (current.sourceKind == LocalTelemetrySourceKind.SYNTHETIC_REPLAY) {
                    if (hasAcceptedMap) {
                        SyntheticReplayPlaybackState.COMPLETED
                    } else {
                        SyntheticReplayPlaybackState.FAILED
                    }
                } else {
                    SyntheticReplayPlaybackState.IDLE
                }
                val next = current.copy(
                    sessionClockElapsedMs = elapsedSessionMs(nowMs),
                    connectionState = LocalMapConnectionState.DISCONNECTED,
                    terminalReason = reason,
                    replayState = replayState,
                    currentSnapshot = if (hasAcceptedMap) current.currentSnapshot else null,
                    mapAgeMs = currentMapAgeMsLocked(nowMs),
                    mapViewAccepted = hasAcceptedMap
                )
                _state.value = next
                logLocked(LocalDiagnosticCategory.SESSION_DISCONNECTED, next)
            }
        }
    }

    private fun handleStreamFailureLocked(errorCode: LocalStreamFailureCode, nowMs: Long) {
        val current = _state.value
        if (!current.connectionState.isActiveSessionState()) {
            return
        }
        cancelAllJobsLocked()
        closeActiveLiveSourceLocked()
        clearDeadlineAnchorsLocked()
        val hasPriorMap = current.mapCount > 0L && current.currentSnapshot != null
        val reason = when (errorCode) {
            LocalStreamFailureCode.ASSET_LOAD_FAILED -> LocalMapTerminalReason.ASSET_LOAD_FAILED
            LocalStreamFailureCode.TRUST_REJECTED -> LocalMapTerminalReason.TRUST_REJECTED
            LocalStreamFailureCode.CONNECT_TIMEOUT -> LocalMapTerminalReason.CONNECT_TIMEOUT
            LocalStreamFailureCode.IO_FAILURE -> LocalMapTerminalReason.STREAM_IO_ERROR
        }
        val replayState = if (current.sourceKind == LocalTelemetrySourceKind.SYNTHETIC_REPLAY) {
            SyntheticReplayPlaybackState.FAILED
        } else {
            SyntheticReplayPlaybackState.IDLE
        }
        val next = current.copy(
            sessionClockElapsedMs = elapsedSessionMs(nowMs),
            connectionState = LocalMapConnectionState.ERROR,
            terminalReason = reason,
            streamErrorCode = errorCode,
            replayState = replayState,
            currentSnapshot = if (hasPriorMap) current.currentSnapshot else null,
            mapAgeMs = currentMapAgeMsLocked(nowMs),
            mapViewAccepted = hasPriorMap
        )
        _state.value = next
        logLocked(LocalDiagnosticCategory.STREAM_ERROR, next, streamErrorCode = errorCode)
    }

    private fun transitionToCodecErrorLocked(error: LocalCodecError, nowMs: Long) {
        cancelAllJobsLocked()
        closeActiveLiveSourceLocked()
        clearDeadlineAnchorsLocked()
        val current = _state.value
        val hasPriorMap = current.mapCount > 0L && current.currentSnapshot != null
        val replayState = if (current.sourceKind == LocalTelemetrySourceKind.SYNTHETIC_REPLAY) {
            SyntheticReplayPlaybackState.FAILED
        } else {
            SyntheticReplayPlaybackState.IDLE
        }
        val next = current.copy(
            sessionClockElapsedMs = elapsedSessionMs(nowMs),
            connectionState = LocalMapConnectionState.ERROR,
            terminalReason = LocalMapTerminalReason.CODEC_ERROR,
            codecError = error,
            codecErrorCode = error.toCode(),
            streamErrorCode = null,
            replayState = replayState,
            currentSnapshot = if (hasPriorMap) current.currentSnapshot else null,
            mapAgeMs = currentMapAgeMsLocked(nowMs),
            mapViewAccepted = hasPriorMap
        )
        _state.value = next
        logLocked(
            category = LocalDiagnosticCategory.CODEC_ERROR,
            snapshot = next,
            offset = error.frameStartOffset
        )
    }

    private fun transitionToInFrameTimeoutLocked(nowMs: Long) {
        val current = _state.value
        if (!current.connectionState.isActiveSessionState()) return
        cancelAllJobsLocked()
        closeActiveLiveSourceLocked()
        clearDeadlineAnchorsLocked()
        val hasPriorMap = current.mapCount > 0L && current.currentSnapshot != null
        val replayState = if (current.sourceKind == LocalTelemetrySourceKind.SYNTHETIC_REPLAY) {
            SyntheticReplayPlaybackState.FAILED
        } else {
            SyntheticReplayPlaybackState.IDLE
        }
        val next = current.copy(
            sessionClockElapsedMs = elapsedSessionMs(nowMs),
            connectionState = LocalMapConnectionState.ERROR,
            terminalReason = LocalMapTerminalReason.IN_FRAME_TIMEOUT,
            streamErrorCode = null,
            replayState = replayState,
            currentSnapshot = if (hasPriorMap) current.currentSnapshot else null,
            mapAgeMs = currentMapAgeMsLocked(nowMs),
            mapViewAccepted = hasPriorMap
        )
        _state.value = next
        logLocked(LocalDiagnosticCategory.STREAM_ERROR, next)
    }

    private fun transitionToIdleLocked(reason: LocalMapTerminalReason) {
        lastMapSessionTimeMs = null
        activeGenerationId++
        cancelAllJobsLocked()
        if (activeSource.sourceKind != LocalTelemetrySourceKind.SYNTHETIC_REPLAY) {
            activeSource.close()
        } else {
            (activeSource as? SyntheticReplayTelemetrySource)?.resetPauseForReplay()
        }
        clearDeadlineAnchorsLocked()
        activeFramer = framerFactory()
        val next = LocalMapRepositoryState(
            sourceKind = activeSource.sourceKind,
            connectionState = LocalMapConnectionState.IDLE,
            terminalReason = reason,
            replayState = SyntheticReplayPlaybackState.IDLE,
            sessionGeneration = activeGenerationId,
            supportsLiveLan = supportsLiveLanFlag
        )
        _state.value = next
        logLocked(LocalDiagnosticCategory.SESSION_STOPPED, next)
    }

    private fun disconnectAndClearSnapshotLocked(reason: LocalMapTerminalReason) {
        lastMapSessionTimeMs = null
        val current = _state.value
        val wasActive = current.connectionState.isActiveSessionState()
        activeGenerationId++
        cancelAllJobsLocked()
        if (wasActive && activeSource.sourceKind != LocalTelemetrySourceKind.SYNTHETIC_REPLAY) {
            activeSource.close()
        }
        clearDeadlineAnchorsLocked()
        val next = current.copy(
            connectionState = LocalMapConnectionState.DISCONNECTED,
            terminalReason = reason,
            codecError = null,
            codecErrorCode = LocalCodecErrorCode.NONE,
            streamErrorCode = null,
            replayState = SyntheticReplayPlaybackState.IDLE,
            currentSnapshot = null,
            lastValidMapElapsedMs = null,
            mapAgeMs = 0L,
            mapViewAccepted = false,
            sessionGeneration = activeGenerationId
        )
        _state.value = next
        logLocked(LocalDiagnosticCategory.SESSION_DISCONNECTED, next)
    }

    private fun updateMapAgeAndStalenessLocked(expectedGen: Long, nowMs: Long) {
        if (closed || expectedGen != activeGenerationId) return
        val current = _state.value
        val lastMapMs = lastMapSessionTimeMs
        if (lastMapMs == null) {
            _state.value = current.copy(sessionClockElapsedMs = elapsedSessionMs(nowMs))
            return
        }
        val ageMs = (nowMs - lastMapMs).coerceAtLeast(0L)
        if (current.connectionState == LocalMapConnectionState.STREAMING && ageMs > STALE_THRESHOLD_MS) {
            enterStaleLocked(expectedGen, ageMs, nowMs)
        } else {
            _state.value = current.copy(mapAgeMs = ageMs, sessionClockElapsedMs = elapsedSessionMs(nowMs))
        }
    }

    private fun enterStaleLocked(expectedGen: Long, ageMs: Long, nowMs: Long) {
        if (closed || expectedGen != activeGenerationId) return
        val current = _state.value
        if (current.connectionState != LocalMapConnectionState.STREAMING) return
        val next = current.copy(
            connectionState = LocalMapConnectionState.STALE,
            sessionClockElapsedMs = elapsedSessionMs(nowMs),
            mapAgeMs = ageMs
        )
        _state.value = next
        logLocked(LocalDiagnosticCategory.STALE_ENTERED, next)
    }

    private suspend fun monitorStaleness(expectedGen: Long) {
        while (scope.isActive) {
            val waitMs = synchronized(stateLock) {
                if (closed || expectedGen != activeGenerationId) return
                val current = _state.value
                if (current.replayState == SyntheticReplayPlaybackState.PAUSED) return
                if (current.connectionState != LocalMapConnectionState.STREAMING) return
                val lastMapMs = lastMapSessionTimeMs ?: return
                val nowMs = generationClock.elapsedMs()
                val ageMs = (nowMs - lastMapMs).coerceAtLeast(0L)
                if (ageMs > STALE_THRESHOLD_MS) {
                    enterStaleLocked(expectedGen, ageMs, nowMs)
                    return
                }
                (STALE_THRESHOLD_MS + 1L - ageMs).coerceAtLeast(1L)
            }
            delay(waitMs)
        }
    }

    private enum class DueDeadlineKind {
        CONNECT_TIMEOUT,
        FIRST_MAP_TIMEOUT,
        IN_FRAME_TIMEOUT,
        SESSION_CAP
    }

    private fun clearDeadlineAnchorsLocked() {
        (generationClock as? ReplayPlaybackClock)?.freeze()
        connectDeadlineStartedElapsedMs = null
        connectedElapsedMs = null
        partialFrameStartedElapsedMs = null
    }

    private fun evaluateDueDeadlinesLocked(expectedGen: Long, nowMs: Long): Boolean {
        if (closed || expectedGen != activeGenerationId) return true
        val current = _state.value
        if (!current.connectionState.isActiveSessionState()) {
            // Terminal states (including already-committed Error) or IDLE reject further stream transitions.
            return true
        }

        var earliestKind: DueDeadlineKind? = null
        var earliestDeadlineMs = Long.MAX_VALUE

        fun consider(kind: DueDeadlineKind, deadlineMs: Long) {
            if (nowMs >= deadlineMs) {
                val isStrictlyEarlier = deadlineMs < earliestDeadlineMs
                val tiePrefersSessionCap = (deadlineMs == earliestDeadlineMs && kind == DueDeadlineKind.SESSION_CAP)
                if (earliestKind == null || isStrictlyEarlier || tiePrefersSessionCap) {
                    earliestKind = kind
                    earliestDeadlineMs = deadlineMs
                }
            }
        }

        if (current.connectionState == LocalMapConnectionState.CONNECTING) {
            connectDeadlineStartedElapsedMs?.let { started ->
                consider(DueDeadlineKind.CONNECT_TIMEOUT, started + CONNECT_TIMEOUT_MS)
            }
        } else {
            if (current.connectionState == LocalMapConnectionState.WAITING_FOR_MAP) {
                connectedElapsedMs?.let { connectedAt ->
                    consider(DueDeadlineKind.FIRST_MAP_TIMEOUT, connectedAt + FIRST_MAP_TIMEOUT_MS)
                }
            }
            partialFrameStartedElapsedMs?.let { firstByteAt ->
                consider(DueDeadlineKind.IN_FRAME_TIMEOUT, firstByteAt + IN_FRAME_TIMEOUT_MS)
            }
            connectedElapsedMs?.let { connectedAt ->
                consider(DueDeadlineKind.SESSION_CAP, connectedAt + SESSION_CAP_MS)
            }
        }

        return when (earliestKind) {
            null -> false
            DueDeadlineKind.CONNECT_TIMEOUT -> {
                handleStreamFailureLocked(LocalStreamFailureCode.CONNECT_TIMEOUT, nowMs)
                true
            }
            DueDeadlineKind.FIRST_MAP_TIMEOUT -> {
                transitionToFirstMapTimeoutLocked(nowMs)
                true
            }
            DueDeadlineKind.IN_FRAME_TIMEOUT -> {
                transitionToInFrameTimeoutLocked(nowMs)
                true
            }
            DueDeadlineKind.SESSION_CAP -> {
                transitionToSessionCapReachedLocked(nowMs)
                true
            }
        }
    }

    private fun transitionToFirstMapTimeoutLocked(nowMs: Long) {
        val current = _state.value
        if (current.connectionState != LocalMapConnectionState.WAITING_FOR_MAP) return
        cancelAllJobsLocked()
        closeActiveLiveSourceLocked()
        clearDeadlineAnchorsLocked()
        val replayState = if (current.sourceKind == LocalTelemetrySourceKind.SYNTHETIC_REPLAY) {
            SyntheticReplayPlaybackState.FAILED
        } else {
            SyntheticReplayPlaybackState.IDLE
        }
        val next = current.copy(
            sessionClockElapsedMs = elapsedSessionMs(nowMs),
            connectionState = LocalMapConnectionState.ERROR,
            terminalReason = LocalMapTerminalReason.FIRST_MAP_TIMEOUT,
            streamErrorCode = null,
            replayState = replayState,
            currentSnapshot = null,
            mapViewAccepted = false
        )
        _state.value = next
        logLocked(LocalDiagnosticCategory.STREAM_ERROR, next)
    }

    private fun transitionToSessionCapReachedLocked(nowMs: Long) {
        val current = _state.value
        // If an Error already committed, Error wins (`design.md` §3.3).
        if (current.connectionState == LocalMapConnectionState.ERROR ||
            !current.connectionState.isActiveSessionState()
        ) {
            return
        }
        cancelAllJobsLocked()
        closeActiveLiveSourceLocked()
        clearDeadlineAnchorsLocked()
        val hasPriorMap = current.mapCount > 0L && current.currentSnapshot != null
        val replayState = if (current.sourceKind == LocalTelemetrySourceKind.SYNTHETIC_REPLAY) {
            if (hasPriorMap) SyntheticReplayPlaybackState.COMPLETED else SyntheticReplayPlaybackState.FAILED
        } else {
            SyntheticReplayPlaybackState.IDLE
        }
        val next = current.copy(
            sessionClockElapsedMs = elapsedSessionMs(nowMs),
            connectionState = LocalMapConnectionState.DISCONNECTED,
            terminalReason = LocalMapTerminalReason.SESSION_LIMIT_REACHED,
            replayState = replayState,
            currentSnapshot = if (hasPriorMap) current.currentSnapshot else null,
            mapAgeMs = currentMapAgeMsLocked(nowMs),
            mapViewAccepted = hasPriorMap
        )
        _state.value = next
        logLocked(LocalDiagnosticCategory.SESSION_DISCONNECTED, next)
    }

    private suspend fun waitAndFireConnectTimeout(expectedGen: Long, startedAtMs: Long) {
        while (scope.isActive) {
            val waitMs = synchronized(stateLock) {
                if (closed || expectedGen != activeGenerationId) return
                val current = _state.value
                if (current.connectionState != LocalMapConnectionState.CONNECTING) return
                val nowMs = generationClock.elapsedMs()
                if (evaluateDueDeadlinesLocked(expectedGen, nowMs)) return
                val elapsed = (nowMs - startedAtMs).coerceAtLeast(0L)
                (CONNECT_TIMEOUT_MS - elapsed).coerceAtLeast(1L)
            }
            delay(waitMs)
        }
    }

    private suspend fun waitAndFireFirstMapTimeout(expectedGen: Long, startedAtMs: Long) {
        while (scope.isActive) {
            val waitMs = synchronized(stateLock) {
                if (closed || expectedGen != activeGenerationId) return
                val current = _state.value
                if (current.connectionState != LocalMapConnectionState.WAITING_FOR_MAP) return
                val nowMs = generationClock.elapsedMs()
                if (evaluateDueDeadlinesLocked(expectedGen, nowMs)) return
                val elapsed = (nowMs - startedAtMs).coerceAtLeast(0L)
                (FIRST_MAP_TIMEOUT_MS - elapsed).coerceAtLeast(1L)
            }
            delay(waitMs)
        }
    }

    private suspend fun waitAndFireInFrameTimeout(expectedGen: Long, firstByteAtMs: Long) {
        while (scope.isActive) {
            val waitMs = synchronized(stateLock) {
                if (closed || expectedGen != activeGenerationId) return
                val current = _state.value
                if (!current.connectionState.isActiveSessionState()) return
                if (partialFrameStartedElapsedMs != firstByteAtMs) return
                val nowMs = generationClock.elapsedMs()
                if (evaluateDueDeadlinesLocked(expectedGen, nowMs)) return
                val elapsed = (nowMs - firstByteAtMs).coerceAtLeast(0L)
                (IN_FRAME_TIMEOUT_MS - elapsed).coerceAtLeast(1L)
            }
            delay(waitMs)
        }
    }

    private suspend fun waitAndFireSessionCap(expectedGen: Long, startedAtMs: Long) {
        while (scope.isActive) {
            val waitMs = synchronized(stateLock) {
                if (closed || expectedGen != activeGenerationId) return
                val current = _state.value
                if (!current.connectionState.isActiveSessionState()) {
                    return
                }
                val nowMs = generationClock.elapsedMs()
                if (evaluateDueDeadlinesLocked(expectedGen, nowMs)) return
                val elapsed = (nowMs - startedAtMs).coerceAtLeast(0L)
                (SESSION_CAP_MS - elapsed).coerceAtLeast(1L)
            }
            delay(waitMs)
        }
    }

    private fun elapsedSessionMs(nowMs: Long) = (nowMs - sessionStartedElapsedMs).coerceAtLeast(0L)

    private fun currentMapAgeMsLocked(nowMs: Long): Long {
        val lastMapMs = lastMapSessionTimeMs ?: return 0L
        return (nowMs - lastMapMs).coerceAtLeast(0L)
    }

    private fun cancelWatchdogJobsLocked() {
        connectTimeoutJob?.cancel()
        connectTimeoutJob = null
        firstMapJob?.cancel()
        firstMapJob = null
        staleJob?.cancel()
        staleJob = null
        inFrameJob?.cancel()
        inFrameJob = null
        sessionCapJob?.cancel()
        sessionCapJob = null
    }

    private fun cancelAllJobsLocked() {
        collectionJob?.cancel()
        collectionJob = null
        cancelWatchdogJobsLocked()
    }

    private fun logLocked(
        category: LocalDiagnosticCategory,
        snapshot: LocalMapRepositoryState,
        streamErrorCode: LocalStreamFailureCode? = snapshot.streamErrorCode,
        kind: HoslamFrameKind? = null,
        offset: Long? = null,
        width: Int? = null,
        height: Int? = null
    ) {
        val elapsedSession = if (snapshot.clockDomain == SessionClockDomain.LIVE_MONOTONIC) {
            elapsedSessionMs(clock.elapsedMs())
        } else snapshot.sessionClockElapsedMs
        diagnosticLogger.log(
            LocalDiagnosticEvent(
                category = category,
                connectionState = snapshot.connectionState,
                codecErrorCode = snapshot.codecErrorCode,
                streamErrorCode = streamErrorCode,
                terminalReason = snapshot.terminalReason,
                frameKind = kind,
                frameStartOffset = offset,
                width = width,
                height = height,
                mapCount = snapshot.mapCount,
                auxCount = snapshot.auxCount,
                trajCount = snapshot.trajectoryCount,
                generationId = snapshot.sessionGeneration,
                elapsedSessionMs = elapsedSession
            )
        )
    }

    private fun LocalMapConnectionState.isActiveSessionState(): Boolean =
        this == LocalMapConnectionState.CONNECTING ||
            this == LocalMapConnectionState.WAITING_FOR_MAP ||
            this == LocalMapConnectionState.STREAMING ||
            this == LocalMapConnectionState.STALE

    companion object {
        const val CONNECT_TIMEOUT_MS: Long = 5_000L
        const val FIRST_MAP_TIMEOUT_MS: Long = 30_000L
        const val STALE_THRESHOLD_MS: Long = 10_000L
        const val IN_FRAME_TIMEOUT_MS: Long = 15_000L
        const val SESSION_CAP_MS: Long = 180_000L
        const val DEFAULT_LIVE_PORT: Int = 9999
    }
}
