package com.weback.robot.ui.map

import androidx.compose.ui.test.assertIsDisplayed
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
import com.weback.robot.core.OfflineAppContainer
import com.weback.robot.core.VariantAppContainerFactory
import com.weback.robot.domain.model.CommandResult
import com.weback.robot.domain.model.RobotCommand
import com.weback.robot.domain.model.RobotState
import com.weback.robot.protocol.RobotTransport
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(AndroidJUnit4::class)
class TrainingMapListTest {
    @get:Rule val ui = createEmptyComposeRule()

    @Test fun cancelRemovalKeepsTheTrainingRevisionAndSendsNoCommand() {
        val app = ApplicationProvider.getApplicationContext<WeBackApplication>()
        val commands = CopyOnWriteArrayList<RobotCommand>()
        val transport = object : RobotTransport {
            override val robotState = MutableStateFlow(RobotState())
            override suspend fun sendCommand(command: RobotCommand): CommandResult {
                commands += command
                return CommandResult.Acknowledged(robotState.value)
            }
        }
        app.replaceContainerForTesting(OfflineAppContainer(context = app, robotTransportOverride = transport))
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                ui.onNodeWithTag("btn_open_local_map").performScrollTo().performClick()
                ui.onNodeWithText("Browse training maps").performScrollTo().performClick()
                ui.onNodeWithText("M · revision 8").performClick()
                ui.onNodeWithText("Remove from training list").performClick()
                ui.onNodeWithText("Cancel").performClick()
                ui.onNodeWithText("M · revision 8").assertIsDisplayed()
                ui.runOnIdle { assertEquals(emptyList<RobotCommand>(), commands.toList()) }
            }
        } finally {
            app.replaceContainerForTesting(VariantAppContainerFactory.create(app))
        }
    }
}
