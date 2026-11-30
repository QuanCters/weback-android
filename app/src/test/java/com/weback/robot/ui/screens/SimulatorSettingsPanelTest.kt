package com.weback.robot.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.BuildConfig
import com.weback.robot.domain.model.CommandExecutionState
import com.weback.robot.domain.model.RobotMode
import com.weback.robot.domain.settings.SimulatorSetting
import com.weback.robot.domain.settings.SimulatorSettingsProfile
import com.weback.robot.protocol.SimulatorRobotTransport
import com.weback.robot.testutils.TestDispatcherProvider
import com.weback.robot.ui.DashboardIntent
import com.weback.robot.ui.DashboardViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import com.weback.robot.core.MonotonicClock
import com.weback.robot.domain.model.RobotState
import com.weback.robot.protocol.SimulatorConfig
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SimulatorSettingsPanelTest {
    @get:Rule val compose = createComposeRule()

    @Test fun suctionDraftIsUnconfirmedAndCloseDisablesControl() {
        val simulator = SimulatorRobotTransport()
        try {
            compose.setContent { SimulatorSettingsPanel(simulator) }
            val strong = compose.onNodeWithTag("settings_SUCTION_19")
            if (BuildConfig.BUILD_TYPE != "debug") {
                strong.assertDoesNotExist()
                return
            }
            compose.onNodeWithTag("settings_SUCTION_5").assertDoesNotExist()
            strong.performClick()
            compose.onNodeWithText("Selected: Strong").assertExists()
            compose.onNodeWithText("Suction power reported: Unknown").assertExists()
            compose.runOnIdle { simulator.close() }
            strong.assertIsNotEnabled()
            compose.onNodeWithText("Selected: Strong").assertDoesNotExist()
        } finally {
            simulator.close()
        }
    }

    @Test fun onlyKnownTankWithCapabilityOffersFixtureLevels() {
        for (present in listOf(false, true, null)) {
            for (supported in listOf(false, true)) {
                val simulator = SimulatorRobotTransport(settingsProfile = SimulatorSettingsProfile(
                    supportsWater = supported, tankPresent = present
                ))
                simulator.use {
                    val keys = it.settingsProfile.choices(SimulatorSetting.WATER).map { choice -> choice.key }
                    val expected = if (supported && present == true) listOf(7, 23) else emptyList()
                    assertEquals(expected, keys)
                    if (expected.isEmpty()) assertEquals(null, it.submitSetting(SimulatorSetting.WATER, 7))
                }
            }
        }
    }

    @Test fun selectingModeLeavesSimulatorDockedAndSessionIdle() {
        SimulatorRobotTransport().use { simulator ->
            compose.setContent { SimulatorSettingsPanel(simulator) }
            val spot = compose.onNodeWithTag("settings_MODE_31")
            if (BuildConfig.BUILD_TYPE != "debug") {
                spot.assertDoesNotExist()
                return
            }
            spot.performClick()
            compose.onNodeWithText("Selected: Spot").assertExists()
            compose.onNodeWithText("Cleaning mode reported: Unknown").assertExists()
            assertEquals(RobotMode.DOCK, simulator.robotState.value.mode)
            assertEquals(CommandExecutionState.Idle, simulator.commandSession.state.value.command)
        }
    }

    @Test fun disposedSourceCannotApplyPreviouslySelectedValue() {
        SimulatorRobotTransport().use { first ->
            SimulatorRobotTransport().use { second ->
                val source = mutableStateOf(first)
                compose.setContent { SimulatorSettingsPanel(source.value) }
                val apply = compose.onNodeWithTag("settings_SUCTION_apply")
                if (BuildConfig.BUILD_TYPE != "debug") {
                    apply.assertDoesNotExist()
                    return
                }
                compose.onNodeWithTag("settings_SUCTION_19").performClick()
                val oldClick = requireNotNull(apply.fetchSemanticsNode().config[SemanticsActions.OnClick].action)
                compose.runOnIdle { source.value = second }
                apply.assertIsNotEnabled()
                compose.runOnIdle { oldClick() }
                assertEquals(null, first.settingFeedback.value.request)
                assertEquals(null, second.settingFeedback.value.request)
            }
        }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test fun explicitApplyWaitsForCorrelatedReportAndNeverStartsMotion() {
        val dispatcher = StandardTestDispatcher()
        SimulatorRobotTransport(
            RobotState(), TestDispatcherProvider(dispatcher), SimulatorConfig(), MonotonicClock { 0L },
            SimulatorSettingsProfile(supportsWater = true, tankPresent = true), autoReportSettings = false
        ).use { sim ->
            compose.setContent {
                Column(Modifier.verticalScroll(rememberScrollState())) { SimulatorSettingsPanel(sim) }
            }
            val apply = compose.onNodeWithTag("settings_MODE_apply")
            if (BuildConfig.BUILD_TYPE != "debug") {
                apply.assertDoesNotExist()
                return
            }
            compose.onNodeWithTag("settings_MODE_31").performScrollTo().performClick()
            assertEquals(null, sim.settingFeedback.value.request)
            apply.performScrollTo().assertIsEnabled().performClick()
            compose.waitForIdle()
            val request = requireNotNull(sim.settingFeedback.value.request)
            assertEquals(1L, request.id)
            assertEquals(31, request.key)
            compose.onNodeWithText("Cleaning mode: Pending").assertExists()
            compose.onNodeWithTag("settings_WATER_23").assertIsNotEnabled()
            dispatcher.scheduler.advanceTimeBy(251)
            compose.runOnIdle { sim.receiveSettingReport(request, SimulatorSetting.MODE, 11) }
            compose.onNodeWithText("Cleaning mode: Uncertain").assertExists()
            compose.onNodeWithText("Cleaning mode reported: Unknown").assertExists()
            compose.runOnIdle { sim.receiveSettingReport(request, SimulatorSetting.MODE, 31) }
            compose.onNodeWithText("Cleaning mode reported: Spot").assertExists()
            assertEquals(RobotMode.DOCK, sim.robotState.value.mode)
        }
    }

    @Test fun pendingDashboardMotionDisablesSettingsOnSameSimulator() {
        val dispatcher = StandardTestDispatcher()
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        val dispatchers = TestDispatcherProvider(dispatcher)
        SimulatorRobotTransport(dispatcherProvider = dispatchers).use { simulator ->
            try {
                val dashboard = DashboardViewModel(simulator, dispatchers, scope)
                compose.setContent { SimulatorSettingsPanel(simulator) }
                val quiet = compose.onNodeWithTag("settings_SUCTION_4")
                if (BuildConfig.BUILD_TYPE != "debug") {
                    quiet.assertDoesNotExist()
                    return
                }
                quiet.performClick()
                compose.runOnIdle { dashboard.onIntent(DashboardIntent.Clean) }
                quiet.assertIsNotEnabled()
                compose.onNodeWithText("Selected: Quiet").assertDoesNotExist()
                assertEquals(RobotMode.DOCK, simulator.robotState.value.mode)
            } finally {
                scope.cancel()
                dispatcher.scheduler.runCurrent()
            }
        }
    }
}
