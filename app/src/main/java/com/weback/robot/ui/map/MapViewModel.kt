package com.weback.robot.ui.map

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.weback.robot.app.local.LocalCodecErrorCode
import com.weback.robot.app.local.LocalMapConnectionState
import com.weback.robot.app.local.LocalMapProvenance
import com.weback.robot.app.local.LocalMapRepository
import com.weback.robot.app.local.LocalMapRepositoryState
import com.weback.robot.app.local.LocalMapTerminalReason
import com.weback.robot.app.local.SyntheticReplayPlaybackState
import com.weback.robot.app.local.storage.LocalSnapshotDeleteResult
import com.weback.robot.app.local.storage.LocalSnapshotListResult
import com.weback.robot.app.local.storage.LocalSnapshotLoadResult
import com.weback.robot.app.local.storage.LocalSnapshotSaveResult
import com.weback.robot.app.local.storage.StoredSnapshotMetadata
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
    val canReconnectLive: Boolean = false,
    val mapProvenance: LocalMapProvenance = LocalMapProvenance.STREAM_SOURCE,
    val importedSnapshotId: String? = null,
    val isImportedOfflineSnapshot: Boolean = false,
    val saveSnapshotIdInput: String = "",
    val saveConsentChecked: Boolean = false,
    val savedSnapshots: List<StoredSnapshotMetadata> = emptyList(),
    val corruptSavedIds: List<String> = emptyList(),
    val storageStatusMessage: String = "",
    val safUnavailableNotice: String = "",
    val canSaveCurrentSnapshot: Boolean = false,
    val canLoadOrDeleteSaved: Boolean = false,
    val canClearImportedSnapshot: Boolean = false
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

    private data class StorageUiInputs(
        val snapshotIdInput: String = "",
        val saveConsentChecked: Boolean = false,
        val savedSnapshots: List<StoredSnapshotMetadata> = emptyList(),
        val corruptSavedIds: List<String> = emptyList(),
        val statusMessage: String = ""
    )

    private val scope: CoroutineScope = coroutineScope ?: viewModelScope
    private val liveInputs = MutableStateFlow(LiveUiInputs())
    private val storageInputs = MutableStateFlow(StorageUiInputs())
    private val safNotice: String = repository.safExportStatus().reason
    private val _uiState = MutableStateFlow(
        buildUiState(
            repository.state.value,
            liveInputs.value,
            storageInputs.value,
            safNotice,
            repository.currentTargetPort()
        )
    )
    val uiState: StateFlow<LocalMapUiState> = _uiState.asStateFlow()

    private var previousConnectionState: LocalMapConnectionState = repository.state.value.connectionState
    private var previousTerminalReason: LocalMapTerminalReason = repository.state.value.terminalReason
    private var previousSessionGeneration: Long = repository.state.value.sessionGeneration

    init {
        val collectorContext = dispatchers?.main ?: kotlin.coroutines.EmptyCoroutineContext
        scope.launch(collectorContext) {
            combine(repository.state, liveInputs, storageInputs) { repoState, inputs, storeInputs ->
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
                buildUiState(repoState, effectiveInputs, storeInputs, safNotice, repository.currentTargetPort())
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

    fun onSaveSnapshotIdChanged(input: String) {
        storageInputs.value = storageInputs.value.copy(snapshotIdInput = input)
    }

    fun onToggleSaveConsent(confirmed: Boolean) {
        storageInputs.value = storageInputs.value.copy(saveConsentChecked = confirmed)
    }

    fun onRefreshSavedSnapshots() {
        when (val listed = repository.listSavedSnapshots()) {
            is LocalSnapshotListResult.Loaded -> {
                storageInputs.value = storageInputs.value.copy(
                    savedSnapshots = listed.items,
                    corruptSavedIds = listed.corruptIds
                )
            }
            is LocalSnapshotListResult.IoFailure -> {
                storageInputs.value = storageInputs.value.copy(
                    statusMessage = "Failed to list saved snapshots: ${listed.causeCategory}"
                )
            }
        }
    }

    fun onSaveCurrentSnapshot() {
        val current = storageInputs.value
        val result = repository.saveCurrentSnapshot(
            snapshotId = current.snapshotIdInput.trim(),
            userConsentedSave = current.saveConsentChecked
        )
        val message = when (result) {
            is LocalSnapshotSaveResult.Saved -> "Saved encrypted snapshot '${result.snapshotId}' (${result.bytesWritten} B)."
            LocalSnapshotSaveResult.ConsentRequired -> "Explicit opt-in consent is required before saving."
            LocalSnapshotSaveResult.InvalidSnapshotId -> "Invalid snapshot ID (use 1-64 chars: A-Z, a-z, 0-9, _, -)."
            LocalSnapshotSaveResult.NoActiveSnapshot -> "No active map raster to save."
            is LocalSnapshotSaveResult.LimitExceeded ->
                "Snapshot exceeds WBMAP v1 caps (${result.width}x${result.height}, ${result.encodedBytes} B > 2 MiB)."
            LocalSnapshotSaveResult.KeyInvalidatedOrMissing -> "Keystore key invalidated or missing; save aborted."
            is LocalSnapshotSaveResult.PartialWriteRollbackFailed ->
                "Encrypted write and temporary cleanup failed: ${result.causeCategory}"
            is LocalSnapshotSaveResult.IoFailure -> "Save failed: ${result.causeCategory}"
        }
        val listed = repository.listSavedSnapshots() as? LocalSnapshotListResult.Loaded
        storageInputs.value = current.copy(
            saveConsentChecked = false,
            savedSnapshots = listed?.items ?: current.savedSnapshots,
            corruptSavedIds = listed?.corruptIds ?: current.corruptSavedIds,
            statusMessage = message
        )
    }

    fun onLoadSavedSnapshot(snapshotId: String = storageInputs.value.snapshotIdInput.trim()) {
        val result = repository.loadImportedSnapshot(snapshotId)
        val message = when (result) {
            is LocalSnapshotLoadResult.Loaded ->
                "Loaded offline snapshot '$snapshotId' (${result.snapshot.width}x${result.snapshot.height}, read-only)."
            LocalSnapshotLoadResult.NotFound -> "Saved snapshot '$snapshotId' not found."
            LocalSnapshotLoadResult.InvalidSnapshotId -> "Invalid snapshot ID."
            is LocalSnapshotLoadResult.LimitExceeded -> "Saved envelope exceeds 2 MiB cap (${result.fileBytes} B)."
            LocalSnapshotLoadResult.KeyInvalidatedOrMissing -> "Keystore key invalidated or missing for '$snapshotId'."
            is LocalSnapshotLoadResult.CorruptOrUnsupportedFormat -> "Corrupt or unsupported snapshot: ${result.reason}"
            is LocalSnapshotLoadResult.ViewerRasterLimitExceeded ->
                "Viewer raster limit exceeded (${result.width}x${result.height} > ${result.maxDimension}x${result.maxDimension})."
            is LocalSnapshotLoadResult.IoFailure -> "Load failed: ${result.causeCategory}"
        }
        storageInputs.value = storageInputs.value.copy(
            saveConsentChecked = false,
            statusMessage = message
        )
    }

    fun onDeleteSavedSnapshot(snapshotId: String = storageInputs.value.snapshotIdInput.trim()) {
        val result = repository.deleteSavedSnapshot(snapshotId)
        val message = when (result) {
            is LocalSnapshotDeleteResult.Deleted -> "Deleted saved snapshot '${result.snapshotId}'."
            LocalSnapshotDeleteResult.NotFound -> "Saved snapshot '$snapshotId' not found."
            LocalSnapshotDeleteResult.InvalidSnapshotId -> "Invalid snapshot ID."
            is LocalSnapshotDeleteResult.DeleteFailed ->
                "Delete incomplete (fileDeleted=${result.fileDeleted}, keyCleanupSucceeded=${result.keyCleanupSucceeded})."
        }
        val listed = repository.listSavedSnapshots() as? LocalSnapshotListResult.Loaded
        storageInputs.value = storageInputs.value.copy(
            savedSnapshots = listed?.items ?: storageInputs.value.savedSnapshots,
            corruptSavedIds = listed?.corruptIds ?: storageInputs.value.corruptSavedIds,
            statusMessage = message
        )
    }

    fun onClearImportedSnapshot() {
        repository.clearImportedSnapshot()
        storageInputs.value = storageInputs.value.copy(
            saveConsentChecked = false,
            statusMessage = ""
        )
    }

    companion object {
        private fun buildUiState(
            repoState: LocalMapRepositoryState,
            inputs: LiveUiInputs,
            storageInputs: StorageUiInputs,
            safNotice: String,
            targetPort: Int
        ): LocalMapUiState {
            val base = mapToUiState(repoState)
            val isImported = repoState.mapProvenance == LocalMapProvenance.IMPORTED_OFFLINE_SNAPSHOT
            val isLiveSource = !isImported && repoState.sourceKind == LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY
            val isActiveLive = isLiveSource && (
                repoState.connectionState == LocalMapConnectionState.CONNECTING ||
                    repoState.connectionState == LocalMapConnectionState.WAITING_FOR_MAP ||
                    repoState.connectionState == LocalMapConnectionState.STREAMING ||
                    repoState.connectionState == LocalMapConnectionState.STALE
                )
            val hasValidConfirmedTarget = !isImported &&
                repoState.supportsLiveLan &&
                inputs.targetHostInput.isNotEmpty() &&
                inputs.targetValidationError == null &&
                inputs.isTargetConfirmed
            val isIdleOrReplayFinished = !isImported && (
                repoState.connectionState == LocalMapConnectionState.IDLE ||
                    (repoState.sourceKind == LocalTelemetrySourceKind.SYNTHETIC_REPLAY && !isActiveLive)
                )
            val isLiveDisconnectedOrError = isLiveSource &&
                (repoState.connectionState == LocalMapConnectionState.DISCONNECTED ||
                    repoState.connectionState == LocalMapConnectionState.ERROR)
            val canStartReplayInLocalVariant = !isImported &&
                repoState.supportsLiveLan &&
                isLiveSource &&
                !isActiveLive &&
                repoState.connectionState != LocalMapConnectionState.CONNECTING
            val trimmedId = storageInputs.snapshotIdInput.trim()

            return base.copy(
                canPlayOrResume = if (isImported) false else (base.canPlayOrResume || canStartReplayInLocalVariant),
                supportsLiveLan = repoState.supportsLiveLan,
                targetHostInput = inputs.targetHostInput,
                targetPort = targetPort,
                isTargetConfirmed = inputs.isTargetConfirmed,
                targetValidationError = inputs.targetValidationError,
                canConnectLive = hasValidConfirmedTarget && isIdleOrReplayFinished,
                canReconnectLive = hasValidConfirmedTarget && isLiveDisconnectedOrError,
                canStopLive = repoState.supportsLiveLan && isActiveLive,
                saveSnapshotIdInput = storageInputs.snapshotIdInput,
                saveConsentChecked = storageInputs.saveConsentChecked,
                savedSnapshots = storageInputs.savedSnapshots,
                corruptSavedIds = storageInputs.corruptSavedIds,
                storageStatusMessage = storageInputs.statusMessage,
                safUnavailableNotice = safNotice,
                canSaveCurrentSnapshot = repoState.currentSnapshot != null &&
                    storageInputs.saveConsentChecked &&
                    trimmedId.isNotEmpty(),
                canLoadOrDeleteSaved = trimmedId.isNotEmpty(),
                canClearImportedSnapshot = isImported
            )
        }

        fun mapToUiState(repoState: LocalMapRepositoryState): LocalMapUiState {
            val isImported = repoState.mapProvenance == LocalMapProvenance.IMPORTED_OFFLINE_SNAPSHOT
            val errorDetailCode = when {
                repoState.codecErrorCode != LocalCodecErrorCode.NONE -> repoState.codecErrorCode.name
                repoState.terminalReason != LocalMapTerminalReason.NONE -> repoState.terminalReason.name
                repoState.streamErrorCode != null -> repoState.streamErrorCode.name
                else -> "UNKNOWN_ERROR"
            }

            val pausedReplay = !isImported &&
                repoState.sourceKind == LocalTelemetrySourceKind.SYNTHETIC_REPLAY &&
                repoState.replayState == SyntheticReplayPlaybackState.PAUSED
            val pausedLabel = "PAUSED (SYNTHETIC REPLAY)"
            val connectionStateLabel = if (isImported) {
                "IMPORTED OFFLINE SNAPSHOT (READ-ONLY)"
            } else {
                when (repoState.connectionState) {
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
            }

            val acceptanceStatusLabel = when {
                isImported -> "Imported offline snapshot (read-only)"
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
            val badgeLabel = if (isImported) {
                "IMPORTED OFFLINE SNAPSHOT"
            } else {
                repoState.sourceKind.displayLabel
            }
            val accessibilitySummary =
                "$badgeLabel, $connectionStateLabel, $acceptanceStatusLabel, $rasterSummary, $ageLabel, $countersLabel"

            val isReplaySource = !isImported && repoState.sourceKind == LocalTelemetrySourceKind.SYNTHETIC_REPLAY
            val isPaused = repoState.replayState == SyntheticReplayPlaybackState.PAUSED
            val isPlaying = repoState.replayState == SyntheticReplayPlaybackState.PLAYING &&
                (repoState.connectionState == LocalMapConnectionState.CONNECTING ||
                    repoState.connectionState == LocalMapConnectionState.WAITING_FOR_MAP ||
                    repoState.connectionState == LocalMapConnectionState.STREAMING ||
                    repoState.connectionState == LocalMapConnectionState.STALE)

            return LocalMapUiState(
                sourceKind = repoState.sourceKind,
                sourceBadgeLabel = badgeLabel,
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
                supportsLiveLan = repoState.supportsLiveLan,
                mapProvenance = repoState.mapProvenance,
                importedSnapshotId = repoState.importedSnapshotId,
                isImportedOfflineSnapshot = isImported,
                canClearImportedSnapshot = isImported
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
