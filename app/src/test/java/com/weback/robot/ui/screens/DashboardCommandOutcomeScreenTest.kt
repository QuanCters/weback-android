package com.weback.robot.ui.screens

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.core.MonotonicClock
import com.weback.robot.domain.model.CommandResult
import com.weback.robot.domain.model.ControlAvailability
import com.weback.robot.domain.model.RobotCommand
import com.weback.robot.domain.model.RobotMode
import com.weback.robot.domain.model.RobotState
import com.weback.robot.testutils.TestDispatcherProvider
import com.weback.robot.ui.AcceptanceFixture
import com.weback.robot.ui.DashboardViewModel
import com.weback.robot.ui.RobotUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@OptIn(ExperimentalCoroutinesApi::class)
class DashboardCommandOutcomeScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test fun cleaningControlsSendOneCorrelatedCommandPerTapThroughResume() {
        val scheduler = TestCoroutineScheduler()
        val dispatcher = StandardTestDispatcher(scheduler)
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        val transport = AcceptanceFixture()
        try {
            val vm = DashboardViewModel(transport, TestDispatcherProvider(dispatcher),
                scope, MonotonicClock { scheduler.currentTime })
            compose.setContent { DashboardScreen(viewModel = vm) }
            val buttonSteps = listOf(
                Triple("btn_clean", RobotCommand.CLEAN, RobotMode.CLEAN),
                Triple("btn_pause", RobotCommand.PAUSE, RobotMode.PAUSED),
                Triple("btn_resume", RobotCommand.RESUME, RobotMode.CLEAN)
            )
            val expectedCalls = mutableListOf<Pair<Long, RobotCommand>>()
            val mode = compose.onNodeWithTag("robot_mode_text")
            var previous = RobotMode.DOCK
            for ((index, step) in buttonSteps.withIndex()) {
                val (button, command, reported) = step
                val id = index + 1L
                compose.onNodeWithTag(button).performScrollTo().assertIsEnabled().performClick()
                scheduler.runCurrent()
                expectedCalls += id to command
                assertEquals(expectedCalls, transport.calls)
                mode.performScrollTo().assertTextEquals(previous.name)
                compose.onNodeWithTag("command_status_banner").performScrollTo()
                    .assertTextContains("Transport accepted ${command.name} (#$id). Awaiting confirmation.")
                transport.replies[index].complete(CommandResult.Acknowledged(RobotState(mode = reported)))
                scheduler.runCurrent()
                mode.performScrollTo().assertTextEquals(reported.name)
                previous = reported
            }
            assertEquals(expectedCalls, transport.calls)
        } finally {
            scope.cancel()
            scheduler.runCurrent()
        }
    }

    @Test fun cleanClickShowsAcceptanceThenUncertaintyAtDeadline() {
        val scheduler = TestCoroutineScheduler()
        val dispatcher = StandardTestDispatcher(scheduler)
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        try {
            val vm = DashboardViewModel(AcceptanceFixture(), TestDispatcherProvider(dispatcher),
                scope, MonotonicClock { scheduler.currentTime }, commandTimeoutMs = 100)
            compose.setContent { DashboardScreen(viewModel = vm) }
            compose.onNodeWithTag("btn_clean").performScrollTo().performClick()
            scheduler.runCurrent()
            val banner = compose.onNodeWithTag("command_status_banner")
            banner.performScrollTo().assertIsDisplayed()
                .assertTextContains("Transport accepted CLEAN (#1). Awaiting confirmation.")
            compose.onNodeWithTag("btn_clean").assertIsNotEnabled()
            scheduler.advanceTimeBy(100)
            scheduler.runCurrent()
            banner.performScrollTo().assertIsDisplayed()
                .assertTextContains("Outcome unknown for CLEAN (#1). Confirmation unavailable.")
        } finally {
            scope.cancel()
            scheduler.runCurrent()
        }
    }

    @Test fun unavailableReportDoesNotDisplayDefaultBatteryDustbinOrCurrentFault() {
        compose.setContent { TelemetryCard(RobotUiState(hasCurrentStatus = false, isFault = true, errorCode = 42)) }
        compose.onNodeWithTag("robot_battery_text").assertTextContains("Current status unavailable")
        compose.onAllNodesWithText("Current status unavailable").assertCountEquals(4)
        compose.onAllNodesWithText("Clean").assertCountEquals(0)
        compose.onAllNodesWithText("100%").assertCountEquals(0)
        compose.onNodeWithTag("robot_error_text").assertDoesNotExist()
    }

    @Test fun stopCleaningIsVisiblyUnsupportedDuringCleaning() {
        compose.setContent {
            ControlsCard(RobotUiState(
                mode = RobotMode.CLEAN, isDocked = false,
                controls = ControlAvailability(false, true, false, true)
            ), onIntent = { error("Unsupported Stop dispatched an intent") })
        }
        compose.onNodeWithTag("btn_stop_cleaning").assertIsDisplayed().assertIsNotEnabled()
            .assertTextContains("Stop cleaning (unsupported)")
    }

    @Test fun dockClickSeparatesAcceptanceReturningChargingAndDocked() {
        val scheduler = TestCoroutineScheduler()
        val dispatcher = StandardTestDispatcher(scheduler)
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        val fixture = AcceptanceFixture()
        fixture.robotState.value = RobotState(mode = RobotMode.CLEAN)
        try {
            val vm = DashboardViewModel(fixture, TestDispatcherProvider(dispatcher), scope)
            compose.setContent { DashboardScreen(viewModel = vm) }
            compose.onNodeWithTag("btn_dock").performScrollTo().performClick()
            scheduler.runCurrent()
            val status = compose.onNodeWithTag("robot_dock_status_text")
            status.performScrollTo().assertTextContains("Undocked")
            compose.onNodeWithTag("command_status_banner").performScrollTo()
                .assertTextContains("Transport accepted DOCK (#1). Awaiting confirmation.")
            val returning = RobotState(mode = RobotMode.RETURNING_DOCK)
            fixture.robotState.value = returning
            fixture.replies.single().complete(CommandResult.Acknowledged(returning))
            scheduler.runCurrent()
            status.performScrollTo().assertTextContains("Returning to dock")
            fixture.robotState.value = RobotState(mode = RobotMode.CHARGING)
            scheduler.runCurrent()
            status.assertTextContains("Docked and charging")
            fixture.robotState.value = RobotState(mode = RobotMode.DOCK)
            scheduler.runCurrent()
            status.assertTextContains("Docked")
        } finally {
            scope.cancel()
            scheduler.runCurrent()
        }
    }
}
