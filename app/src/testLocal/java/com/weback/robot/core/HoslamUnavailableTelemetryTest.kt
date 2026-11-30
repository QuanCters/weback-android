package com.weback.robot.core

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.MainActivity
import com.weback.robot.WeBackApplication
import com.weback.robot.domain.map.HoslamFrameKind
import com.weback.robot.domain.model.CommandResult
import com.weback.robot.domain.model.RobotCommand
import com.weback.robot.domain.model.RobotMode
import com.weback.robot.domain.model.RobotState
import com.weback.robot.protocol.RobotTransport
import com.weback.robot.protocol.local.LocalTelemetryEvent
import com.weback.robot.protocol.local.LocalTelemetrySourceKind
import com.weback.robot.protocol.local.LocalTelemetryStreamSource
import com.weback.robot.protocol.local.codec.HoslamTestFixtures
import com.weback.robot.testutils.TestDispatcherProvider
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HoslamUnavailableTelemetryTest {
    @get:Rule val ui = createEmptyComposeRule()

    @Test fun mapAndOpaquePacketsNeverSupplyDashboardTelemetry() {
        val app = ApplicationProvider.getApplicationContext<WeBackApplication>()
        val scheduler = TestCoroutineScheduler()
        val simulator = RobotState(batteryPercentage = 37, mode = RobotMode.CHARGING)
        val robot = object : RobotTransport {
            override val robotState = MutableStateFlow(simulator)
            override suspend fun sendCommand(command: RobotCommand): CommandResult =
                error("Unexpected command during map observation: $command")
        }
        val source = object : LocalTelemetryStreamSource {
            override val sourceKind = LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY
            override fun openStream() = flow {
                emit(LocalTelemetryEvent.Connected())
                emit(LocalTelemetryEvent.BytesChunk(HoslamTestFixtures.buildMapFrameBytes(
                    width = 2, height = 2, pixels = byteArrayOf(0, 1, 2, 3))))
                // Plausible percentages and error codes are still opaque protocol bytes.
                emit(LocalTelemetryEvent.BytesChunk(HoslamTestFixtures.buildValidFrame(
                    HoslamFrameKind.AUX, byteArrayOf(81, 0, 7, 0))))
                emit(LocalTelemetryEvent.BytesChunk(HoslamTestFixtures.buildValidFrame(
                    HoslamFrameKind.TRAJECTORY, byteArrayOf(81, 0, 0, 0, 7, 0, 0, 0))))
                awaitCancellation()
            }
            override fun close() = Unit
        }
        val container = OfflineAppContainer(context = app,
            dispatcherProvider = TestDispatcherProvider(StandardTestDispatcher(scheduler)),
            robotTransportOverride = robot, localStreamSourceOverride = source)
        app.replaceContainerForTesting(container)
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                ui.runOnIdle { scheduler.runCurrent() }
                ui.onNodeWithTag("robot_battery_text").assertTextEquals("37%")
                ui.onNodeWithTag("btn_open_local_map").performScrollTo().performClick()
                ui.onNodeWithTag("input_live_target_ip").performScrollTo().performTextInput("192.168.1.77")
                ui.runOnIdle { scheduler.runCurrent() }
                ui.onNodeWithTag("checkbox_live_confirm").performScrollTo().performClick()
                ui.runOnIdle { scheduler.runCurrent() }
                ui.onNodeWithTag("btn_live_connect").performScrollTo().assertIsEnabled().performClick()
                ui.runOnIdle { scheduler.runCurrent() }

                ui.onNodeWithTag("local_map_counters_label").assertTextEquals(
                    "Maps: 1 | Aux: 1 | Trajectory (opaque counts only): 1")
                ui.onNodeWithTag("unsupported_telemetry_row").performScrollTo().assertIsDisplayed()
                    .assertTextEquals("Battery / Suction / Water / Faults — UNSUPPORTED")
                ui.onNodeWithTag("robot_battery_text").assertDoesNotExist()
                ui.onNodeWithTag("robot_mode_text").assertDoesNotExist()
                val text = ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text),
                    useUnmergedTree = true).fetchSemanticsNodes().flatMap { node ->
                    node.config[SemanticsProperties.Text].map { it.text }
                }
                val assertedReading = Regex("""\d+\s*%|docked and charging|(?:fault|error) code\s*[:=]?\s*\d+""",
                    RegexOption.IGNORE_CASE)
                assertFalse("Map asserted a robot reading: $text", text.any(assertedReading::containsMatchIn))
                assertEquals(simulator, robot.robotState.value)
                ui.onNodeWithTag("btn_back_to_simulator").performClick()
                ui.runOnIdle { scheduler.runCurrent() }
                ui.onNodeWithTag("robot_battery_text").assertTextEquals("37%")
            }
        } finally {
            app.replaceContainerForTesting(VariantAppContainerFactory.create(app))
        }
    }
}
