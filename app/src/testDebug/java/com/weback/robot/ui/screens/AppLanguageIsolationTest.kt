package com.weback.robot.ui.screens

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.MainActivity
import com.weback.robot.WeBackApplication
import com.weback.robot.core.MonotonicClock
import com.weback.robot.core.DefaultPilotContainer
import com.weback.robot.core.VariantAppContainerFactory
import com.weback.robot.domain.model.CommandResult
import com.weback.robot.domain.model.RobotCommand
import com.weback.robot.domain.model.RobotState
import com.weback.robot.protocol.RobotTransport
import com.weback.robot.testutils.TestDispatcherProvider
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "en")
class AppLanguageIsolationTest {
    @get:Rule val ui = createEmptyComposeRule()

    @Test fun appLanguageChangesWithoutSendingDeviceCommands() {
        val app = ApplicationProvider.getApplicationContext<WeBackApplication>()
        val commands = CopyOnWriteArrayList<RobotCommand>()
        val recorder = object : RobotTransport {
            override val robotState = MutableStateFlow(RobotState())
            override suspend fun sendCommand(command: RobotCommand): CommandResult {
                commands.add(command)
                return CommandResult.Acknowledged(robotState.value)
            }
        }
        val dispatcher = StandardTestDispatcher()
        app.replaceContainerForTesting(DefaultPilotContainer(
            context = app, robotTransportOverride = recorder,
            dispatcherProvider = TestDispatcherProvider(dispatcher),
            clock = MonotonicClock { dispatcher.scheduler.currentTime }
        ))
        fun settleCallbacks() = ui.runOnIdle { dispatcher.scheduler.advanceUntilIdle() }
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                ui.onNodeWithText("Robot Telemetry").performScrollTo().assertIsDisplayed()
                ui.onNodeWithText("Tiếng Việt").performScrollTo().performClick()
                fun checkVietnamese() {
                    ui.onNodeWithText("Trạng thái rô-bốt").performScrollTo().assertIsDisplayed()
                    scenario.onActivity {
                        assertEquals("vi", it.resources.configuration.locales[0].language)
                        assertSame(recorder, (it.application as WeBackApplication).container.robotTransport)
                    }
                    settleCallbacks()
                    ui.onNodeWithTag("settings_SOUND_apply").assertDoesNotExist()
                    assertEquals(emptyList<RobotCommand>(), commands.toList())
                }
                checkVietnamese()
                scenario.recreate()
                checkVietnamese()
                ui.onNodeWithText("English").performScrollTo().performClick()
                ui.onNodeWithText("Robot Telemetry").performScrollTo().assertIsDisplayed()
                settleCallbacks()
                assertEquals(emptyList<RobotCommand>(), commands.toList())

                // Exercise the same adapter through a separate, explicit dashboard action.
                ui.onNodeWithTag("btn_clean").performScrollTo().assertIsEnabled().performClick()
                settleCallbacks()
                assertEquals(listOf(RobotCommand.CLEAN), commands.toList())
            }
        } finally {
            app.replaceContainerForTesting(VariantAppContainerFactory.create(app))
        }
    }
}
