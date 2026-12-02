package com.weback.robot.protocol

import com.weback.robot.core.MonotonicClock
import com.weback.robot.domain.model.RobotCommand
import com.weback.robot.domain.model.RobotState
import com.weback.robot.domain.settings.SettingStatus
import com.weback.robot.domain.settings.SimulatorSetting.*
import com.weback.robot.domain.settings.SimulatorSettingsProfile
import com.weback.robot.testutils.TestDispatcherProvider
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.Assert.*
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class SimulatorSettingSessionTest {
    private val dispatcher = StandardTestDispatcher()
    private fun fixture(state: RobotState = RobotState()) = SimulatorRobotTransport(
        state, TestDispatcherProvider(dispatcher), SimulatorConfig(), MonotonicClock { 0L },
        SimulatorSettingsProfile(supportsWater = true, tankPresent = true), autoReportSettings = false
    )

    @Test fun settingsAndMotionShareAdmissionAndIds() {
        fixture().use { sim ->
            val session = sim.commandSession
            val motion = Any()
            val first = sim.submitSetting(MODE, 31)!!
            assertEquals(1L, first.id)
            assertNull(session.admit(motion, RobotCommand.CLEAN, 0) { sim.robotState.value })
            assertNull(sim.submitSetting(MODE, 31))
            dispatcher.scheduler.advanceTimeBy(251)
            sim.receiveSettingReport(first, MODE, 31)
            assertEquals(2L, session.admit(motion, RobotCommand.CLEAN, 0) { sim.robotState.value })
            assertNull(sim.submitSetting(SUCTION, 4))
            session.settle(motion, RobotCommand.CLEAN, 2L, null, 0) { sim.robotState.value }
            assertEquals(3L, sim.submitSetting(SUCTION, 19)!!.id)
        }
    }

    @Test fun waterReadbackRequiresMatchingLifetimeIdSettingAndValue() {
        fixture().use { sim ->
            assertNull(sim.submitSetting(WATER, 0))
            val first = sim.submitSetting(WATER, 7)!!
            fixture().use { other ->
                val foreign = other.submitSetting(WATER, 7)!!
                sim.receiveSettingReport(foreign, WATER, 7)
            }
            sim.receiveSettingReport(first, SUCTION, 7)
            assertEquals(SettingStatus.Pending, sim.settingFeedback.value.status)
            sim.receiveSettingReport(first, WATER, 7)
            val second = sim.submitSetting(WATER, 23)!!
            sim.receiveSettingReport(first, WATER, 23)
            dispatcher.scheduler.advanceTimeBy(5001)
            assertEquals(SettingStatus.Uncertain, sim.settingFeedback.value.status)
            assertSame(second, sim.settingFeedback.value.request)
            assertNull(sim.commandSession.admit(Any(), RobotCommand.CLEAN, 0L) { sim.robotState.value })
            assertNull(sim.submitSetting(WATER, 23))
            sim.receiveSettingReport(second, WATER, 7)
            assertEquals(mapOf(WATER to 7), sim.settingFeedback.value.reported)
            assertEquals(SettingStatus.Uncertain, sim.settingFeedback.value.status)
            sim.rejectSetting(second)
            assertEquals(SettingStatus.Rejected, sim.settingFeedback.value.status)
            assertEquals(mapOf(WATER to 7), sim.settingFeedback.value.reported)
        }
    }

    @Test fun duplicateModeLabelsPreserveIndependentFixtureKeys() {
        val profile = SimulatorSettingsProfile(spotLabel = "Automatic")
        SimulatorRobotTransport(settingsProfile = profile).use { sim ->
            assertEquals(listOf("Automatic", "Automatic"), profile.choices(MODE).map { it.label })
            assertEquals(31, sim.submitSetting(MODE, 31)!!.key)
        }
    }

    @Test fun closedUnknownOrInvalidNeverSendOrApply() {
        fixture(RobotState(hasCurrentStatus = false)).use { assertNull(it.submitSetting(SUCTION, 4)) }
        fixture().use { sim ->
            assertNull(sim.submitSetting(SUCTION, 5))
            assertNull(sim.submitSetting(MODE, 3))
            val request = sim.submitSetting(SUCTION, 19)!!
            sim.close()
            sim.receiveSettingReport(request, SUCTION, 19)
            assertEquals(SettingStatus.Uncertain, sim.settingFeedback.value.status)
            assertTrue(sim.settingFeedback.value.reported.isEmpty())
            assertNull(sim.submitSetting(SUCTION, 4))
        }
    }
}
