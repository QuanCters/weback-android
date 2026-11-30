package com.weback.robot.protocol.fixture

import com.weback.robot.domain.device.DeviceCapabilityRegistry
import com.weback.robot.domain.device.ProductOperation
import com.weback.robot.domain.model.CommandExecutionState
import com.weback.robot.domain.model.CommandRejectionReason
import com.weback.robot.domain.model.CommandResult
import com.weback.robot.domain.model.RobotCommand
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A literal endpoint and identity supplied by the in-process fixture. */
internal data class FixtureTarget(val endpoint: String, val identity: String)

internal class FixtureSelection(val target: FixtureTarget, val profile: DeviceCapabilityRegistry)

internal data class FixtureIdentityBinding(
    val selection: FixtureSelection,
    val observed: FixtureTarget,
    val issuedAtMs: Long,
    val expiresAtMs: Long,
    val authorized: Boolean
)

internal fun interface FixtureCommandWriter {
    fun send(command: RobotCommand, complete: (CommandResult) -> Unit)
}

/** The fixture writer records an in-process command and can deliver its reply later. */
internal class SimulatorDeviceCommandSession(
    private val elapsedMs: () -> Long,
    private val writerFor: (FixtureTarget) -> FixtureCommandWriter
) {
    private var active: FixtureSelection? = null
    private var requestId = 0L
    private val state = MutableStateFlow<CommandExecutionState>(CommandExecutionState.Idle)
    val outcome = state.asStateFlow()

    @Synchronized
    fun select(target: FixtureTarget, profile: DeviceCapabilityRegistry): FixtureSelection {
        val selection = FixtureSelection(target, profile)
        active = selection
        state.value = CommandExecutionState.Idle
        return selection
    }

    @Synchronized
    fun disconnect() {
        active = null
        state.value = CommandExecutionState.Idle
    }

    @Synchronized
    fun submit(selection: FixtureSelection, binding: FixtureIdentityBinding?, command: RobotCommand): Boolean {
        val target = selection.target
        val now = elapsedMs()
        if (selection !== active || binding == null || binding.selection !== selection ||
            target.identity.isBlank() || target.endpoint.isBlank() || target != binding.observed ||
            !binding.authorized || !selection.profile.allows(ProductOperation.CLEANING_CONTROL) ||
            binding.issuedAtMs < 0 || now < binding.issuedAtMs || now >= binding.expiresAtMs ||
            state.value is CommandExecutionState.InFlight
        ) return false

        val pending = CommandExecutionState.Pending(command, ++requestId, now)
        state.value = pending
        try {
            if (!canDispatch(binding, pending)) return false
            val writer = writerFor(target)
            if (!canDispatch(binding, pending)) return false
            writer.send(command) { reply -> complete(selection, pending, reply) }
        } catch (failure: Exception) {
            complete(selection, pending, CommandResult.Rejected(
                CommandRejectionReason.TRANSPORT_ERROR, "Simulator writer failed"
            ))
        }
        return true
    }

    // Publishing Pending and constructing the writer can synchronously revoke this binding.
    private fun canDispatch(binding: FixtureIdentityBinding, pending: CommandExecutionState.Pending): Boolean {
        val now = elapsedMs()
        if (active !== binding.selection || state.value !== pending) return false
        if (now >= binding.issuedAtMs && now < binding.expiresAtMs) return true
        state.value = CommandExecutionState.Rejected(
            pending.command, pending.commandId, CommandRejectionReason.TRANSPORT_REJECTED,
            "Simulator binding is no longer fresh", now
        )
        return false
    }

    @Synchronized
    private fun complete(selection: FixtureSelection, pending: CommandExecutionState.Pending, reply: CommandResult) {
        if (active !== selection || state.value != pending) return
        state.value = when (reply) {
            is CommandResult.Acknowledged ->
                CommandExecutionState.Acknowledged(pending.command, pending.commandId, elapsedMs())
            is CommandResult.Rejected ->
                CommandExecutionState.Rejected(pending.command, pending.commandId, reply.reason, reply.message, elapsedMs())
        }
    }
}
