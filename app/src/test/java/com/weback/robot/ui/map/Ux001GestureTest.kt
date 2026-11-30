package com.weback.robot.ui.map

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.weback.robot.MainActivity
import com.weback.robot.WeBackApplication
import com.weback.robot.core.OfflineAppContainer
import com.weback.robot.core.VariantAppContainerFactory
import com.weback.robot.domain.model.CommandResult
import com.weback.robot.domain.model.RobotCommand
import com.weback.robot.domain.model.RobotState
import com.weback.robot.protocol.RobotTransport
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.concurrent.CopyOnWriteArrayList
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.app.local.LocalMapRepository
import com.weback.robot.core.MonotonicClock
import com.weback.robot.protocol.local.LocalTelemetryEvent
import com.weback.robot.protocol.local.LocalTelemetrySourceKind
import com.weback.robot.protocol.local.LocalTelemetryStreamSource
import com.weback.robot.protocol.local.codec.HoslamTestFixtures
import com.weback.robot.testutils.TestDispatcherProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w360dp-h780dp-port-mdpi")
class Ux001GestureTest {
    @get:Rule val ui = createComposeRule()

    private fun node(tag: String) = ui.onNodeWithTag(tag)
    private fun text(tag: String) =
        node(tag).fetchSemanticsNode().config[SemanticsProperties.Text].single().text

    private fun page() = ui.onNode(
        SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and
            hasAnyDescendant(hasTestTag("map_canvas"))
    )
    private fun offset() =
        page().fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()

    private fun startAbovePageOrigin() {
        val delta = 80f - offset()
        page().performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, delta) }
        ui.waitForIdle()
        assertEquals(80f, offset(), 1f)
    }

    private fun dragRaster() {
        node("map_canvas").performTouchInput {
            swipeDown(startY = centerY - 32f, endY = centerY + 32f, durationMillis = 500)
        }
        ui.waitForIdle()
    }

    private fun exerciseButtons() {
        val viewport = node("map_viewport_label")
        node("btn_map_reset_view").performClick()
        viewport.assertTextEquals("Zoom: 1.0x | Pan: (0, 0)")
        node("btn_map_zoom_in").performClick()
        viewport.assertTextEquals("Zoom: 1.5x | Pan: (0, 0)")
        node("btn_map_zoom_out").performClick()
        viewport.assertTextEquals("Zoom: 1.0x | Pan: (0, 0)")
        node("btn_map_pan_right").performClick()
        viewport.assertTextEquals("Zoom: 1.0x | Pan: (24, 0)")
        node("btn_map_reset_view").performClick()
        viewport.assertTextEquals("Zoom: 1.0x | Pan: (0, 0)")
    }

    @Test fun rasterDragHasOneOwnerAndLeavesTheObservationSessionIntact() {
        val scheduler = TestCoroutineScheduler()
        val dispatcher = StandardTestDispatcher(scheduler)
        val dispatchers = TestDispatcherProvider(dispatcher)
        val source = object : LocalTelemetryStreamSource {
            override val sourceKind = LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY
            override fun openStream() = flow {
                emit(LocalTelemetryEvent.Connected())
                emit(LocalTelemetryEvent.BytesChunk(HoslamTestFixtures.loadResourceBytes("valid_mixed.bin")))
                awaitCancellation()
            }
            override fun close() = Unit
        }
        val repository = LocalMapRepository(source, dispatchers, MonotonicClock { 1_000L })
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        try {
            val vm = MapViewModel(repository, dispatchers, scope)
            repository.startSession()
            scheduler.runCurrent()
            ui.setContent { MapScreen(viewModel = vm, onNavigateBack = {}) }
            scheduler.runCurrent()
            val before = repository.state.value
            assertEquals(4L, before.mapCount)
            val label = text("local_map_state_label")
            node("btn_live_stop").assertIsEnabled()
            fun assertObservationIntact() {
                scheduler.runCurrent()
                assertEquals(label, text("local_map_state_label"))
                node("btn_live_stop").assertIsEnabled()
                assertEquals(before, repository.state.value)
            }

            val viewport = text("map_viewport_label")
            startAbovePageOrigin()
            val initialOffset = offset()
            dragRaster()
            assertEquals("Idle-mode drag moved the raster", viewport, text("map_viewport_label"))
            assertTrue("Idle-mode drag should scroll the page", offset() < initialOffset)
            assertObservationIntact()
            val toggle = node("btn_map_interact_toggle")
            val off = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Off — map gestures move the page")
            toggle.assertTextEquals("Interact with map").assert(off)
            exerciseButtons()

            toggle.performClick()
            toggle.assertTextEquals("Interact with map").assert(SemanticsMatcher.expectValue(
                SemanticsProperties.StateDescription, "On — map gestures pan and zoom the map"
            ))
            assertObservationIntact()
            startAbovePageOrigin()
            val activeOffset = offset()
            dragRaster()
            assertNotEquals("Active-mode drag should pan the raster", viewport, text("map_viewport_label"))
            assertEquals(activeOffset, offset(), 0f)
            assertObservationIntact()
            exerciseButtons()
            assertObservationIntact()
            toggle.performClick().assert(off)
            assertObservationIntact()
        } finally {
            repository.close()
            scope.cancel()
        }
    }
}

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w360dp-h780dp-port-mdpi")
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class Ux001GestureCommandTest {
    @get:Rule val ui = createEmptyComposeRule()

    @Test fun viewingAndMovingTheFixtureRasterSendsNoRobotCommands() {
        val app = ApplicationProvider.getApplicationContext<WeBackApplication>()
        val commands = CopyOnWriteArrayList<RobotCommand>()
        val transport = object : RobotTransport {
            override val robotState = MutableStateFlow(RobotState())
            override suspend fun sendCommand(command: RobotCommand): CommandResult {
                commands += command
                return CommandResult.Acknowledged(robotState.value)
            }
        }
        val scheduler = TestCoroutineScheduler()
        val container = OfflineAppContainer(context = app, robotTransportOverride = transport,
            dispatcherProvider = TestDispatcherProvider(StandardTestDispatcher(scheduler)))
        app.replaceContainerForTesting(container)
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                ui.onNodeWithTag("btn_open_local_map").performScrollTo().performClick()
                ui.onNodeWithTag("btn_replay_play").performScrollTo().performClick()
                ui.runOnIdle { scheduler.advanceTimeBy(2_000); scheduler.runCurrent() }
                val raster = ui.onNodeWithTag("map_canvas")
                val viewport = ui.onNodeWithTag("map_viewport_label")
                fun drag() {
                    raster.performScrollTo().assertIsDisplayed().performTouchInput {
                        swipeDown(startY = centerY - 40f, endY = centerY + 40f, durationMillis = 400)
                    }
                }
                drag()
                viewport.assertTextEquals("Zoom: 1.0x | Pan: (0, 0)")
                ui.onNodeWithTag("btn_map_interact_toggle").performScrollTo().performClick()
                drag()
                assertNotEquals("Zoom: 1.0x | Pan: (0, 0)",
                    viewport.fetchSemanticsNode().config[SemanticsProperties.Text].single().text)
                for (tag in listOf("btn_map_zoom_in", "btn_map_zoom_out", "btn_map_pan_right", "btn_map_reset_view")) {
                    ui.onNodeWithTag(tag).performScrollTo().performClick()
                }
                viewport.assertTextEquals("Zoom: 1.0x | Pan: (0, 0)")
                ui.runOnIdle { scheduler.runCurrent(); assertTrue(commands.isEmpty()) }

                ui.onNodeWithTag("btn_back_to_simulator").performClick()
                ui.onNodeWithTag("btn_clean").performScrollTo().assertIsEnabled().performClick()
                ui.runOnIdle { scheduler.runCurrent(); assertEquals(listOf(RobotCommand.CLEAN), commands.toList()) }
            }
        } finally {
            app.replaceContainerForTesting(VariantAppContainerFactory.create(app))
        }
    }
}
