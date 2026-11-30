package com.weback.robot.ui.screens

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.core.MonotonicClock
import com.weback.robot.domain.model.RobotState
import com.weback.robot.domain.settings.SettingRequest
import com.weback.robot.domain.settings.SimulatorSetting.WATER
import com.weback.robot.domain.settings.SimulatorSettingsProfile
import com.weback.robot.protocol.SimulatorConfig
import com.weback.robot.protocol.SimulatorRobotTransport
import com.weback.robot.testutils.TestDispatcherProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class WaterSettingAdmissionTest {
    @get:Rule val ui = createComposeRule()
    private val dispatcher = StandardTestDispatcher()
    private val writes = mutableListOf<SettingRequest>()

    private fun simulator(supported: Boolean, tank: Boolean?, current: Boolean = true) =
        SimulatorRobotTransport(RobotState(hasCurrentStatus = current), TestDispatcherProvider(dispatcher),
            SimulatorConfig(), MonotonicClock { dispatcher.scheduler.currentTime },
            SimulatorSettingsProfile(supportsWater = supported, tankPresent = tank), false, writes::add)

    @Test fun missingTankCapabilityOrCurrentStatusProducesZeroWaterWrites() {
        val unavailable = listOf(false to null, false to false, false to true, true to null, true to false)
        for ((supported, tank) in unavailable) {
            simulator(supported, tank).use { sim ->
                assertNull(sim.submitSetting(WATER, 7))
                dispatcher.scheduler.advanceTimeBy(5001)
                assertEquals(emptyList<SettingRequest>(), writes)
            }
        }
        simulator(true, true, current = false).use { sim ->
            assertNull(sim.submitSetting(WATER, 23))
            dispatcher.scheduler.advanceTimeBy(5001)
            assertEquals(emptyList<SettingRequest>(), writes)
        }
    }

    @Test fun onlySupportedLevelsCanReachTheWaterWriter() {
        simulator(true, true).use { sim ->
            ui.setContent { SimulatorSettingsPanel(sim) }
            ui.onNodeWithText("Off", ignoreCase = true).assertDoesNotExist()
            ui.onNodeWithTag("settings_WATER_0").assertDoesNotExist()
            for (key in listOf(0, 8, 24)) assertNull(sim.submitSetting(WATER, key))
            ui.onNodeWithTag("settings_WATER_23").performClick()
            dispatcher.scheduler.advanceTimeBy(5001)
            assertEquals(emptyList<SettingRequest>(), writes)
            ui.onNodeWithTag("settings_WATER_apply").performClick()
            dispatcher.scheduler.advanceTimeBy(251)
            assertEquals(listOf(WATER to 23), writes.map { it.setting to it.key })
        }
    }
}
