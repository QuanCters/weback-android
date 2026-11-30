package com.weback.robot.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.core.MonotonicClock
import com.weback.robot.domain.device.DeviceCapabilityRegistry
import com.weback.robot.domain.device.SimulatorModeModel
import com.weback.robot.domain.model.RobotMode
import com.weback.robot.domain.model.RobotState
import com.weback.robot.domain.settings.SettingRequest
import com.weback.robot.domain.settings.SimulatorSetting.MODE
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
class SimulatorModeProfileTest {
    @get:Rule val ui = createComposeRule()
    private val dispatcher = StandardTestDispatcher()
    private val writes = mutableListOf<SettingRequest>()

    private fun simulator(model: SimulatorModeModel, state: RobotState) = SimulatorRobotTransport(
        state, TestDispatcherProvider(dispatcher), SimulatorConfig(), MonotonicClock { dispatcher.scheduler.currentTime },
        SimulatorSettingsProfile(modeModel = model), autoReportSettings = false, onFixtureWrite = writes::add
    )

    @Test fun onlyDeclaredModelKeysAreAvailableThroughTheSimulatorRegistry() {
        val registry = DeviceCapabilityRegistry.simulator
        assertEquals(listOf(11, 31), registry.modeChoices(SimulatorModeModel.STANDARD).map { it.key })
        assertEquals(listOf(11), registry.modeChoices(SimulatorModeModel.AUTOMATIC_ONLY).map { it.key })
        assertEquals(emptyList<Int>(), registry.modeChoices(SimulatorModeModel.UNKNOWN).map { it.key })
        for (other in listOf(DeviceCapabilityRegistry.local("rapido-r8s-"), DeviceCapabilityRegistry.pilot("xs-x8-eu-"))) {
            assertTrueNoMode(other)
        }
    }

    private fun assertTrueNoMode(registry: DeviceCapabilityRegistry) {
        assertEquals(emptyList<Int>(), registry.modeChoices(SimulatorModeModel.STANDARD).map { it.key })
    }

    @Test fun dockedStandardApplyWritesTheDeclaredKeyOnce() {
        simulator(SimulatorModeModel.STANDARD, RobotState()).use { sim ->
            ui.setContent { Column(Modifier.verticalScroll(rememberScrollState())) { SimulatorSettingsPanel(sim) } }
            ui.onNodeWithTag("settings_MODE_31").performScrollTo().performClick()
            assertEquals(0, writes.size)
            ui.onNodeWithTag("settings_MODE_apply").performScrollTo().performClick()
            dispatcher.scheduler.advanceTimeBy(251)
            assertEquals(listOf(MODE to 31), writes.map { it.setting to it.key })
        }
    }

    @Test fun idleShowsDockOnlyChoiceDisabledAndAdmissionRejectsUnsupportedKeys() {
        simulator(SimulatorModeModel.STANDARD, RobotState(mode = RobotMode.IDLE, isDocked = false)).use { sim ->
            ui.setContent { Column(Modifier.verticalScroll(rememberScrollState())) { SimulatorSettingsPanel(sim) } }
            ui.onNodeWithTag("settings_MODE_31").performScrollTo().assertIsNotEnabled()
            assertNull(sim.submitSetting(MODE, 31))
        }
        for (model in listOf(SimulatorModeModel.AUTOMATIC_ONLY, SimulatorModeModel.UNKNOWN)) {
            simulator(model, RobotState()).use { sim ->
                assertNull(sim.submitSetting(MODE, 31))
                assertNull(sim.submitSetting(MODE, 3))
                if (model == SimulatorModeModel.UNKNOWN) assertNull(sim.submitSetting(MODE, 11))
                dispatcher.scheduler.advanceTimeBy(251)
            }
        }
        assertEquals(0, writes.size)
    }
}
