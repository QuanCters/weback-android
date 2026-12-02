package com.weback.robot.protocol

import com.weback.robot.domain.control.RobotStateMachine
import com.weback.robot.domain.control.TransitionDecision
import com.weback.robot.domain.model.CommandExecutionState
import com.weback.robot.domain.model.CommandRejectionReason
import com.weback.robot.domain.model.CommandResult
import com.weback.robot.domain.model.RobotCommand
import com.weback.robot.domain.model.RobotState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Command admission and feedback for one simulator transport lifetime. */
internal class SimulatorCommandSession(initial: RobotState) {
    data class Snapshot(
        val robot: RobotState,
        val command: CommandExecutionState = CommandExecutionState.Idle,
        val conflictingCommand: RobotCommand? = null,
        val rejectionState: RobotState? = null,
        val reserved: Boolean = false
    ) {
        val notice: String?
            get() {
                val active = command as? CommandExecutionState.InFlight ?: return null
                val blocked = conflictingCommand ?: return null
                return "${CommandRejectionReason.COMMAND_IN_FLIGHT.name}: ${active.command.name} is still pending; ${blocked.name} blocked."
            }
    }

    private val current = MutableStateFlow(Snapshot(initial))
    val state = current.asStateFlow()
    private var observed = initial
    private var telemetryVersion = 0L
    private var submittedVersion = 0L
    private var nextId = 1L
    private var owner: Any? = null

    // Read under the session lock so a slower collector cannot replay obsolete telemetry.
    @Synchronized
    fun observe(read: () -> RobotState) {
        val latest = read()
        if (observed != latest) {
            observed = latest
            telemetryVersion++
            val snapshot = current.value
            val unknown = snapshot.command as? CommandExecutionState.UnknownOutcome
            current.value = if (unknown != null && hasDockReadback(unknown.command)) {
                snapshot.copy(robot = latest, command = unknown.copy(statusReconciled = true))
            } else snapshot.copy(robot = latest)
        }
    }

    // A new terminal dock report settles admission without attributing it to the timed-out command.
    private fun hasDockReadback(command: RobotCommand): Boolean =
        command == RobotCommand.DOCK && telemetryVersion != submittedVersion && observed.hasCurrentStatus && observed.isDocked

    @Synchronized
    fun admit(worker: Any, command: RobotCommand, now: Long, read: () -> RobotState): Long? {
        observe(read)
        val snapshot = current.value
        if (snapshot.reserved) return null
        when (val active = snapshot.command) {
            is CommandExecutionState.UnknownOutcome -> if (!active.statusReconciled) return null
            is CommandExecutionState.InFlight -> {
                if (active.command != command) {
                    current.value = snapshot.copy(conflictingCommand = command)
                }
                return null
            }
            else -> Unit
        }

        val id = nextId++
        return when (val decision = RobotStateMachine.evaluateTransition(snapshot.robot, command)) {
            is TransitionDecision.Rejected -> {
                current.value = Snapshot(
                    snapshot.robot,
                    CommandExecutionState.Rejected(command, id, decision.reason, decision.message, now),
                    rejectionState = snapshot.robot
                )
                null
            }
            is TransitionDecision.Accepted -> {
                owner = worker
                submittedVersion = telemetryVersion
                current.value = Snapshot(snapshot.robot, CommandExecutionState.Pending(command, id, now))
                id
            }
        }
    }

    // Settings and single-step transport callers reserve the same ID sequence as dashboard motion.
    @Synchronized
    fun reserve(worker: Any): Long? {
        val snapshot = current.value
        val active = snapshot.command
        if (owner != null || snapshot.reserved || active is CommandExecutionState.InFlight ||
            active is CommandExecutionState.UnknownOutcome && !active.statusReconciled) return null
        val id = nextId++
        owner = worker
        current.value = snapshot.copy(reserved = true, conflictingCommand = null)
        return id
    }

    @Synchronized
    fun releaseReservation(worker: Any) {
        if (owner === worker && current.value.reserved) {
            owner = null
            current.value = current.value.copy(reserved = false)
        }
    }

    @Synchronized
    fun ownsPending(worker: Any, command: RobotCommand, id: Long): Boolean {
        val pending = current.value.command as? CommandExecutionState.Pending ?: return false
        return owner === worker && pending.command == command && pending.commandId == id
    }

    // A queued intent can lose its eligibility before the dispatch worker starts.
    @Synchronized
    fun prepareDispatch(worker: Any, command: RobotCommand, id: Long, now: Long, read: () -> RobotState): Boolean {
        observe(read)
        val snapshot = current.value
        if (!ownsPending(worker, command, id)) return false
        val transition = RobotStateMachine.evaluateTransition(snapshot.robot, command)
        if (transition is TransitionDecision.Rejected) {
            owner = null
            current.value = Snapshot(
                snapshot.robot,
                CommandExecutionState.Rejected(command, id, transition.reason, transition.message, now),
                rejectionState = snapshot.robot
            )
            return false
        }
        return true
    }

    @Synchronized
    fun dismiss() {
        val snapshot = current.value
        current.value = when (snapshot.command) {
            is CommandExecutionState.Rejected, is CommandExecutionState.Acknowledged -> snapshot.copy(
                command = CommandExecutionState.Idle, conflictingCommand = null, rejectionState = null
            )
            else -> snapshot.copy(conflictingCommand = null)
        }
    }

    @Synchronized
    fun accept(worker: Any, id: Long) {
        val snapshot = current.value
        val pending = snapshot.command as? CommandExecutionState.Pending ?: return
        if (owner === worker && pending.commandId == id) {
            current.value = snapshot.copy(command = CommandExecutionState.TransportAccepted(pending.command, id))
        }
    }

    @Synchronized
    fun settle(worker: Any, command: RobotCommand, id: Long, result: CommandResult?, now: Long, read: () -> RobotState) {
        val active = current.value.command as? CommandExecutionState.InFlight ?: return
        if (owner !== worker || active.commandId != id || active.command != command) return
        observe(read)
        val uncertain = active is CommandExecutionState.TransportAccepted &&
            (result == null || result is CommandResult.Rejected &&
                (result.reason == CommandRejectionReason.TIMEOUT || result.reason == CommandRejectionReason.TRANSPORT_ERROR))
        val outcome = when {
            uncertain -> CommandExecutionState.UnknownOutcome(command, id, now, statusReconciled = hasDockReadback(command))
            result is CommandResult.Acknowledged -> CommandExecutionState.Acknowledged(command, id, now)
            result is CommandResult.Rejected -> CommandExecutionState.Rejected(command, id, result.reason, result.message, now)
            else -> CommandExecutionState.Idle // Cancelled before acceptance.
        }
        val robot = if (result is CommandResult.Acknowledged && telemetryVersion == submittedVersion) {
            result.resultingState
        } else current.value.robot
        owner = null
        current.value = Snapshot(robot, outcome)
    }
}
