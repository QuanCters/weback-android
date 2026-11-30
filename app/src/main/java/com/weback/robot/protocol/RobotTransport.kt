package com.weback.robot.protocol

import com.weback.robot.domain.control.SimulatorCommandSession
import com.weback.robot.domain.model.CommandResult
import com.weback.robot.domain.model.RobotCommand
import com.weback.robot.domain.model.RobotState
import java.lang.ref.WeakReference
import kotlinx.coroutines.flow.StateFlow

/**
 * Clean-room abstraction for robot state observation and command dispatch.
 */
interface RobotTransport {
    val robotState: StateFlow<RobotState>
    suspend fun sendCommand(command: RobotCommand): CommandResult

    /**
     * A transport with separate acceptance and confirmation signals calls [onAccepted]
     * as soon as it accepts this invocation. The returned result is its terminal reply.
     * Single-step transports keep their existing acknowledgement or rejection semantics.
     */
    suspend fun sendCommand(
        command: RobotCommand,
        commandId: Long,
        onAccepted: () -> Unit
    ): CommandResult = sendCommand(command)
}

internal fun RobotTransport.dashboardCommandSession(): SimulatorCommandSession =
    if (this is SimulatorRobotTransport) commandSession else LegacyTransportSessions.forTransport(this)

// Compatibility for existing injected RobotTransport implementations. Sessions hold no transport reference.
private object LegacyTransportSessions {
    private val entries = mutableListOf<Pair<WeakReference<RobotTransport>, SimulatorCommandSession>>()

    @Synchronized
    fun forTransport(transport: RobotTransport): SimulatorCommandSession {
        entries.removeAll { it.first.get() == null }
        entries.firstOrNull { it.first.get() === transport }?.let { return it.second }
        return SimulatorCommandSession(transport.robotState.value).also {
            entries.add(WeakReference(transport) to it)
        }
    }
}
