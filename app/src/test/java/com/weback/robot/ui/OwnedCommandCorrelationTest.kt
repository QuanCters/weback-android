package com.weback.robot.ui

import com.weback.robot.core.MonotonicClock
import com.weback.robot.domain.model.CommandExecutionState
import com.weback.robot.domain.model.CommandResult
import com.weback.robot.domain.model.RobotCommand
import com.weback.robot.domain.model.RobotMode
import com.weback.robot.domain.model.RobotState
import com.weback.robot.testutils.TestDispatcherProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class OwnedCommandCorrelationTest {
    @Test fun submittingOwnerMustMatchBothCommandAndIdBeforeAndAfterAcceptance() = runTest {
        val transport = AcceptanceFixture().apply { acceptInline = false }
        val dashboard = DashboardViewModel(
            transport, TestDispatcherProvider(StandardTestDispatcher(testScheduler)),
            backgroundScope, MonotonicClock { testScheduler.currentTime }
        )
        dashboard.onIntent(DashboardIntent.Clean)
        testScheduler.runCurrent()

        val sent = listOf(1L to RobotCommand.CLEAN)
        val unrelatedReply = CommandResult.Acknowledged(RobotState(mode = RobotMode.FAULT, errorCode = 71))
        fun assertMismatchesAreIgnored(expected: CommandExecutionState.InFlight) {
            assertEquals(expected, dashboard.uiState.value.commandState)
            val before = dashboard.uiState.value
            for ((id, command) in listOf(1L to RobotCommand.DOCK, 2L to RobotCommand.CLEAN)) {
                dashboard.settleCommandResult(command, id, unrelatedReply)
                testScheduler.runCurrent()
                assertEquals(before, dashboard.uiState.value)
                assertEquals(sent, transport.calls)
            }
        }

        assertMismatchesAreIgnored(CommandExecutionState.Pending(RobotCommand.CLEAN, 1L, 0L))
        transport.acceptances.single().invoke()
        testScheduler.runCurrent()
        assertMismatchesAreIgnored(CommandExecutionState.TransportAccepted(RobotCommand.CLEAN, 1L))

        transport.replies.single().complete(CommandResult.Acknowledged(RobotState(mode = RobotMode.CLEAN)))
        testScheduler.runCurrent()
        assertEquals(CommandExecutionState.Acknowledged(RobotCommand.CLEAN, 1L, 0L), dashboard.uiState.value.commandState)
        assertEquals(RobotMode.CLEAN, dashboard.uiState.value.mode)
        assertEquals(sent, transport.calls)
    }
}
