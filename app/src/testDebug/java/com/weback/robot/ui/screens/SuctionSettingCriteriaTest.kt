package com.weback.robot.ui.screens

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.core.MonotonicClock
import com.weback.robot.domain.model.RobotMode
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
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class SuctionSettingCriteriaTest {
    @get:Rule val ui = createComposeRule()
    private val dispatcher = StandardTestDispatcher()
    private val writes = mutableListOf<SettingRequest>()

    private fun simulator(state: RobotState = RobotState(), supportsSuction: Boolean = true) =
        SimulatorRobotTransport(state, TestDispatcherProvider(dispatcher), SimulatorConfig(),
            MonotonicClock { dispatcher.scheduler.currentTime },
            SimulatorSettingsProfile(supportsSuction = supportsSuction), false, writes::add)

    private fun advance(ms: Long) {
        dispatcher.scheduler.advanceTimeBy(ms)
        dispatcher.scheduler.runCurrent()
        ui.waitForIdle()
    }

    @Test fun onlyMatchingSuctionReadbackChangesTheReportedLevel() {
        simulator().use { sim ->
            ui.setContent { SimulatorSettingsPanel(sim) }
            val apply = ui.onNodeWithTag("settings_SUCTION_apply")
            ui.onNodeWithTag("settings_SUCTION_4").performClick()
            apply.performClick()
            advance(250)
            val quiet = writes.single()
            assertEquals(SUCTION to 4, quiet.setting to quiet.key)
            ui.runOnIdle { sim.receiveSettingReport(quiet, SUCTION, 5) }
            ui.onNodeWithText("Suction power reported: Unknown").assertExists()
            ui.runOnIdle { sim.receiveSettingReport(quiet, SUCTION, 4) }
            ui.onNodeWithText("Suction power reported: Quiet").assertExists()

            ui.onNodeWithTag("settings_SUCTION_19").performClick()
            val click = requireNotNull(apply.assertIsEnabled().fetchSemanticsNode().config[SemanticsActions.OnClick].action)
            ui.runOnIdle { click(); click() }
            advance(250)
            assertEquals(listOf(SUCTION to 4, SUCTION to 19), writes.map { it.setting to it.key })
            ui.onNodeWithText("Suction power: Pending").assertExists()
            ui.onNodeWithText("Suction power reported: Quiet").assertExists()
            advance(5000)
            ui.onNodeWithText("Suction power: Uncertain").assertExists()
            ui.onNodeWithText("Suction power reported: Quiet").assertExists()
            ui.runOnIdle { sim.rejectSetting(writes.last()) }
            ui.onNodeWithText("Suction power: Rejected").assertExists()
            ui.onNodeWithText("Suction power reported: Quiet").assertExists()
            assertEquals(2, writes.size)
        }
    }

    @Test fun invalidKeyUnknownStatusFaultAndUnsupportedProfileHaveZeroWrites() {
        for (sim in listOf(simulator(RobotState(hasCurrentStatus = false)),
                simulator(RobotState(mode = RobotMode.FAULT)), simulator(supportsSuction = false))) {
            sim.use {
                assertNull(it.submitSetting(SUCTION, 4))
                dispatcher.scheduler.advanceTimeBy(5001)
                assertEquals(emptyList<SettingRequest>(), writes)
            }
        }
        simulator().use {
            assertNull(it.submitSetting(SUCTION, 5))
            dispatcher.scheduler.advanceTimeBy(5001)
            assertEquals(emptyList<SettingRequest>(), writes)
        }
    }

    @Test fun applyCapturedOnReplacedSourceWritesToNeitherDevice() {
        simulator().use { first ->
            simulator().use { second ->
                val source = mutableStateOf(first)
                ui.setContent { SimulatorSettingsPanel(source.value) }
                ui.onNodeWithTag("settings_SUCTION_19").performClick()
                val apply = ui.onNodeWithTag("settings_SUCTION_apply")
                val previousClick = requireNotNull(apply.fetchSemanticsNode().config[SemanticsActions.OnClick].action)
                ui.runOnIdle { source.value = second }
                apply.assertIsNotEnabled()
                ui.runOnIdle { previousClick() }
                advance(5001)
                assertEquals(emptyList<SettingRequest>(), writes)
                ui.onNodeWithTag("settings_SUCTION_4").performClick()
                apply.performClick()
                advance(250)
                assertEquals(listOf(SUCTION to 4), writes.map { it.setting to it.key })
            }
        }
    }
}
