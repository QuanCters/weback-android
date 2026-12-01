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
import com.weback.robot.core.DefaultPilotContainer
import com.weback.robot.core.VariantAppContainerFactory
import com.weback.robot.domain.model.CommandResult
import com.weback.robot.domain.model.RobotCommand
import com.weback.robot.domain.model.RobotState
import com.weback.robot.protocol.RobotTransport
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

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
        app.replaceContainerForTesting(DefaultPilotContainer(context = app, robotTransportOverride = recorder))
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                ui.onNodeWithText("Robot Telemetry").performScrollTo().assertIsDisplayed()
                ui.onNodeWithText("Tiếng Việt").performScrollTo().performClick()
                fun checkVietnamese() {
                    ui.onNodeWithText("Trạng thái rô-bốt").performScrollTo().assertIsDisplayed()
                    scenario.onActivity { assertEquals("vi", it.resources.configuration.locales[0].language) }
                    ui.onNodeWithTag("settings_SOUND_apply").assertDoesNotExist()
                    assertEquals(emptyList<RobotCommand>(), commands.toList())
                }
                checkVietnamese()
                scenario.recreate()
                checkVietnamese()
                ui.onNodeWithText("English").performScrollTo().performClick()
                ui.onNodeWithText("Robot Telemetry").performScrollTo().assertIsDisplayed()
                assertEquals(emptyList<RobotCommand>(), commands.toList())

                // Exercise the same adapter through a separate, explicit dashboard action.
                ui.onNodeWithTag("btn_clean").performScrollTo().assertIsEnabled().performClick()
                ui.waitUntil(5_000) { commands.isNotEmpty() }
                assertEquals(listOf(RobotCommand.CLEAN), commands.toList())
            }
        } finally {
            app.replaceContainerForTesting(VariantAppContainerFactory.create(app))
        }
    }
}
