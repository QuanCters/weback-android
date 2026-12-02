package com.weback.robot.ui.navigation

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.MainActivity
import com.weback.robot.WeBackApplication
import com.weback.robot.core.DefaultPilotContainer
import com.weback.robot.core.MonotonicClock
import com.weback.robot.core.VariantAppContainerFactory
import com.weback.robot.domain.model.RobotState
import com.weback.robot.domain.settings.SettingRequest
import com.weback.robot.domain.settings.SimulatorSetting.SUCTION
import com.weback.robot.domain.settings.SimulatorSettingsProfile
import com.weback.robot.protocol.SimulatorConfig
import com.weback.robot.protocol.SimulatorRobotTransport
import com.weback.robot.testutils.TestDispatcherProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@OptIn(ExperimentalCoroutinesApi::class)
class SettingsWorkspaceReturnTest {
    @get:Rule val ui = createEmptyComposeRule()

    @Test fun systemBackFromPilotSheetPreservesVerifiedQuietWithOneFixtureWrite() {
        val app = ApplicationProvider.getApplicationContext<WeBackApplication>()
        val dispatcher = StandardTestDispatcher()
        val writes = mutableListOf<SettingRequest>()
        val sim = SimulatorRobotTransport(RobotState(), TestDispatcherProvider(dispatcher), SimulatorConfig(),
            MonotonicClock { dispatcher.scheduler.currentTime }, SimulatorSettingsProfile(supportsSuction = true),
            autoReportSettings = false, onFixtureWrite = writes::add)
        app.replaceContainerForTesting(DefaultPilotContainer(context = app, robotTransportOverride = sim))
        try {
            ActivityScenario.launch(MainActivity::class.java).use { activity ->
                fun show(label: String) = ui.onNodeWithText(label).performScrollTo().assertIsDisplayed()
                show("Suction power reported: Unknown")
                ui.onNodeWithTag("settings_SUCTION_4").performScrollTo().performClick()
                assertEquals(emptyList<SettingRequest>(), writes)
                ui.onNodeWithTag("settings_SUCTION_apply").performScrollTo().performClick()
                ui.runOnIdle {
                    dispatcher.scheduler.advanceTimeBy(250)
                    dispatcher.scheduler.runCurrent()
                }
                val request = writes.single()
                assertEquals(SettingRequest(1L, SUCTION, 4), request)
                show("Suction power: Pending")
                show("Suction power reported: Unknown")
                ui.runOnIdle { sim.receiveSettingReport(request, SUCTION, 4) }
                show("Suction power reported: Quiet")
                ui.onNodeWithTag("btn_open_pilot_readiness").performScrollTo().performClick()
                ui.onNodeWithTag("pilot_mode_badge").assertIsDisplayed()
                ui.onNodeWithTag("settings_SUCTION_apply").assertDoesNotExist()
                activity.onActivity { it.onBackPressedDispatcher.onBackPressed() }
                ui.onNodeWithTag("pilot_mode_badge").assertDoesNotExist()
                show("Suction power reported: Quiet")
                ui.runOnIdle { dispatcher.scheduler.advanceTimeBy(5_001); dispatcher.scheduler.runCurrent() }
                assertEquals(listOf(SettingRequest(1L, SUCTION, 4)), writes)
            }
        } finally {
            app.replaceContainerForTesting(VariantAppContainerFactory.create(app))
        }
    }
}
