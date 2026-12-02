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
import com.weback.robot.domain.model.RobotState
import com.weback.robot.protocol.RobotTransport
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HistoryWorkspaceStatesTest {
    @get:Rule val ui = createEmptyComposeRule()

    @Test fun confirmedSampleDetailsCancellationAndEmptyHistoryNeverDispatchToRobot() {
        val app = ApplicationProvider.getApplicationContext<WeBackApplication>()
        val sends = CopyOnWriteArrayList<RobotCommand>()
        val recorder = object : RobotTransport {
            override val robotState = MutableStateFlow(RobotState())
            override suspend fun sendCommand(command: RobotCommand): CommandResult {
                sends += command
                error("Unexpected history command")
            }
        }
        app.replaceContainerForTesting(OfflineAppContainer(context = app, robotTransportOverride = recorder))
        try {
            ActivityScenario.launch(MainActivity::class.java).use { activity ->
                fun visible(label: String) = ui.onNodeWithText(label).performScrollTo().assertIsDisplayed()
                val runA = "Run A · 2026-01-01T10:00:00Z"
                val runB = "Run B · 2025-12-31T11:00:00Z"
                visible("Select a device to view its history.")
                visible("View sample history").performClick()
                visible("Load more runs").performClick()
                visible(runA).performClick()
                for (label in listOf("Start (UTC): 2026-01-01T10:00:00Z", "Duration: 720 s",
                    "Area: 14.5 m²", "Outcome: Unknown")) visible(label)
                visible("Remove sample run").performClick()
                ui.onNodeWithText("Cancel").performClick()
                visible("Run A")
                activity.onActivity { it.onBackPressedDispatcher.onBackPressed() }
                visible(runA)
                assertEquals(emptyList<RobotCommand>(), sends.toList())
                for (row in listOf(runA, runB)) {
                    visible(row).performClick()
                    visible("Remove sample run").performClick()
                    ui.onNodeWithText("Remove").performClick()
                    ui.onNodeWithText(row).assertDoesNotExist()
                }
                visible("No cleaning runs on this page.")
                ui.onNodeWithText("Load more runs").assertDoesNotExist()
                ui.onNodeWithText(runA).assertDoesNotExist()
                activity.onActivity { it.onBackPressedDispatcher.onBackPressed() }
                visible("View sample history")
                assertEquals(emptyList<RobotCommand>(), sends.toList())
            }
        } finally {
            app.replaceContainerForTesting(VariantAppContainerFactory.create(app))
        }
    }
}
