package com.weback.robot.ui.screens

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.MainActivity
import com.weback.robot.WeBackApplication
import com.weback.robot.core.DefaultPilotContainer
import com.weback.robot.core.MonotonicClock
import com.weback.robot.core.VariantAppContainerFactory
import com.weback.robot.domain.model.CommandResult
import com.weback.robot.domain.model.RobotCommand
import com.weback.robot.domain.model.RobotState
import com.weback.robot.protocol.RobotTransport
import com.weback.robot.testutils.TestDispatcherProvider
import com.weback.robot.ui.DashboardIntent
import com.weback.robot.ui.DashboardViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "en")
class LocalizedCommandFeedbackTest {
    @get:Rule val ui = createEmptyComposeRule()
    private val clock = StandardTestDispatcher()
    private val reports = MutableStateFlow(RobotState())
    private val sent = mutableListOf<RobotCommand>()
    private val result = CompletableDeferred<CommandResult>()

    private fun withDashboard(block: (ActivityScenario<MainActivity>) -> Unit) {
        val app = ApplicationProvider.getApplicationContext<WeBackApplication>()
        val transport = object : RobotTransport {
            override val robotState = reports
            override suspend fun sendCommand(command: RobotCommand): CommandResult {
                sent.add(command)
                return result.await()
            }
        }
        app.replaceContainerForTesting(DefaultPilotContainer(
            context = app, robotTransportOverride = transport,
            dispatcherProvider = TestDispatcherProvider(clock), clock = MonotonicClock { clock.scheduler.currentTime }
        ))
        try {
            ActivityScenario.launch(MainActivity::class.java).use { activity ->
                ui.onNodeWithText("Tiếng Việt").performScrollTo().performClick()
                block(activity)
            }
        } finally {
            result.cancel()
            clock.scheduler.runCurrent()
            app.replaceContainerForTesting(VariantAppContainerFactory.create(app))
        }
    }

    private fun ActivityScenario<MainActivity>.submit(intent: DashboardIntent) {
        onActivity { ViewModelProvider(it)[DashboardViewModel::class.java].onIntent(intent) }
        ui.runOnIdle { clock.scheduler.runCurrent() }
    }

    @Test fun rejectionRetainsTheBatteryAtAdmissionAfterTelemetryAndLanguageChange() {
        reports.value = RobotState(batteryPercentage = 7)
        withDashboard { host ->
            host.submit(DashboardIntent.Clean)
            reports.value = RobotState(batteryPercentage = 81)
            ui.runOnIdle { clock.scheduler.runCurrent() }
            ui.onNodeWithTag("robot_battery_text").assertTextContains("81%")
            val banner = ui.onNodeWithTag("command_status_banner")
            banner.performScrollTo().assertTextContains(
                "Đã từ chối (LOW_BATTERY): Pin 7% thấp hơn mức 15% cần cho CLEAN."
            )
            ui.onNodeWithText("English").performScrollTo().performClick()
            banner.performScrollTo().assertTextContains(
                "Rejected (LOW_BATTERY): Battery 7% is below 15% required for CLEAN."
            )
            assertEquals(emptyList<RobotCommand>(), sent)
        }
    }

    @Test fun conflictingIntentNamesBothCommandsAndDismissingKeepsThePendingLock() {
        withDashboard { host ->
            host.submit(DashboardIntent.Clean)
            host.submit(DashboardIntent.Dock)
            ui.onNodeWithTag("busy_conflict_banner").performScrollTo()
            ui.onNodeWithText("COMMAND_IN_FLIGHT: CLEAN vẫn đang chờ. Đã chặn DOCK.").assertExists()
            ui.onNodeWithTag("btn_dismiss_feedback").performScrollTo().performClick()
            ui.onNodeWithTag("busy_conflict_banner").assertDoesNotExist()
            ui.onNodeWithTag("btn_clean").assertIsNotEnabled()
            assertEquals(listOf(RobotCommand.CLEAN), sent)
        }
    }
}
