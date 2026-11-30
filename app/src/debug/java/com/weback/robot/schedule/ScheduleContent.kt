package com.weback.robot.schedule

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import com.weback.robot.protocol.RobotTransport
import com.weback.robot.protocol.SimulatorRobotTransport
import java.util.WeakHashMap

private val sessions = WeakHashMap<SimulatorRobotTransport, SimulatorSchedules>()

internal fun scheduleContent(transport: RobotTransport): (@Composable () -> Unit)? {
    if (transport !is SimulatorRobotTransport) return null
    if (!transport.simulatorLifetime.isActive) return null
    val schedules = synchronized(sessions) {
        sessions.getOrPut(transport) { SimulatorSchedules(lifetime = transport.simulatorLifetime) }
    }
    return { key(schedules) { SchedulePanel(schedules) } }
}
