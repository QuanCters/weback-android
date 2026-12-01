package com.weback.robot.ui.navigation

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.MainActivity
import com.weback.robot.WeBackApplication
import com.weback.robot.core.OfflineAppContainer
import com.weback.robot.core.VariantAppContainerFactory
import com.weback.robot.domain.model.CommandResult
import com.weback.robot.domain.model.RobotCommand
import com.weback.robot.domain.model.RobotMode
import com.weback.robot.domain.model.RobotState
import com.weback.robot.protocol.RobotTransport
import com.weback.robot.protocol.local.LocalTelemetryEvent
import com.weback.robot.protocol.local.LocalTelemetrySourceKind
import com.weback.robot.protocol.local.LocalTelemetryStreamSource
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DashboardAvailabilityNavigationTest {
    @get:Rule val ui = createEmptyComposeRule()

    @Test fun unavailableControlsAndMapReturnCannotDispatchBeforeAnExplicitEligibleClick() {
        val app = ApplicationProvider.getApplicationContext<WeBackApplication>()
        val calls = CopyOnWriteArrayList<Pair<Long?, RobotCommand>>()
        val accept = CompletableDeferred<Unit>()
        val reply = CompletableDeferred<CommandResult>()
        val robot = object : RobotTransport {
            override val robotState = MutableStateFlow(RobotState(batteryPercentage = 73, hasCurrentStatus = false))
            override suspend fun sendCommand(command: RobotCommand): CommandResult {
                calls += null to command
                error("Unexpected uncorrelated send")
            }
            override suspend fun sendCommand(command: RobotCommand, commandId: Long, onAccepted: () -> Unit): CommandResult {
                calls += commandId to command
                accept.await()
                onAccepted()
                return reply.await()
            }
        }
        val opens = AtomicInteger()
        val source = object : LocalTelemetryStreamSource {
            override val sourceKind = LocalTelemetrySourceKind.SYNTHETIC_REPLAY
            override fun openStream() = emptyFlow<LocalTelemetryEvent>().also { opens.incrementAndGet() }
            override fun close() = Unit
        }
        app.replaceContainerForTesting(OfflineAppContainer(context = app, robotTransportOverride = robot,
            localStreamSourceOverride = source))
        try {
            ActivityScenario.launch(MainActivity::class.java).use { activity ->
                fun unavailable() {
                    ui.onAllNodesWithText("Current status unavailable").assertCountEquals(4)
                    ui.onNodeWithTag("robot_battery_text").assertTextContains("Current status unavailable")
                    ui.onNodeWithTag("robot_mode_text").assertTextContains("Current status unavailable")
                    ui.onNodeWithText("73%").assertDoesNotExist()
                    ui.onNodeWithText("DOCK").assertDoesNotExist()
                    ui.onNodeWithTag("robot_error_text").assertDoesNotExist()
                }
                unavailable()
                for (tag in listOf("btn_clean", "btn_pause", "btn_resume", "btn_dock", "btn_stop_cleaning")) {
                    ui.onNodeWithTag(tag).performScrollTo().assertIsDisplayed().assertIsNotEnabled().performTouchInput { click() }
                }
                ui.onNodeWithTag("command_status_banner").performScrollTo()
                    .assertTextContains("Ready — awaiting simulated control command.")
                assertEquals(emptyList<Pair<Long?, RobotCommand>>(), calls.toList())
                ui.onNodeWithTag("btn_open_local_map").performScrollTo().performClick()
                ui.onNodeWithText("SYNTHETIC REPLAY").assertIsDisplayed()
                activity.onActivity { it.onBackPressedDispatcher.onBackPressed() }
                ui.onNodeWithText("Simulator Mode (Offline)").assertIsDisplayed()
                unavailable()
                assertEquals(0, opens.get())
                assertEquals(emptyList<Pair<Long?, RobotCommand>>(), calls.toList())

                robot.robotState.value = robot.robotState.value.copy(hasCurrentStatus = true)
                ui.onNodeWithTag("robot_battery_text").performScrollTo().assertTextContains("73%")
                ui.onNodeWithTag("robot_dock_status_text").assertTextContains("Docked")
                ui.onNodeWithTag("robot_mode_text").assertTextContains("DOCK")
                ui.onNodeWithTag("btn_clean").performScrollTo().assertIsEnabled().performClick()
                val banner = ui.onNodeWithTag("command_status_banner")
                banner.performScrollTo().assertTextContains("Pending: dispatching CLEAN (#1)…")
                assertEquals(listOf(1L to RobotCommand.CLEAN), calls.toList())
                accept.complete(Unit)
                ui.waitUntil(5_000) { ui.onAllNodesWithText("Transport accepted CLEAN (#1). Awaiting confirmation.")
                    .fetchSemanticsNodes().size == 1 }
                ui.onNodeWithTag("robot_mode_text").assertTextContains("DOCK")
                reply.complete(CommandResult.Acknowledged(robot.robotState.value.copy(mode = RobotMode.CLEAN)))
                ui.waitUntil(5_000) { ui.onAllNodesWithText("Acknowledged: CLEAN (#1) confirmed by simulator.")
                    .fetchSemanticsNodes().size == 1 }
                ui.onNodeWithTag("robot_mode_text").assertTextContains("CLEAN")
                assertEquals(listOf(1L to RobotCommand.CLEAN), calls.toList())
                assertEquals(0, opens.get())
            }
        } finally {
            app.replaceContainerForTesting(VariantAppContainerFactory.create(app))
        }
    }
}
