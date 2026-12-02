package com.weback.robot.protocol

import com.weback.robot.core.DefaultDispatcherProvider
import com.weback.robot.core.DispatcherProvider
import com.weback.robot.core.MonotonicClock
import com.weback.robot.core.SystemMonotonicClock
import com.weback.robot.domain.control.RobotStateMachine
import com.weback.robot.domain.control.TransitionDecision
import com.weback.robot.domain.model.CommandRejectionReason
import com.weback.robot.domain.model.CommandResult
import com.weback.robot.domain.model.RobotCommand
import com.weback.robot.domain.model.RobotMode
import com.weback.robot.domain.model.RobotState
import com.weback.robot.domain.model.SimulatorErrorCodes
import com.weback.robot.domain.settings.SettingFeedback
import com.weback.robot.domain.settings.SettingRequest
import com.weback.robot.domain.settings.SettingStatus
import com.weback.robot.domain.settings.SimulatorSetting
import com.weback.robot.domain.settings.SimulatorSettingsProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Deterministic offline simulator implementing unified [stateMutex] mutation ownership,
 * generation-scoped virtual-time progression, and explicit [close] lifecycle cleanup.
 */
class SimulatorRobotTransport private constructor(
    initialState: RobotState,
    dispatcherProvider: DispatcherProvider,
    private val config: SimulatorConfig,
    private val clock: MonotonicClock,
    internal val settingsProfile: SimulatorSettingsProfile,
    private val autoReportSettings: Boolean,
    private val onFixtureWrite: (SettingRequest) -> Unit,
    locateWriter: SimulatorLocateWriter?
) : RobotTransport, AutoCloseable {

    internal constructor(
        initialState: RobotState,
        dispatcherProvider: DispatcherProvider,
        config: SimulatorConfig,
        clock: MonotonicClock,
        settingsProfile: SimulatorSettingsProfile,
        autoReportSettings: Boolean,
        onFixtureWrite: (SettingRequest) -> Unit
    ) : this(initialState, dispatcherProvider, config, clock, settingsProfile, autoReportSettings, onFixtureWrite, null)

    internal constructor(
        initialState: RobotState,
        dispatcherProvider: DispatcherProvider,
        config: SimulatorConfig,
        clock: MonotonicClock,
        settingsProfile: SimulatorSettingsProfile,
        autoReportSettings: Boolean = true
    ) : this(initialState, dispatcherProvider, config, clock, settingsProfile, autoReportSettings, {})

    constructor(
        initialState: RobotState = RobotState(),
        dispatcherProvider: DispatcherProvider = DefaultDispatcherProvider(),
        config: SimulatorConfig = SimulatorConfig(),
        clock: MonotonicClock = SystemMonotonicClock
    ) : this(initialState, dispatcherProvider, config, clock, SimulatorSettingsProfile())

    internal constructor(settingsProfile: SimulatorSettingsProfile) : this(
        RobotState(), DefaultDispatcherProvider(), SimulatorConfig(), SystemMonotonicClock, settingsProfile
    )

    internal constructor(
        settingsProfile: SimulatorSettingsProfile,
        locateWriter: SimulatorLocateWriter,
        dispatcherProvider: DispatcherProvider = DefaultDispatcherProvider()
    ) : this(RobotState(), dispatcherProvider, SimulatorConfig(), SystemMonotonicClock, settingsProfile, true, {}, locateWriter)

    private val directSendMutex = Mutex()
    private val stateMutex = Mutex()
    private val commitLock = Any()
    private val scope = CoroutineScope(SupervisorJob() + dispatcherProvider.default)
    internal val simulatorLifetime: Job get() = scope.coroutineContext.job

    private val _robotState = MutableStateFlow(normalizeState(initialState))
    override val robotState: StateFlow<RobotState> = _robotState.asStateFlow()

    private val fixtureWrites = mutableMapOf<SimulatorSetting, SettingRequest>()
    private val settingOwner = Any()
    private val feedback = MutableStateFlow(SettingFeedback(reported =
        settingsProfile.initialSoundEnabled?.let { mapOf(SimulatorSetting.SOUND to if (it) 1 else 0) }
            ?: emptyMap()))
    internal val settingFeedback = feedback.asStateFlow()

    internal val commandSession by lazy { SimulatorCommandSession(robotState.value) }
    internal val locate = locateWriter?.let { SimulatorLocate(commandSession, scope, commitLock, config.ackDelayMs, it) }

    private var stateGeneration: Long = 0L

    private var activeSimulationJob: Job? = null
    private var nextCommandRejection: CommandResult.Rejected? = null
    private var nextCommandException: Throwable? = null

    @Volatile
    private var closed: Boolean = false

    init {
        synchronized(commitLock) {
            val current = _robotState.value
            activeSimulationJob = launchSimulationForStateLocked(current, stateGeneration)
        }
    }

    internal fun submitSetting(setting: SimulatorSetting, key: Int): SettingRequest? {
        val request = synchronized(commitLock) {
            if (closed || !settingsProfile.canApply(setting, key, robotState.value)) return null
            val id = commandSession.reserve(settingOwner) ?: return null
            SettingRequest(id, setting, key).also {
                feedback.value = feedback.value.copy(request = it, status = SettingStatus.Pending)
            }
        }
        scope.launch {
            delay(config.ackDelayMs)
            synchronized(commitLock) {
                if (!closed && feedback.value.request === request &&
                    feedback.value.status in setOf(SettingStatus.Pending, SettingStatus.Uncertain)) {
                    if (!settingsProfile.canApply(setting, key, robotState.value)) {
                        rejectSetting(request)
                        return@synchronized
                    }
                    fixtureWrites[setting] = request
                    onFixtureWrite(request)
                    if (autoReportSettings) receiveSettingReport(request, setting, fixtureWrites.getValue(setting).key)
                }
            }
        }
        scope.launch {
            delay(5_000L)
            synchronized(commitLock) {
                if (!closed && feedback.value.request === request && feedback.value.status == SettingStatus.Pending) {
                    feedback.value = feedback.value.copy(status = SettingStatus.Uncertain)
                }
            }
        }
        return request
    }

    // The simulator callback retains the original lifetime-specific request token.
    internal fun receiveSettingReport(request: SettingRequest, setting: SimulatorSetting, value: Int) {
        synchronized(commitLock) {
            val current = feedback.value
            if (closed || current.request !== request || setting != request.setting ||
                current.status !in setOf(SettingStatus.Pending, SettingStatus.Uncertain)) return
            val requiresWrite = setting == SimulatorSetting.MODE || setting == SimulatorSetting.SOUND
            if (requiresWrite && value == request.key && fixtureWrites[setting] !== request) return
            when {
                value == request.key -> feedback.value = current.copy(
                    status = SettingStatus.Applied, reported = current.reported + (setting to value)
                )
                else -> {
                    feedback.value = current.copy(status = SettingStatus.Uncertain)
                    return
                }
            }
            commandSession.releaseReservation(settingOwner)
        }
    }

    internal fun rejectSetting(request: SettingRequest) {
        synchronized(commitLock) {
            val current = feedback.value
            if (closed || current.request !== request ||
                current.status !in setOf(SettingStatus.Pending, SettingStatus.Uncertain)) return
            feedback.value = current.copy(status = SettingStatus.Rejected)
            commandSession.releaseReservation(settingOwner)
        }
    }

    /**
     * Register one simulator command with its submitting coroutine while the simulator is open.
     * Registration and close are ordered by commitLock. Starting the lazy child outside the
     * monitor keeps dispatchers, suspension and stateMutex acquisition out of the handoff.
     */
    internal suspend fun submitOwnedIfOpen(command: RobotCommand, owner: Any, id: Long): CommandResult? = coroutineScope {
        val submitted = synchronized(commitLock) {
            if (closed || !commandSession.ownsPending(owner, command, id)) null
            else async(start = CoroutineStart.LAZY) { completeSubmittedCommand(command) }
        }
        submitted?.await()
    }

    override suspend fun sendCommand(command: RobotCommand): CommandResult = directSendMutex.withLock {
        currentCoroutineContext().ensureActive()
        // Legacy callers validate at commit time, including consecutive calls and injected failures.
        val owner = Any()
        synchronized(commitLock) {
            if (closed) return@withLock CommandResult.Rejected(
                CommandRejectionReason.TRANSPORT_ERROR, "Simulator transport has been closed.", clock.elapsedMs()
            )
            commandSession.observe { robotState.value }
            if (commandSession.reserve(owner) == null) return@withLock CommandResult.Rejected(
                CommandRejectionReason.COMMAND_IN_FLIGHT, "Another command owns this simulator.", clock.elapsedMs()
            )
        }
        try {
            completeSubmittedCommand(command)
        } finally {
            commandSession.releaseReservation(owner)
        }
    }

    private suspend fun completeSubmittedCommand(command: RobotCommand): CommandResult {
        if (config.ackDelayMs > 0L) {
            delay(config.ackDelayMs)
        }

        // Simulator command commit point: atomic validation, close-ordering, and state update.
        return stateMutex.withLock {
            synchronized(commitLock) {
                if (closed) {
                    return@synchronized CommandResult.Rejected(
                        reason = CommandRejectionReason.TRANSPORT_ERROR,
                        message = "Simulator transport has been closed.",
                        settledAtMs = clock.elapsedMs()
                    )
                }

                nextCommandException?.let { throwable ->
                    nextCommandException = null
                    throw throwable
                }

                nextCommandRejection?.let { injected ->
                    nextCommandRejection = null
                    return@synchronized injected.copy(settledAtMs = clock.elapsedMs())
                }

                val current = _robotState.value
                when (val decision = RobotStateMachine.evaluateTransition(current, command)) {
                    is TransitionDecision.Rejected -> CommandResult.Rejected(
                        reason = decision.reason,
                        message = decision.message,
                        settledAtMs = clock.elapsedMs()
                    )
                    is TransitionDecision.Accepted -> {
                        val settledAtMs = clock.elapsedMs()
                        val updated = current.copy(mode = decision.targetMode)
                        commitStateLocked(updated)
                        CommandResult.Acknowledged(
                            resultingState = _robotState.value,
                            settledAtMs = settledAtMs
                        )
                    }
                }
            }
        }
    }

    suspend fun injectNextCommandRejection(
        reason: CommandRejectionReason,
        message: String
    ) {
        stateMutex.withLock {
            synchronized(commitLock) {
                if (closed) return@synchronized
                nextCommandRejection = CommandResult.Rejected(
                    reason = reason,
                    message = message,
                    settledAtMs = 0L
                )
            }
        }
    }

    suspend fun injectNextCommandException(throwable: Throwable) {
        stateMutex.withLock {
            synchronized(commitLock) {
                if (closed) return@synchronized
                nextCommandException = throwable
            }
        }
    }

    suspend fun injectFault(
        errorCode: Int = SimulatorErrorCodes.SYNTHETIC_INJECTED_FAULT
    ) {
        require(errorCode != 0) { "Injected fault errorCode must be nonzero" }
        stateMutex.withLock {
            synchronized(commitLock) {
                if (closed) return@synchronized
                val current = _robotState.value
                commitStateLocked(
                    current.copy(
                        mode = RobotMode.FAULT,
                        errorCode = errorCode
                    )
                )
            }
        }
    }

    fun hasActiveSimulationJob(): Boolean = synchronized(commitLock) {
        !closed && activeSimulationJob?.isActive == true
    }

    override fun close() {
        synchronized(commitLock) {
            if (closed) return
            closed = true
            locate?.close()
            _robotState.value = _robotState.value.copy(hasCurrentStatus = false)
            if (feedback.value.status == SettingStatus.Pending) {
                feedback.value = feedback.value.copy(status = SettingStatus.Uncertain)
            }
            stateGeneration += 1L
            activeSimulationJob?.cancel()
            activeSimulationJob = null
            nextCommandRejection = null
            nextCommandException = null
            scope.cancel()
        }
    }

    private fun commitStateLocked(candidate: RobotState) {
        if (closed) return
        val normalized = normalizeState(candidate)
        _robotState.value = normalized
        stateGeneration += 1L
        activeSimulationJob?.cancel()
        activeSimulationJob = null
        activeSimulationJob = launchSimulationForStateLocked(normalized, stateGeneration)
    }

    private fun launchSimulationForStateLocked(state: RobotState, expectedGeneration: Long): Job? {
        if (closed) return null
        return when (state.mode) {
            RobotMode.CLEAN -> scope.launch {
                while (isActive) {
                    delay(config.cleanBatteryDrainIntervalMs)
                    val shouldContinue = stateMutex.withLock {
                        synchronized(commitLock) {
                            if (closed || stateGeneration != expectedGeneration || _robotState.value.mode != RobotMode.CLEAN) {
                                return@synchronized false
                            }
                            val current = _robotState.value
                            val nextBattery = (current.batteryPercentage.toLong() - config.cleanBatteryDrainStep.toLong())
                                .coerceIn(0L, 100L)
                                .toInt()
                            when {
                                nextBattery == 0 -> {
                                    commitStateLocked(
                                        current.copy(
                                            batteryPercentage = 0,
                                            mode = RobotMode.FAULT,
                                            errorCode = SimulatorErrorCodes.SYNTHETIC_BATTERY_DEPLETED
                                        )
                                    )
                                    false
                                }
                                nextBattery < RobotStateMachine.MIN_CLEAN_BATTERY_PERCENT -> {
                                    commitStateLocked(
                                        current.copy(
                                            batteryPercentage = nextBattery,
                                            mode = RobotMode.RETURNING_DOCK
                                        )
                                    )
                                    false
                                }
                                else -> {
                                    _robotState.value = current.copy(batteryPercentage = nextBattery)
                                    true
                                }
                            }
                        }
                    }
                    if (!shouldContinue) break
                }
            }

            RobotMode.RETURNING_DOCK -> scope.launch {
                delay(config.returnToDockDurationMs)
                stateMutex.withLock {
                    synchronized(commitLock) {
                        if (closed || stateGeneration != expectedGeneration || _robotState.value.mode != RobotMode.RETURNING_DOCK) {
                            return@synchronized
                        }
                        val current = _robotState.value
                        commitStateLocked(current.copy(mode = RobotMode.CHARGING))
                    }
                }
            }

            RobotMode.CHARGING -> scope.launch {
                while (isActive) {
                    delay(config.chargeIntervalMs)
                    val shouldContinue = stateMutex.withLock {
                        synchronized(commitLock) {
                            if (closed || stateGeneration != expectedGeneration || _robotState.value.mode != RobotMode.CHARGING) {
                                return@synchronized false
                            }
                            val current = _robotState.value
                            val nextBattery = (current.batteryPercentage.toLong() + config.chargeStepPercent.toLong())
                                .coerceIn(0L, 100L)
                                .toInt()
                            if (nextBattery == 100) {
                                commitStateLocked(
                                    current.copy(
                                        batteryPercentage = 100,
                                        mode = RobotMode.DOCK
                                    )
                                )
                                false
                            } else {
                                _robotState.value = current.copy(batteryPercentage = nextBattery)
                                true
                            }
                        }
                    }
                    if (!shouldContinue) break
                }
            }

            RobotMode.DOCK,
            RobotMode.PAUSED,
            RobotMode.DORMANT,
            RobotMode.IDLE,
            RobotMode.FAULT -> null
        }
    }

    private fun normalizeState(state: RobotState): RobotState = when {
        state.errorCode != 0 && state.mode != RobotMode.FAULT ->
            state.copy(mode = RobotMode.FAULT)
        state.batteryPercentage == 0 && !state.isDocked && state.mode != RobotMode.FAULT ->
            state.copy(
                mode = RobotMode.FAULT,
                errorCode = SimulatorErrorCodes.SYNTHETIC_BATTERY_DEPLETED
            )
        else -> state
    }
}
