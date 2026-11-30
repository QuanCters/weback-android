package com.weback.robot.schedule

import com.weback.robot.protocol.SimulatorRobotTransport
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class LocalScheduleBoundaryTest {
    @Test fun receiveOnlyBuildHasNoScheduleEntryOrSimulatorEditor() {
        SimulatorRobotTransport().use { assertNull(scheduleContent(it)) }
        assertThrows(ClassNotFoundException::class.java) {
            Class.forName("com.weback.robot.schedule.SimulatorSchedules")
        }
    }
}
