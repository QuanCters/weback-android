package com.weback.robot.ui.map

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.weback.robot.app.local.LocalCodecErrorCode
import com.weback.robot.app.local.LocalMapConnectionState
import com.weback.robot.app.local.LocalMapRepository
import com.weback.robot.app.local.LocalMapRepositoryState
import com.weback.robot.app.local.LocalMapTerminalReason
import com.weback.robot.app.local.SyntheticReplayPlaybackState
import com.weback.robot.core.DispatcherProvider
import com.weback.robot.domain.map.RasterSnapshot
import com.weback.robot.protocol.local.LocalTelemetrySourceKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Immutable truthful UI model derived strictly from [LocalMapRepositoryState].
 */
data class LocalMapUiState(
    val sourceKind: LocalTelemetrySourceKind,
    val sourceBadgeLabel: String,
    val connectionState: LocalMapConnectionState,
    val connectionStateLabel: String,
    val replayState: SyntheticReplayPlaybackState,
    val acceptanceStatusLabel: String,
    val countersLabel: String,
    val ageLabel: String,
    val errorDetailCode: String,
    val accessibilitySummary: String,
    val currentSnapshot: RasterSnapshot?,
    val mapCount: Long,
    val auxCount: Long,
    val trajectoryCount: Long,
    val mapAgeMs: Long,
    val canPlayOrResume: Boolean,
    val canPauseReplay: Boolean,
    val canRestartReplay: Boolean,
    val supportsLiveLan: Boolean = false,
    val targetHostInput: String = "",
    val targetPort: Int = LocalMapRepository.DEFAULT_LIVE_PORT,
    val isTargetConfirmed: Boolean = false,
    val targetValidationError: String? = null,
    val canConnectLive: Boolean = false,
    val canStopLive: Boolean = false,
    val canReconnectLive: Boolean = false
)

/**
 * Presentation bridge for offline synthetic HOSLAM replay and local read-only map observation.
 * Performs zero automatic fallback to simulator or cloud pilot controllers (`AC-501.3`).
 */
class MapViewModel(
    private val repository: LocalMapRepository,
    private val dispatchers: DispatcherProvider? = null,
    coroutineScope: CoroutineScope? = null
) : ViewModel() {

    private data class LiveUiInputs(
        val targetHostInput: String = "",
        val isTargetConfirmed: Boolean = false,
        val targetValidationError: String? = null
    )

    private val scope: CoroutineScope = coroutineScope ?: viewModelScope
    private val liveInputs = MutableStateFlow(LiveUiInputs())
    private val _uiState = MutableStateFlow(
        buildUiState(repository.state.value, liveInputs.value, repository.currentTargetPort())
    )
    val uiState: StateFlow<LocalMapUiState> = _uiState.asStateFlow()

    private var previousConnectionState: LocalMapConnectionState = repository.state.value.connectionState
    private var previousTerminalReason: LocalMapTerminalReason = repository.state.value.terminalReason
    private var previousSessionGeneration: Long = repository.state.value.sessionGeneration

    init {
        val collectorContext = dispatchers?.main ?: kotlin.coroutines.EmptyCoroutineContext
        scope.launch(collectorContext) {
            combine(repository.state, liveInputs) { repoState, inputs ->
                var effectiveInputs = inputs
                val transitioned = repoState.connectionState != previousConnectionState ||
                    repoState.terminalReason != previousTerminalReason ||
                    repoState.sessionGeneration != previousSessionGeneration
                if (transitioned &&
                    (repoState.connectionState == LocalMapConnectionState.DISCONNECTED ||
                        repoState.connectionState == LocalMapConnectionState.ERROR ||
                        repoState.connectionState == LocalMapConnectionState.IDLE)
                ) {
                    if (inputs.isTargetConfirmed) {
                        effectiveInputs = inputs.copy(isTargetConfirmed = false)
                        liveInputs.value = effectiveInputs
                    }
                }
                previousConnectionState = repoState.connectionState
                previousTerminalReason = repoState.terminalReason
                previousSessionGeneration = repoState.sessionGeneration
                buildUiState(repoState, effectiveInputs, repository.currentTargetPort())
            }.collect { mapped ->
                _uiState.value = mapped
            }
        }
    }

    fun onPlayOrResume() {
        repository.playOrResumeReplay()
    }

    fun onPauseReplay() {
        repository.pauseReplay()
    }

    fun onRestartReplay() {
        repository.restartReplay()
    }

    fun onStopSession() {
        liveInputs.value = liveInputs.value.copy(isTargetConfirmed = false)
        repository.stopSession()
    }

    fun onScreenExit() {
        liveInputs.value = liveInputs.value.copy(isTargetConfirmed = false)
        repository.onScreenExit()
    }

    fun onRefreshClock() {
        repository.refreshClock()
    }

    fun clearTargetConfirmation() {
        if (liveInputs.value.isTargetConfirmed) {
            liveInputs.value = liveInputs.value.copy(isTargetConfirmed = false)
        }
    }

    fun onTargetHostChanged(input: String) {
        val validationError = if (input.isEmpty()) null else repository.validateTargetHost(input)
        liveInputs.value = LiveUiInputs(
            targetHostInput = input,
            isTargetConfirmed = false,
            targetValidationError = validationError
        )
        repository.updateTargetHost(input)
    }

    fun onToggleTargetConfirmed(confirmed: Boolean) {
        val current = liveInputs.value
        val validationError = if (current.targetHostInput.isEmpty()) {
            repository.validateTargetHost("")
        } else {
            repository.validateTargetHost(current.targetHostInput)
        }
        liveInputs.value = current.copy(
            isTargetConfirmed = confirmed,
            targetValidationError = validationError
        )
    }

    fun onStartLiveSession() {
        val inputs = liveInputs.value
        val host = inputs.targetHostInput
        val validationError = repository.validateTargetHost(host)
        if (!inputs.isTargetConfirmed || validationError != null || host.isEmpty()) {
            liveInputs.value = inputs.copy(
                isTargetConfirmed = false,
                targetValidationError = validationError ?: "EMPTY_INPUT"
            )
            return
        }
        liveInputs.value = inputs.copy(isTargetConfirmed = false, targetValidationError = null)
        repository.startLiveSession(targetHost = host)
    }

    fun onReconnectLiveSession() {
        onStartLiveSession()
    }

    companion object {
        private fun buildUiState(
            repoState: LocalMapRepositoryState,
            inputs: LiveUiInputs,
            targetPort: Int
        ): LocalMapUiState {
            val base = mapToUiState(repoState)
            val isLiveSource = repoState.sourceKind == LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY
            val isActiveLive = isLiveSource && (
                repoState.connectionState == LocalMapConnectionState.CONNECTING ||
                    repoState.connectionState == LocalMapConnectionState.WAITING_FOR_MAP ||
                    repoState.connectionState == LocalMapConnectionState.STREAMING ||
                    repoState.connectionState == LocalMapConnectionState.STALE
                )
            val hasValidConfirmedTarget = repoState.supportsLiveLan &&
                inputs.targetHostInput.isNotEmpty() &&
                inputs.targetValidationError == null &&
                inputs.isTargetConfirmed
            val isIdleOrReplayFinished = repoState.connectionState == LocalMapConnectionState.IDLE ||
                (repoState.sourceKind == LocalTelemetrySourceKind.SYNTHETIC_REPLAY && !isActiveLive)
            val isLiveDisconnectedOrError = isLiveSource &&
                (repoState.connectionState == LocalMapConnectionState.DISCONNECTED ||
                    repoState.connectionState == LocalMapConnectionState.ERROR)
            val canStartReplayInLocalVariant = repoState.supportsLiveLan &&
                isLiveSource &&
                !isActiveLive &&
                repoState.connectionState != LocalMapConnectionState.CONNECTING

            return base.copy(
                canPlayOrResume = base.canPlayOrResume || canStartReplayInLocalVariant,
                supportsLiveLan = repoState.supportsLiveLan,
                targetHostInput = inputs.targetHostInput,
                targetPort = targetPort,
                isTargetConfirmed = inputs.isTargetConfirmed,
                targetValidationError = inputs.targetValidationError,
                canConnectLive = hasValidConfirmedTarget && isIdleOrReplayFinished,
                canReconnectLive = hasValidConfirmedTarget && isLiveDisconnectedOrError,
                canStopLive = repoState.supportsLiveLan && isActiveLive
            )
        }

        fun mapToUiState(repoState: LocalMapRepositoryState): LocalMapUiState {
            val errorDetailCode = when {
                repoState.codecErrorCode != LocalCodecErrorCode.NONE -> repoState.codecErrorCode.name
                repoState.terminalReason != LocalMapTerminalReason.NONE -> repoState.terminalReason.name
                repoState.streamErrorCode != null -> repoState.streamErrorCode.name
                else -> "UNKNOWN_ERROR"
            }

            val pausedReplay = repoState.sourceKind == LocalTelemetrySourceKind.SYNTHETIC_REPLAY &&
                repoState.replayState == SyntheticReplayPlaybackState.PAUSED
            val pausedLabel = "PAUSED (SYNTHETIC REPLAY)"
            val connectionStateLabel = when (repoState.connectionState) {
                LocalMapConnectionState.IDLE -> "IDLE"
                LocalMapConnectionState.CONNECTING -> if (pausedReplay) pausedLabel else "CONNECTING"
                LocalMapConnectionState.WAITING_FOR_MAP -> if (pausedReplay) pausedLabel else "WAITING FOR FIRST MAP"
                LocalMapConnectionState.STREAMING -> when {
                    pausedReplay -> pausedLabel
                    repoState.sourceKind == LocalTelemetrySourceKind.SYNTHETIC_REPLAY ->
                        "PLAYING (SYNTHETIC REPLAY — NOT LIVE)"
                    else -> "STREAMING (LIVE)"
                }
                LocalMapConnectionState.STALE -> if (pausedReplay) pausedLabel else "STALE"
                LocalMapConnectionState.DISCONNECTED -> when {
                    repoState.terminalReason == LocalMapTerminalReason.SESSION_LIMIT_REACHED &&
                        repoState.currentSnapshot != null -> "DISCONNECTED / STALE (180s session limit)"
                    repoState.currentSnapshot != null -> "DISCONNECTED / STALE"
                    repoState.terminalReason == LocalMapTerminalReason.EOF_BEFORE_FIRST_MAP ->
                        "DISCONNECTED — No valid map received"
                    repoState.terminalReason == LocalMapTerminalReason.BACKGROUNDED ->
                        "DISCONNECTED (Backgrounded — Manual Reconnect Required)"
                    repoState.terminalReason == LocalMapTerminalReason.CONFIG_CHANGE_RECONNECT_REQUIRED ->
                        "DISCONNECTED (Configuration Changed — Manual Reconnect Required)"
                    repoState.terminalReason == LocalMapTerminalReason.SESSION_LIMIT_REACHED ->
                        "DISCONNECTED (180s session limit)"
                    else -> "DISCONNECTED"
                }
                LocalMapConnectionState.ERROR -> {
                    if (repoState.currentSnapshot != null) {
                        "ERROR / STALE ($errorDetailCode)"
                    } else {
                        "ERROR ($errorDetailCode)"
                    }
                }
            }

            val acceptanceStatusLabel = when {
                repoState.mapViewAccepted -> "Accepted (${repoState.mapCount} map frames)"
                repoState.connectionState == LocalMapConnectionState.ERROR ->
                    "Map View Failed ($errorDetailCode)"
                repoState.connectionState == LocalMapConnectionState.DISCONNECTED &&
                    repoState.terminalReason == LocalMapTerminalReason.EOF_BEFORE_FIRST_MAP ->
                    "Map View Not Accepted (0 valid maps received)"
                else -> "Awaiting first valid map"
            }

            val countersLabel =
                "Maps: ${repoState.mapCount} | Aux: ${repoState.auxCount} | Trajectory (opaque counts only): ${repoState.trajectoryCount}"
            val ageSeconds = repoState.mapAgeMs / 1_000L
            val ageLabel = "Map Age: ${repoState.mapAgeMs} ms (${ageSeconds}s)"

            val snap = repoState.currentSnapshot
            val rasterSummary = if (snap != null) {
                "Map ${snap.width}x${snap.height}, generation ${snap.frameGeneration}"
            } else {
                "No map frame"
            }
            val accessibilitySummary =
                "${repoState.sourceKind.displayLabel}, $connectionStateLabel, $acceptanceStatusLabel, $rasterSummary, $ageLabel, $countersLabel"

            val isReplaySource = repoState.sourceKind == LocalTelemetrySourceKind.SYNTHETIC_REPLAY
            val isPaused = repoState.replayState == SyntheticReplayPlaybackState.PAUSED
            val isPlaying = repoState.replayState == SyntheticReplayPlaybackState.PLAYING &&
                (repoState.connectionState == LocalMapConnectionState.CONNECTING ||
                    repoState.connectionState == LocalMapConnectionState.WAITING_FOR_MAP ||
                    repoState.connectionState == LocalMapConnectionState.STREAMING ||
                    repoState.connectionState == LocalMapConnectionState.STALE)

            return LocalMapUiState(
                sourceKind = repoState.sourceKind,
                sourceBadgeLabel = repoState.sourceKind.displayLabel,
                connectionState = repoState.connectionState,
                connectionStateLabel = connectionStateLabel,
                replayState = repoState.replayState,
                acceptanceStatusLabel = acceptanceStatusLabel,
                countersLabel = countersLabel,
                ageLabel = ageLabel,
                errorDetailCode = errorDetailCode,
                accessibilitySummary = accessibilitySummary,
                currentSnapshot = snap,
                mapCount = repoState.mapCount,
                auxCount = repoState.auxCount,
                trajectoryCount = repoState.trajectoryCount,
                mapAgeMs = repoState.mapAgeMs,
                canPlayOrResume = isReplaySource && (!isPlaying || isPaused),
                canPauseReplay = isReplaySource && isPlaying && !isPaused,
                canRestartReplay = isReplaySource && repoState.connectionState != LocalMapConnectionState.IDLE,
                supportsLiveLan = repoState.supportsLiveLan
            )
        }
    }

    class Factory(
        private val repository: LocalMapRepository,
        private val dispatchers: DispatcherProvider
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(MapViewModel::class.java)) {
                return MapViewModel(repository = repository, dispatchers = dispatchers) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
