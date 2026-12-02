package com.weback.robot.ui.screens

import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.domain.model.RobotMode
import com.weback.robot.domain.model.RobotState
import com.weback.robot.testutils.TestDispatcherProvider
import com.weback.robot.ui.AcceptanceFixture
import com.weback.robot.ui.DashboardViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OfflineFaultRecoveryTest {
    @get:Rule val ui = createComposeRule()

    @Test fun unknownFaultAndRecoveryAreReportedWithoutSendingACommand() {
        val scheduler = TestCoroutineScheduler()
        val dispatcher = StandardTestDispatcher(scheduler)
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        val transport = AcceptanceFixture()
        try {
            transport.robotState.value = RobotState(mode = RobotMode.FAULT, errorCode = 7139)
            val vm = DashboardViewModel(transport, TestDispatcherProvider(dispatcher), scope)
            ui.setContent { DashboardScreen(viewModel = vm) }
            scheduler.runCurrent()
            val error = ui.onNodeWithTag("robot_error_text")
            val mode = ui.onNodeWithTag("robot_mode_text")
            error.performScrollTo().assertTextEquals("Synthetic Error #7139")
            mode.assertTextEquals("FAULT")
            assertTrue(transport.calls.isEmpty())

            transport.robotState.value = RobotState(mode = RobotMode.PAUSED, errorCode = 0)
            scheduler.runCurrent()
            mode.assertTextEquals("PAUSED")
            error.assertDoesNotExist()
            assertTrue(transport.calls.isEmpty())
        } finally {
            scope.cancel()
            scheduler.runCurrent()
        }
    }
}
