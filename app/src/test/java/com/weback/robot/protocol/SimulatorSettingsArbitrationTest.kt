package com.weback.robot.protocol

import com.weback.robot.core.MonotonicClock
import com.weback.robot.domain.model.*
import com.weback.robot.domain.settings.*
import com.weback.robot.domain.settings.SimulatorSetting.WATER
import com.weback.robot.testutils.TestDispatcherProvider
import com.weback.robot.ui.DashboardIntent
import com.weback.robot.ui.DashboardViewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class SimulatorSettingsArbitrationTest {
    private fun TestScope.fixture(onWrite: (SettingRequest) -> Unit = {}) = SimulatorRobotTransport(
        RobotState(), TestDispatcherProvider(StandardTestDispatcher(testScheduler)),
        SimulatorConfig(), MonotonicClock { testScheduler.currentTime },
        SimulatorSettingsProfile(supportsWater = true, tankPresent = true), autoReportSettings = false, onFixtureWrite = onWrite
    )

    private fun settingFirst(timeout: Boolean) = runTest {
        fixture().use { sim ->
            val transport: RobotTransport = sim
            val request = sim.submitSetting(WATER, 23)!!
            if (timeout) advanceTimeBy(5001)
            val before = sim.settingFeedback.value
            assertEquals(if (timeout) SettingStatus.Uncertain else SettingStatus.Pending, before.status)
            val result = transport.sendCommand(RobotCommand.CLEAN)
            assertEquals("Motion committed while water request outstanding", RobotMode.DOCK, sim.robotState.value.mode)
            assertEquals(CommandRejectionReason.COMMAND_IN_FLIGHT, (result as CommandResult.Rejected).reason)
            assertSame(request, sim.settingFeedback.value.request)
            assertEquals(before, sim.settingFeedback.value)
            assertNull(sim.submitSetting(WATER, 7))
            sim.receiveSettingReport(request, WATER, 23)
            assertEquals(mapOf(WATER to 23), sim.settingFeedback.value.reported)
            assertEquals(2L, sim.submitSetting(WATER, 7)!!.id)
        }
    }

    @Test fun pendingSettingBlocksPublicMotion() = settingFirst(false)
    @Test fun uncertainSettingBlocksPublicMotion() = settingFirst(true)

    @Test fun directMotionReservesOneIdBeforeAckDelay() = runTest {
        fixture().use { sim ->
            val transport: RobotTransport = sim
            sim.injectNextCommandRejection(CommandRejectionReason.TRANSPORT_REJECTED, "fixture")
            val motion = async { transport.sendCommand(RobotCommand.CLEAN, 99L) { fail("single-step simulator") } }
            runCurrent()
            assertEquals(RobotMode.DOCK, sim.robotState.value.mode)
            assertNull("Outstanding direct CLEAN must own admission", sim.submitSetting(WATER, 23))
            assertEquals(CommandRejectionReason.TRANSPORT_REJECTED, (motion.await() as CommandResult.Rejected).reason)
            assertEquals(2L, sim.submitSetting(WATER, 23)!!.id)
        }
    }

    @Test fun acceptedUnresolvedMotionBlocksBothPublicMotionAndSetting() = runTest {
        fixture().use { sim ->
            val owner = Any()
            val session = sim.commandSession
            val id = session.admit(owner, RobotCommand.CLEAN, 0) { sim.robotState.value }!!
            session.accept(owner, id)
            session.settle(owner, RobotCommand.CLEAN, id, null, 5001) { sim.robotState.value }
            val before = session.state.value.command
            assertTrue(before is CommandExecutionState.UnknownOutcome)
            assertNull(sim.submitSetting(WATER, 23))
            val transport: RobotTransport = sim
            assertTrue(transport.sendCommand(RobotCommand.CLEAN) is CommandResult.Rejected)
            assertEquals(before, session.state.value.command)
            assertEquals(RobotMode.DOCK, sim.robotState.value.mode)
        }
    }

    @Test fun fixtureAcceptanceAloneCannotConfirmOrResend() = runTest {
        val writes = mutableListOf<SettingRequest>()
        fixture { writes.add(it) }.use { sim ->
            val first = sim.submitSetting(WATER, 7)!!
            advanceTimeBy(251)
            sim.receiveSettingReport(first, WATER, 7)
            val second = sim.submitSetting(WATER, 23)!!
            advanceTimeBy(251)
            assertEquals(listOf(first, second), writes)
            assertEquals(SettingRequest(2L, WATER, 23), writes.last())
            assertEquals(SettingStatus.Pending, sim.settingFeedback.value.status)
            assertEquals(mapOf(WATER to 7), sim.settingFeedback.value.reported)
            advanceTimeBy(5001)
            sim.receiveSettingReport(first, WATER, 23)
            assertEquals(SettingStatus.Uncertain, sim.settingFeedback.value.status)
            assertEquals(mapOf(WATER to 7), sim.settingFeedback.value.reported)
            sim.receiveSettingReport(second, WATER, 23)
            assertEquals(SettingStatus.Applied, sim.settingFeedback.value.status)
            assertEquals(mapOf(WATER to 23), sim.settingFeedback.value.reported)
            advanceTimeBy(5001)
            assertEquals(listOf(first, second), writes)
        }
    }

    @Test fun closeBeforeFixtureAcceptanceCancelsWriteAndLateReport() = runTest {
        val writes = mutableListOf<SettingRequest>()
        fixture { writes.add(it) }.use { sim ->
            val request = sim.submitSetting(WATER, 23)!!
            sim.close()
            advanceTimeBy(6000)
            sim.receiveSettingReport(request, WATER, 23)
            assertEquals(SettingStatus.Uncertain, sim.settingFeedback.value.status)
            assertTrue(sim.settingFeedback.value.reported.isEmpty())
            assertTrue(writes.isEmpty())
            val result = (sim as RobotTransport).sendCommand(RobotCommand.CLEAN)
            assertEquals(CommandRejectionReason.TRANSPORT_ERROR, (result as CommandResult.Rejected).reason)
        }
    }

    @Test fun cancelledDirectCallReleasesOnlyItsReservation() = runTest {
        fixture().use { sim ->
            val motion = async { (sim as RobotTransport).sendCommand(RobotCommand.CLEAN) }
            runCurrent()
            assertNull(sim.submitSetting(WATER, 23))
            motion.cancel()
            motion.join()
            assertEquals(RobotMode.DOCK, sim.robotState.value.mode)
            assertEquals(2L, sim.submitSetting(WATER, 23)!!.id)
        }
    }

    @Test fun dashboardHandoffRequiresTheAdmittedOwnerAndId() = runTest {
        fixture().use { sim ->
            val owner = Any()
            val session = sim.commandSession
            val id = session.admit(owner, RobotCommand.CLEAN, 0) { sim.robotState.value }!!
            assertNull(sim.submitOwnedIfOpen(RobotCommand.CLEAN, Any(), id))
            assertNull(sim.submitOwnedIfOpen(RobotCommand.CLEAN, owner, id + 1))
            assertNull(sim.submitOwnedIfOpen(RobotCommand.PAUSE, owner, id))
            assertNull(sim.submitSetting(WATER, 23))
            assertEquals(RobotMode.DOCK, sim.robotState.value.mode)
            val result = sim.submitOwnedIfOpen(RobotCommand.CLEAN, owner, id)
            assertTrue(result is CommandResult.Acknowledged)
            session.settle(owner, RobotCommand.CLEAN, id, result, 250L) { sim.robotState.value }
            assertEquals(id, (session.state.value.command as CommandExecutionState.Acknowledged).commandId)
        }
    }

    @Test fun normalDashboardDispatchUsesExactlyItsAdmittedId() = runTest {
        fixture().use { sim ->
            val request = sim.submitSetting(WATER, 7)!!
            sim.receiveSettingReport(request, WATER, 7)
            sim.injectNextCommandRejection(CommandRejectionReason.TRANSPORT_REJECTED, "fixture")
            val dashboard = DashboardViewModel(
                sim, TestDispatcherProvider(StandardTestDispatcher(testScheduler)), backgroundScope,
                MonotonicClock { testScheduler.currentTime }
            )
            dashboard.onIntent(DashboardIntent.Clean)
            runCurrent()
            val pending = dashboard.uiState.value.commandState as CommandExecutionState.Pending
            assertEquals(2L, pending.commandId)
            assertNull(sim.submitSetting(WATER, 23))
            advanceTimeBy(251)
            val result = dashboard.uiState.value.commandState as CommandExecutionState.Rejected
            assertEquals(2L, result.commandId)
            assertEquals(CommandRejectionReason.TRANSPORT_REJECTED, result.reason)
            assertEquals(3L, sim.submitSetting(WATER, 23)!!.id)
        }
    }
}
