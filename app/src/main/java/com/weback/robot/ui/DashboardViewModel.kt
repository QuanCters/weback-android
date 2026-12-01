package com.weback.robot.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.weback.robot.core.DispatcherProvider
import com.weback.robot.core.MonotonicClock
import com.weback.robot.core.SystemMonotonicClock
import com.weback.robot.domain.model.CommandExecutionState
import com.weback.robot.domain.model.CommandRejectionReason
import com.weback.robot.domain.model.CommandResult
import com.weback.robot.domain.model.ControlAvailability
import com.weback.robot.domain.model.RobotCommand
import com.weback.robot.domain.model.RobotMode
import com.weback.robot.domain.model.RobotState
import com.weback.robot.protocol.RobotTransport
import com.weback.robot.protocol.SimulatorCommandSession
import com.weback.robot.protocol.SimulatorRobotTransport
import com.weback.robot.protocol.dashboardCommandSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

/**
 * Unidirectional user intents accepted by [DashboardViewModel].
 */
sealed interface DashboardIntent {
    data object Clean : DashboardIntent
    data object Pause : DashboardIntent
    data object Resume : DashboardIntent
    data object Dock : DashboardIntent
    data object DismissCommandFeedback : DashboardIntent
}

/**
 * Immutable UI state preserving FCT-001 telemetry fields while adding FCT-002 control lifecycle.
 */
data class RobotUiState(
    val robotName: String = "WeBack Simulator Robot",
    val batteryPercentage: Int = 100,
    val mode: RobotMode = RobotMode.DOCK,
    val isDocked: Boolean = true,
    val isDustbinClean: Boolean = true,
    val isSimulator: Boolean = true,
    val appVersion: String = DashboardViewModel.DEFAULT_APP_VERSION,
    val errorCode: Int = 0,
    val isFault: Boolean = false,
    val statusSummary: String = "Simulator Active (Offline)",
    val commandState: CommandExecutionState = CommandExecutionState.Idle,
    val busyConflictNotice: String? = null,
    val controls: ControlAvailability = ControlAvailability.from(RobotState(), CommandExecutionState.Idle),
    val hasCurrentStatus: Boolean = true,
    val conflictingCommand: RobotCommand? = null,
    val rejectionState: RobotState? = null
)

/**
 * Projects the shared simulator session and runs admitted sends in the submitting dashboard scope.
 */
class DashboardViewModel(
    private val robotTransport: RobotTransport,
    private val dispatchers: DispatcherProvider,
    coroutineScope: CoroutineScope? = null,
    private val clock: MonotonicClock = SystemMonotonicClock,
    private val commandTimeoutMs: Long = DEFAULT_COMMAND_TIMEOUT_MS,
    private val appVersion: String = DEFAULT_APP_VERSION
) : ViewModel() {

    init {
        require(commandTimeoutMs > 0L) { "commandTimeoutMs must be > 0, got $commandTimeoutMs" }
    }

    private val scope = coroutineScope ?: viewModelScope
    private val session = robotTransport.dashboardCommandSession().also {
        it.observe { robotTransport.robotState.value }
    }
    internal val simulatorSettingsSource: SimulatorRobotTransport?
        get() = robotTransport as? SimulatorRobotTransport

    private val worker = Any()
    private val _uiState = MutableStateFlow(buildUiState(session.state.value))
    val uiState: StateFlow<RobotUiState> = _uiState.asStateFlow()

    // Intent callers and cancellation cleanup can read their projection synchronously.
    @Synchronized
    private fun refresh() {
        _uiState.value = buildUiState(session.state.value)
    }

    init {
        scope.launch(dispatchers.main) {
            session.state.collect { refresh() }
        }
        scope.launch(dispatchers.main) {
            robotTransport.robotState.collect { session.observe { robotTransport.robotState.value } }
        }
    }

    fun onIntent(intent: DashboardIntent) {
        val command = when (intent) {
            DashboardIntent.Clean -> RobotCommand.CLEAN
            DashboardIntent.Pause -> RobotCommand.PAUSE
            DashboardIntent.Resume -> RobotCommand.RESUME
            DashboardIntent.Dock -> RobotCommand.DOCK
            DashboardIntent.DismissCommandFeedback -> {
                session.dismiss()
                refresh()
                return
            }
        }

        if (!scope.isActive) return
        val id = session.admit(worker, command, clock.elapsedMs()) { robotTransport.robotState.value }
        refresh()
        if (id != null) dispatchPendingCommand(command, id)
    }

    private fun dispatchPendingCommand(command: RobotCommand, commandId: Long) {
        val commandSession = session
        val submittingOwner = worker
        val job = scope.launch(dispatchers.main) {
            if (!commandSession.prepareDispatch(submittingOwner, command, commandId, clock.elapsedMs()) { robotTransport.robotState.value }) {
                refresh()
                return@launch
            }
            try {
                val result = withTimeout(commandTimeoutMs) {
                    if (robotTransport is SimulatorRobotTransport) {
                        robotTransport.submitOwnedIfOpen(command, submittingOwner, commandId) ?: CommandResult.Rejected(
                            CommandRejectionReason.INVALID_TRANSITION, "Current simulator status is unavailable."
                        )
                    } else {
                        robotTransport.sendCommand(command, commandId) { commandSession.accept(submittingOwner, commandId) }
                    }
                }
                settleCommandResult(command, commandId, result)
            } catch (timeout: TimeoutCancellationException) {
                if (!coroutineContext.isActive) {
                    settle(command, commandId, null)
                    throw timeout
                }
                settle(command, commandId, CommandResult.Rejected(
                    CommandRejectionReason.TIMEOUT,
                    timeout.message?.takeIf { it.isNotBlank() }
                        ?: "Command ${command.name} timed out after ${commandTimeoutMs}ms."
                ))
            } catch (ce: CancellationException) {
                settle(command, commandId, null)
                throw ce
            } catch (throwable: Throwable) {
                settle(command, commandId, CommandResult.Rejected(
                    CommandRejectionReason.TRANSPORT_ERROR,
                    throwable.message?.takeIf { it.isNotBlank() }
                        ?: "Unexpected transport failure: ${throwable::class.simpleName}"
                ))
            }
        }
        job.invokeOnCompletion { cause ->
            if (cause is CancellationException) settle(command, commandId, null)
        }
    }

    internal fun settleCommandResult(command: RobotCommand, commandId: Long, result: CommandResult) {
        settle(command, commandId, result)
    }

    private fun settle(command: RobotCommand, commandId: Long, result: CommandResult?) {
        session.settle(worker, command, commandId, result, clock.elapsedMs()) { robotTransport.robotState.value }
        refresh()
    }

    private fun buildUiState(snapshot: SimulatorCommandSession.Snapshot): RobotUiState {
        val robotState = snapshot.robot
        val commandState = snapshot.command
        val summary = if (robotState.isFault) {
            "Simulator Fault (Error ${robotState.errorCode}) — Offline"
        } else {
            "Simulator Active (Offline)"
        }
        return RobotUiState(
            robotName = robotState.name,
            batteryPercentage = robotState.batteryPercentage,
            mode = robotState.mode,
            isDocked = robotState.isDocked,
            isDustbinClean = robotState.isDustbinClean,
            isSimulator = true,
            appVersion = appVersion,
            errorCode = robotState.errorCode,
            hasCurrentStatus = robotState.hasCurrentStatus,
            isFault = robotState.isFault,
            statusSummary = summary,
            commandState = commandState,
            busyConflictNotice = snapshot.notice,
            conflictingCommand = snapshot.conflictingCommand,
            rejectionState = snapshot.rejectionState,
            controls = if (snapshot.reserved) ControlAvailability.ALL_DISABLED else ControlAvailability.from(robotState, commandState)
        )
    }

    companion object {
        const val DEFAULT_COMMAND_TIMEOUT_MS = 5_000L
        const val DEFAULT_APP_VERSION = "v0.1.0-alpha (FCT-002 Simulated Robot Control)"
    }

    class Factory(
        private val robotTransport: RobotTransport,
        private val dispatchers: DispatcherProvider,
        private val clock: MonotonicClock = SystemMonotonicClock,
        private val commandTimeoutMs: Long = DEFAULT_COMMAND_TIMEOUT_MS,
        private val appVersion: String = DEFAULT_APP_VERSION
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return DashboardViewModel(
                robotTransport = robotTransport,
                dispatchers = dispatchers,
                clock = clock,
                commandTimeoutMs = commandTimeoutMs,
                appVersion = appVersion
            ) as T
        }
    }
}
