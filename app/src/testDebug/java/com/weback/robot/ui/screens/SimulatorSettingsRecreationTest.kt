package com.weback.robot.ui.screens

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
}
