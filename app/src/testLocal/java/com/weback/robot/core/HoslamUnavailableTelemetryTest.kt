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
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
        val packets = Channel<ByteArray>(Channel.UNLIMITED)
        val source = object : LocalTelemetryStreamSource {
            override val sourceKind = LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY
            override fun openStream() = flow {
                emit(LocalTelemetryEvent.Connected())
                for (packet in packets) emit(LocalTelemetryEvent.BytesChunk(packet))
            }
            override fun close() = Unit
        }
        val container = OfflineAppContainer(context = app, clock = MonotonicClock { scheduler.currentTime },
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

                val frames = listOf(
                    HoslamTestFixtures.buildMapFrameBytes(2, 2, byteArrayOf(0, 1, 2, 3)) to
                        "Maps: 1 | Aux: 0 | Trajectory (opaque counts only): 0",
                    HoslamTestFixtures.buildValidFrame(HoslamFrameKind.AUX, byteArrayOf(81, 0, 7, 0)) to
                        "Maps: 1 | Aux: 1 | Trajectory (opaque counts only): 0",
                    HoslamTestFixtures.buildValidFrame(HoslamFrameKind.TRAJECTORY,
                        byteArrayOf(81, 0, 0, 0, 7, 0, 0, 0)) to
                        "Maps: 1 | Aux: 1 | Trajectory (opaque counts only): 1"
                )
                for ((frame, expectedCounters) in frames) {
                    ui.runOnIdle { packets.trySend(frame).getOrThrow(); scheduler.runCurrent() }
                    ui.onNodeWithTag("local_map_counters_label").assertTextEquals(expectedCounters)
                    ui.onNodeWithTag("unsupported_telemetry_row").performScrollTo().assertIsDisplayed()
                        .assertTextEquals("Battery / Suction / Water / Faults — UNSUPPORTED")
                    for (tag in listOf("robot_battery_text", "robot_mode_text", "robot_dock_status_text", "robot_error_text")) {
                        ui.onNodeWithTag(tag).assertDoesNotExist()
                    }
                    val rows = ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text) or
                        SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription),
                        useUnmergedTree = true).fetchSemanticsNodes().flatMap { node ->
                        node.config.getOrElse(SemanticsProperties.Text) { emptyList() }.map { it.text } +
                            node.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }
                    }
                    assertFalse("Map asserted a reading at $expectedCounters: $rows", rows.any(::assertsRobotReading))
                    assertEquals(simulator, robot.robotState.value)
                }
                ui.onNodeWithTag("btn_back_to_simulator").performClick()
                ui.runOnIdle { scheduler.runCurrent() }
                ui.onNodeWithTag("robot_battery_text").assertTextEquals("37%")
                ui.onNodeWithTag("robot_mode_text").assertTextEquals("CHARGING")
                ui.onNodeWithTag("robot_dock_status_text").assertTextEquals("Docked and charging")
                ui.onNodeWithTag("robot_error_text").assertDoesNotExist()
            }
        } finally {
            packets.close()
            app.replaceContainerForTesting(VariantAppContainerFactory.create(app))
        }
    }

    private val robotModeValue = "DOCK|CLEAN|PAUSED|RETURNING_DOCK|CHARGING|DORMANT|IDLE|FAULT"
    private val standaloneMode = Regex(robotModeValue, RegexOption.IGNORE_CASE)
    private val labeledMode = Regex("""\b(?:mode|status)\s*[:=,]?\s*(?:$robotModeValue)\b""", RegexOption.IGNORE_CASE)

    private fun assertsRobotReading(text: String): Boolean =
        standaloneMode.matches(text.trim()) || labeledMode.containsMatchIn(text) ||
            text in setOf("Docked", "Undocked", "Returning to dock", "Docked and charging", "Simulator Fault Code") ||
            Regex("""\d+\s*%|Synthetic Error #\d+|(?:fault|error) code\s*[:=]?\s*\d+""",
                RegexOption.IGNORE_CASE).containsMatchIn(text)

    @Test fun projectionOracleRejectsLabeledAndStandaloneRobotModes() {
        val modes = listOf("CHARGING", "PAUSED", "RETURNING_DOCK", "DORMANT", "IDLE", "DOCK", "CLEAN", "FAULT")
        for (mode in modes) {
            assertTrue("Labeled $mode", assertsRobotReading("Mode: $mode"))
            assertTrue("Spoken $mode", assertsRobotReading("Robot mode, $mode"))
            assertTrue("Split $mode", listOf("Mode", mode).any(::assertsRobotReading))
        }
        for (mapLabel in listOf("Mode: Replay", "Live", "No active session", "Stop Live")) {
            assertFalse(mapLabel, assertsRobotReading(mapLabel))
        }
    }

    @Test fun projectionOracleRejectsSplitDashboardRows() {
        for (row in listOf("Simulator Fault Code", "Synthetic Error #7", "81%", "FAULT", "Docked and charging")) {
            assertTrue(row, assertsRobotReading(row))
        }
        assertFalse(assertsRobotReading("Battery / Suction / Water / Faults — UNSUPPORTED"))
    }
}
