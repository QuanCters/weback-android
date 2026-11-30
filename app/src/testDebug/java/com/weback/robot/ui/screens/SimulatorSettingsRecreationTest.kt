package com.weback.robot.ui.screens

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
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
import com.weback.robot.core.MonotonicClock
import com.weback.robot.domain.model.RobotState
import com.weback.robot.domain.settings.SettingRequest
import com.weback.robot.domain.settings.SimulatorSetting.WATER
import com.weback.robot.domain.settings.SimulatorSettingsProfile
import com.weback.robot.protocol.SimulatorConfig
import com.weback.robot.protocol.SimulatorRobotTransport
import com.weback.robot.testutils.TestDispatcherProvider
import kotlinx.coroutines.test.StandardTestDispatcher
import com.weback.robot.schedule.FixtureReply
import com.weback.robot.schedule.SimulatorSchedules
import com.weback.robot.schedule.simulatorSchedules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class SimulatorSettingsRecreationTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun recreationClearsDraftAndRetainsExactlyOneOutstandingWaterWrite() {
        val app = ApplicationProvider.getApplicationContext<WeBackApplication>()
        val dispatcher = StandardTestDispatcher()
        val writes = mutableListOf<SettingRequest>()
        val sim = SimulatorRobotTransport(
            RobotState(), TestDispatcherProvider(dispatcher), SimulatorConfig(),
            MonotonicClock { dispatcher.scheduler.currentTime },
            SimulatorSettingsProfile(supportsWater = true, tankPresent = true),
            autoReportSettings = false, onFixtureWrite = { writes.add(it) }
        )
        app.replaceContainerForTesting(DefaultPilotContainer(context = app, robotTransportOverride = sim))
        sim.use {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                val high = compose.onNodeWithTag("settings_WATER_23")
                val apply = compose.onNodeWithTag("settings_WATER_apply")
                val clean = compose.onNodeWithTag("btn_clean")
                high.performScrollTo().performClick()
                apply.assertIsEnabled()
                scenario.recreate()
                apply.assertIsNotEnabled()
                compose.onNodeWithText("Selected: High").assertDoesNotExist()
                assertEquals(null, sim.settingFeedback.value.request)

                high.performScrollTo().performClick()
                apply.performScrollTo().performClick()
                val request = requireNotNull(sim.settingFeedback.value.request)
                assertEquals(SettingRequest(1, WATER, 23), request)
                scenario.recreate()
                clean.assertIsNotEnabled()
                compose.onNodeWithText("Water flow: Pending").assertExists()
                assertSame(request, sim.settingFeedback.value.request)

                compose.runOnIdle { dispatcher.scheduler.advanceTimeBy(5001) }
                clean.assertIsNotEnabled()
                compose.onNodeWithText("Water flow: Uncertain").assertExists()
                compose.runOnIdle { sim.receiveSettingReport(request.copy(), WATER, 23) }
                compose.onNodeWithText("Water flow reported: Unknown").assertExists()
                clean.assertIsNotEnabled()
                compose.runOnIdle { sim.receiveSettingReport(request, WATER, 23) }
                compose.onNodeWithText("Water flow reported: High").assertExists()
                clean.assertIsEnabled()
                assertEquals(listOf(request), writes)
            }
        }
    }
    @Test fun changingHistoryTargetPreservesSettingsAndScheduleOwnership() {
        val app = ApplicationProvider.getApplicationContext<WeBackApplication>()
        val dispatcher = StandardTestDispatcher()
        val writes = mutableListOf<SettingRequest>()
        val sim = SimulatorRobotTransport(
            RobotState(), TestDispatcherProvider(dispatcher), SimulatorConfig(),
            MonotonicClock { dispatcher.scheduler.currentTime },
            SimulatorSettingsProfile(supportsWater = true, tankPresent = true),
            autoReportSettings = false, onFixtureWrite = writes::add
        )
        app.replaceContainerForTesting(DefaultPilotContainer(context = app, robotTransportOverride = sim))
        var scheduleWrites = 0
        val schedules = simulatorSchedules(sim) {
            SimulatorSchedules(lifetime = sim.simulatorLifetime, reply = { scheduleWrites++; FixtureReply.READBACK })
        }
        fun clickTag(tag: String) = compose.onNodeWithTag(tag).performScrollTo().performClick()
        fun clickText(text: String) = compose.onNodeWithText(text).performScrollTo().performClick()
        sim.use {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                clickText("Add schedule")
                clickText("Countdown")
                compose.onNodeWithText("Minutes").performTextReplacement("12")
                compose.onNodeWithText("Review").performClick()
                compose.onNodeWithText("Confirm").performClick()
                clickTag("settings_WATER_23")
                clickTag("settings_WATER_apply")
                val request = requireNotNull(sim.settingFeedback.value.request)
                compose.runOnIdle { dispatcher.scheduler.advanceTimeBy(1000); dispatcher.scheduler.runCurrent() }
                clickText("View sample history")
                clickTag("btn_open_pilot_readiness")
                clickTag("btn_start_mock_pilot")
                compose.onNodeWithTag("pilot_input_region").performScrollTo().performTextInput("+1")
                compose.onNodeWithTag("pilot_input_account").performScrollTo().performTextInput("mock-pilot@offline.invalid")
                compose.onNodeWithTag("pilot_input_password").performScrollTo().performTextInput("MockSecret1!")
                clickTag("btn_pilot_submit_login")
                clickTag("btn_pilot_refresh_inventory")
                clickTag("btn_observe_offline_laser_01")
                compose.onNodeWithTag("btn_pilot_close_sheet").performClick()
                val unavailable = "Cleaning history is not available for this device."
                compose.onNodeWithText(unavailable).assertExists()
                scenario.recreate()
                assertSame(sim, app.container.robotTransport)
                assertSame(request, sim.settingFeedback.value.request)
                assertSame(schedules, simulatorSchedules(sim))
                compose.runOnIdle { sim.receiveSettingReport(request, WATER, 23) }
                compose.onNodeWithText("Water flow reported: High").assertExists()
                compose.onNodeWithText(unavailable).assertExists()
                compose.onAllNodesWithText("Run ", substring = true).assertCountEquals(0)
                compose.onNodeWithText("Countdown · 12 minutes").assertExists()
                assertEquals(listOf(request), writes)
                assertEquals(1, scheduleWrites)
            }
        }
    }

}
