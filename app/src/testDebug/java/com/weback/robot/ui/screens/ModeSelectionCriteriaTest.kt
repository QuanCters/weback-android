package com.weback.robot.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.core.MonotonicClock
import com.weback.robot.domain.model.RobotMode
import com.weback.robot.domain.model.RobotState
import com.weback.robot.domain.settings.SettingRequest
import com.weback.robot.domain.settings.SimulatorSetting
import com.weback.robot.domain.settings.SimulatorSetting.MODE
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

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class ModeSelectionCriteriaTest {
    @get:Rule val ui = createComposeRule()

    @Test fun identicalModeLabelsDispatchDistinctKeysOnlyAfterApply() {
        val dispatcher = StandardTestDispatcher()
        val writes = mutableListOf<SettingRequest>()
        SimulatorRobotTransport(RobotState(), TestDispatcherProvider(dispatcher), SimulatorConfig(),
            MonotonicClock { dispatcher.scheduler.currentTime }, SimulatorSettingsProfile(spotLabel = "Automatic"),
            autoReportSettings = false, onFixtureWrite = writes::add).use { sim ->
            ui.setContent { Column(Modifier.verticalScroll(rememberScrollState())) { SimulatorSettingsPanel(sim) } }
            val expected = mutableListOf<Pair<SimulatorSetting, Int>>()
            for (key in listOf(11, 31)) {
                ui.onNodeWithTag("settings_MODE_$key").assertTextEquals("Automatic").performScrollTo().performClick()
                dispatcher.scheduler.advanceTimeBy(5001)
                assertEquals(expected, writes.map { it.setting to it.key })
                assertEquals(RobotMode.DOCK, sim.robotState.value.mode)
                ui.onNodeWithTag("settings_MODE_apply").performScrollTo().performClick()
                dispatcher.scheduler.advanceTimeBy(251)
                expected.add(MODE to key)
                assertEquals(expected, writes.map { it.setting to it.key })
                ui.runOnIdle { sim.receiveSettingReport(writes.last(), MODE, key) }
                assertEquals(RobotMode.DOCK, sim.robotState.value.mode)
            }
        }
    }
}
