package com.weback.robot.schedule

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import com.weback.robot.protocol.RobotTransport
import com.weback.robot.protocol.SimulatorRobotTransport
import java.util.WeakHashMap

private val sessions = WeakHashMap<SimulatorRobotTransport, SimulatorSchedules>()

internal fun simulatorSchedules(
    transport: SimulatorRobotTransport,
    create: () -> SimulatorSchedules = { SimulatorSchedules(lifetime = transport.simulatorLifetime) }
): SimulatorSchedules = synchronized(sessions) { sessions.getOrPut(transport, create) }

internal fun scheduleContent(transport: RobotTransport): (@Composable () -> Unit)? {
    if (transport !is SimulatorRobotTransport) return null
    if (!transport.simulatorLifetime.isActive) return null
    val schedules = simulatorSchedules(transport)
    return { key(schedules) { SchedulePanel(schedules) } }
}
