package com.weback.robot.ui.navigation

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.MainActivity
import com.weback.robot.WeBackApplication
import com.weback.robot.app.local.LocalMapConnectionState
import com.weback.robot.app.local.LocalMapRepository
import com.weback.robot.app.local.LocalMapTerminalReason
import com.weback.robot.core.OfflineAppContainer
import com.weback.robot.core.VariantAppContainerFactory
import com.weback.robot.domain.model.CommandResult
import com.weback.robot.domain.model.RobotCommand
import com.weback.robot.domain.model.RobotState
import com.weback.robot.protocol.RobotTransport
import com.weback.robot.protocol.local.LocalTelemetryEvent
import com.weback.robot.protocol.local.LocalTelemetrySourceKind
import com.weback.robot.protocol.local.LocalTelemetryStreamSource
import com.weback.robot.protocol.local.codec.HoslamTestFixtures
import com.weback.robot.ui.map.assertWindowTextContrast
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
class ActiveObservationNavigationTest {
    @get:Rule val ui = createEmptyComposeRule()

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w360dp-h780dp-port-notnight-mdpi")
    fun activeInspectorStopMeetsDayContrast() = checkStopContrast()

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w360dp-h780dp-port-night-mdpi")
    fun activeInspectorStopMeetsNightContrast() = checkStopContrast()

    private fun checkStopContrast() = withActiveObservation { fixture ->
        openDiagnostics(fixture)
        ui.onNodeWithTag("btn_live_stop").assertIsDisplayed().assertIsEnabled()
        val label = ui.onNode(hasText("Stop Live") and hasAnyAncestor(hasTestTag("btn_live_stop")),
            useUnmergedTree = true)
        assertWindowTextContrast(ui, label, "Stop Live")
    }

    @Test fun diagnosticsKeepsOneTapStopReachableDuringActiveObservation() = withActiveObservation { fixture ->
        ui.onNodeWithTag("btn_local_unsupported_clean").performScrollTo()
            .assertIsNotEnabled().performTouchInput { click() }
        assertEquals(emptyList<RobotCommand>(), fixture.commands.toList())
        openDiagnostics(fixture)
        ui.onNodeWithTag("btn_live_stop").assertIsDisplayed().assertIsEnabled().performClick()
        ui.waitUntil(5_000) { fixture.terminations.get() == 1 }
        ui.onNodeWithTag("diagnostic_inspector_screen").assertIsDisplayed()
        val stopped = fixture.repository.state.value
        assertEquals(LocalMapTerminalReason.USER_STOPPED, stopped.terminalReason)
        assertEquals(LocalMapConnectionState.IDLE, stopped.connectionState)
        assertNull(stopped.currentSnapshot)
        assertEquals(1, fixture.opens.get())
        assertEquals(1, fixture.terminations.get())
        assertEquals(emptyList<RobotCommand>(), fixture.commands.toList())
    }

    @Test fun returningFromDiagnosticsKeepsTheObserverUntilLeavingTheMap() = withActiveObservation { fixture ->
        val generation = fixture.repository.state.value.sessionGeneration
        openDiagnostics(fixture)
        ui.onNodeWithText("Back to Map").assertIsDisplayed().performClick()
        ui.onNodeWithTag("btn_live_stop").assertIsDisplayed().assertIsEnabled()
        assertEquals(generation, fixture.repository.state.value.sessionGeneration)
        assertEquals(1L, fixture.repository.state.value.mapCount)
        assertEquals(0, fixture.terminations.get())

        ui.onNodeWithTag("btn_back_to_simulator").assertIsDisplayed().performClick()
        ui.onNodeWithTag("btn_open_local_map").performScrollTo().assertIsDisplayed()
        ui.waitUntil(5_000) { fixture.terminations.get() == 1 }
        assertEquals(LocalMapConnectionState.IDLE, fixture.repository.state.value.connectionState)
        assertNull(fixture.repository.state.value.currentSnapshot)
        assertEquals(1, fixture.opens.get())
        assertEquals(emptyList<RobotCommand>(), fixture.commands.toList())
    }

    private fun openDiagnostics(fixture: ObservationFixture) {
        val generation = fixture.repository.state.value.sessionGeneration
        ui.onNodeWithTag("btn_open_diagnostic_inspector").assertIsDisplayed().performClick()
        ui.onNodeWithTag("diagnostic_inspector_screen").assertIsDisplayed()
        assertEquals(generation, fixture.repository.state.value.sessionGeneration)
        assertEquals(LocalMapConnectionState.STREAMING, fixture.repository.state.value.connectionState)
        assertEquals(0, fixture.terminations.get())
    }

    private fun withActiveObservation(assertions: (ObservationFixture) -> Unit) {
        val app = ApplicationProvider.getApplicationContext<WeBackApplication>()
        val commands = CopyOnWriteArrayList<RobotCommand>()
        val opens = AtomicInteger()
        val terminations = AtomicInteger()
        val frame = HoslamTestFixtures.buildMapFrameBytes(2, 3, byteArrayOf(127, -128, 36, -21, 0, 7))
        val source = object : LocalTelemetryStreamSource {
            override val sourceKind = LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY
            override fun openStream() = flow {
                opens.incrementAndGet()
                try {
                    emit(LocalTelemetryEvent.Connected())
                    emit(LocalTelemetryEvent.BytesChunk(frame))
                    awaitCancellation()
                } finally {
                    terminations.incrementAndGet()
                }
            }
            override fun close() = Unit
        }
        val robot = object : RobotTransport {
            override val robotState = MutableStateFlow(RobotState())
            override suspend fun sendCommand(command: RobotCommand): CommandResult {
                commands.add(command)
                error("Unexpected robot command")
            }
        }
        val container = OfflineAppContainer(
            context = app, robotTransportOverride = robot, localStreamSourceOverride = source
        )
        app.replaceContainerForTesting(container)
        val repository = container.localMapRepository
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                ui.onNodeWithTag("btn_open_local_map").performScrollTo().performClick()
                ui.onNodeWithTag("input_live_target_ip").performScrollTo().performTextInput("10.0.0.42")
                ui.onNodeWithTag("checkbox_live_confirm").performScrollTo().performClick()
                ui.onNodeWithTag("btn_live_connect").performScrollTo().assertIsEnabled().performClick()
                ui.waitUntil(5_000) { repository.state.value.mapCount == 1L }
                assertions(ObservationFixture(repository, commands, opens, terminations))
            }
        } finally {
            app.replaceContainerForTesting(VariantAppContainerFactory.create(app))
        }
    }

    private data class ObservationFixture(
        val repository: LocalMapRepository,
        val commands: List<RobotCommand>,
        val opens: AtomicInteger,
        val terminations: AtomicInteger
    )
}
