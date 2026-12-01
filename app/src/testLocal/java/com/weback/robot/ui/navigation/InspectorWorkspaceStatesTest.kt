package com.weback.robot.ui.navigation

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.MainActivity
import com.weback.robot.WeBackApplication
import com.weback.robot.core.MonotonicClock
import com.weback.robot.core.OfflineAppContainer
import com.weback.robot.core.VariantAppContainerFactory
import com.weback.robot.domain.model.CommandResult
import com.weback.robot.domain.model.RobotCommand
import com.weback.robot.domain.model.RobotState
import com.weback.robot.protocol.RobotTransport
import com.weback.robot.protocol.local.LocalStreamFailureCode
import com.weback.robot.protocol.local.LocalTelemetryEvent
import com.weback.robot.protocol.local.LocalTelemetrySourceKind
import com.weback.robot.protocol.local.LocalTelemetryStreamSource
import com.weback.robot.protocol.local.codec.HoslamTestFixtures
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class InspectorWorkspaceStatesTest {
    @get:Rule val ui = createEmptyComposeRule()

    private fun header(state: String, reason: String) {
        val matching = hasTestTag("diagnostic_state_label") and hasText(state)
        ui.waitUntil(5_000) { ui.onAllNodes(matching).fetchSemanticsNodes().size == 1 }
        ui.onNode(matching).assertIsDisplayed()
        ui.onNodeWithTag("diagnostic_terminal_reason").assertIsDisplayed().assertTextEquals(reason)
    }

    private fun counter(field: String, value: String) {
        ui.onNodeWithTag("diagnostic_counters_row_$field").performScrollTo()
            .assertIsDisplayed().assertTextEquals("$field  $value")
    }

    @Test fun inspectorRendersTheHeldStreamStatesAndDecodedDimensionsWithoutDispatch() {
        val app = ApplicationProvider.getApplicationContext<WeBackApplication>()
        val events = Channel<LocalTelemetryEvent>(Channel.UNLIMITED)
        val opens = AtomicInteger()
        val sends = AtomicInteger()
        val ends = AtomicInteger()
        val source = object : LocalTelemetryStreamSource {
            override val sourceKind = LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY
            override fun openStream() = flow {
                opens.incrementAndGet()
                try { for (event in events) emit(event) } finally { ends.incrementAndGet() }
            }
            override fun close() = Unit
        }
        val robot = object : RobotTransport {
            override val robotState = MutableStateFlow(RobotState())
            override suspend fun sendCommand(command: RobotCommand): CommandResult {
                sends.incrementAndGet()
                error("Unexpected robot command")
            }
        }
        val container = OfflineAppContainer(context = app, clock = MonotonicClock { 1_000L },
            robotTransportOverride = robot, localStreamSourceOverride = source)
        app.replaceContainerForTesting(container)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { activity ->
                fun inspect() = ui.onNodeWithTag("btn_open_diagnostic_inspector").performClick()
                fun back() = activity.onActivity { it.onBackPressedDispatcher.onBackPressed() }

                ui.onNodeWithTag("btn_open_local_map").performScrollTo().performClick()
                inspect()
                header("IDLE", "NONE")
                counter("map_count", "0")
                counter("last_frame_width", "NULL")
                counter("last_frame_height", "NULL")
                assertEquals(0, opens.get())
                back()

                ui.onNodeWithTag("input_live_target_ip").performScrollTo().performTextInput("10.0.0.42")
                ui.onNodeWithTag("checkbox_live_confirm").performScrollTo().performClick()
                ui.onNodeWithTag("btn_live_connect").performScrollTo().assertIsEnabled().performClick()
                inspect()
                header("CONNECTING", "NONE")
                counter("map_count", "0")
                events.trySend(LocalTelemetryEvent.Connected()).getOrThrow()
                header("WAITING_FOR_MAP", "NONE")
                counter("map_count", "0")
                val frame = HoslamTestFixtures.buildMapFrameBytes(2, 3, byteArrayOf(1, 2, 3, 4, 5, 6))
                events.trySend(LocalTelemetryEvent.BytesChunk(frame)).getOrThrow()
                header("STREAMING", "NONE")
                ui.onNodeWithTag("diagnostic_source_badge").assertTextEquals("LOCAL READ-ONLY")
                counter("map_count", "1")
                counter("last_frame_width", "2")
                counter("last_frame_height", "3")

                back()
                ui.onNodeWithTag("btn_live_stop").assertIsDisplayed().assertIsEnabled()
                assertEquals(1, opens.get())
                assertEquals(0, ends.get())
                inspect()
                events.trySend(LocalTelemetryEvent.StreamFailure(LocalStreamFailureCode.IO_FAILURE)).getOrThrow()
                header("ERROR", "STREAM_IO_ERROR")
                ui.onNodeWithTag("diagnostic_classification_row_stream_error_code").performScrollTo()
                    .assertIsDisplayed().assertTextEquals("stream_error_code  IO_FAILURE")
                ui.onNodeWithTag("diagnostic_io_failure_notice").performScrollTo().assertIsDisplayed()
                    .assertTextContains("IO_FAILURE does not identify a cause.", substring = true)
                back()
                ui.onNodeWithTag("btn_back_to_simulator").assertIsDisplayed()
                back()
                ui.onNodeWithTag("simulator_badge").assertIsDisplayed()
                ui.waitUntil(5_000) { ends.get() == 1 }
                assertEquals(1, opens.get())
                assertEquals(0, sends.get())
            }
        } finally {
            events.close()
            app.replaceContainerForTesting(VariantAppContainerFactory.create(app))
        }
    }
}
