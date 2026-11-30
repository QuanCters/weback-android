package com.weback.robot.core

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.MainActivity
import com.weback.robot.WeBackApplication
import com.weback.robot.domain.model.CommandResult
import com.weback.robot.domain.model.RobotCommand
import com.weback.robot.domain.model.RobotMode
import com.weback.robot.domain.model.RobotState
import com.weback.robot.protocol.RobotTransport
import com.weback.robot.protocol.local.LocalTelemetryEvent
import com.weback.robot.protocol.local.LocalTelemetrySourceKind
import com.weback.robot.protocol.local.LocalTelemetryStreamSource
import com.weback.robot.testutils.TestDispatcherProvider
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UnavailableLocateTest {
    @get:Rule val ui = createEmptyComposeRule()

    @Test fun receiveOnlyLocateStaysUnavailableBeforeAndDuringObservation() {
        val app = ApplicationProvider.getApplicationContext<WeBackApplication>()
        val calls = CopyOnWriteArrayList<RobotCommand>()
        val robot = object : RobotTransport {
            override val robotState = MutableStateFlow(RobotState(mode = RobotMode.DOCK))
            override suspend fun sendCommand(command: RobotCommand): CommandResult {
                calls.add(command)
                check(command == RobotCommand.CLEAN) { "Unexpected dashboard command: $command" }
                val reported = RobotState(mode = RobotMode.CLEAN)
                robotState.value = reported
                return CommandResult.Acknowledged(reported)
            }
        }
        val streams = AtomicInteger()
        val source = object : LocalTelemetryStreamSource {
            override val sourceKind = LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY
            override fun openStream() = flow {
                streams.incrementAndGet()
                emit(LocalTelemetryEvent.Connected())
                awaitCancellation()
            }
            override fun close() = Unit
        }
        val scheduler = TestCoroutineScheduler()
        val container = OfflineAppContainer(
            context = app,
            dispatcherProvider = TestDispatcherProvider(StandardTestDispatcher(scheduler)),
            robotTransportOverride = robot,
            localStreamSourceOverride = source
        )
        app.replaceContainerForTesting(container)
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                ui.onNodeWithTag("btn_open_local_map").performScrollTo().performClick()
                fun tapLocateTwice() {
                    ui.onNodeWithTag("btn_local_unsupported_locate").performScrollTo().assertIsDisplayed()
                        .assertTextEquals("Locate — UNSUPPORTED").assertIsNotEnabled()
                        .performTouchInput { click(); click() }
                    ui.runOnIdle { scheduler.runCurrent() }
                    assertEquals(emptyList<RobotCommand>(), calls.toList())
                }
                tapLocateTwice()
                assertEquals(0, streams.get())
                ui.onNodeWithTag("input_live_target_ip").performScrollTo().performTextInput("192.168.1.77")
                ui.runOnIdle { scheduler.runCurrent() }
                ui.onNodeWithTag("checkbox_live_confirm").performScrollTo().performClick()
                ui.runOnIdle { scheduler.runCurrent() }
                ui.onNodeWithTag("btn_live_connect").performScrollTo().assertIsEnabled().performClick()
                ui.runOnIdle { scheduler.runCurrent() }
                assertEquals(1, streams.get())
                tapLocateTwice()
                assertEquals(1, streams.get())
                ui.onNodeWithTag("btn_back_to_simulator").assertIsDisplayed().performClick()
                ui.onNodeWithTag("btn_clean").performScrollTo().assertIsEnabled().performClick()
                ui.runOnIdle { scheduler.runCurrent() }
                assertEquals(listOf(RobotCommand.CLEAN), calls.toList())
            }
        } finally {
            app.replaceContainerForTesting(VariantAppContainerFactory.create(app))
        }
    }
}
