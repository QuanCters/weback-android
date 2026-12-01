package com.weback.robot.ui.screens

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.WeBackApplication
import com.weback.robot.core.DefaultPilotContainer
import com.weback.robot.core.VariantAppContainerFactory
import com.weback.robot.MainActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import android.os.Looper
import java.time.Duration
import com.weback.robot.core.MonotonicClock
import com.weback.robot.domain.model.RobotState
import com.weback.robot.domain.settings.SettingRequest
import com.weback.robot.domain.settings.SettingStatus
import com.weback.robot.domain.settings.SimulatorSetting.SOUND
import com.weback.robot.domain.settings.SimulatorSettingsProfile
import com.weback.robot.protocol.SimulatorConfig
import com.weback.robot.protocol.SimulatorRobotTransport
import com.weback.robot.testutils.TestDispatcherProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull

@RunWith(AndroidJUnit4::class)
class TrainingSoundSettingsTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun trainingSoundDraftDoesNotChangeReadbackUntilApplied() {
        ui.onNodeWithText("Sound reported: Off").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("On").performScrollTo().performClick()
        ui.onNodeWithText("Sound reported: Off").assertExists()
        ui.onNodeWithText("Apply Sound").performScrollTo().performClick()
        ui.waitUntil(5_000) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
            ui.onAllNodesWithText("Sound reported: On").fetchSemanticsNodes().size == 1
        }
        ui.onNodeWithText("Sound: Applied").assertExists()
    }
}

@RunWith(AndroidJUnit4::class)
@OptIn(ExperimentalCoroutinesApi::class)
class TrainingSoundDraftNavigationTest {
    @get:Rule val ui = createEmptyComposeRule()

    @Test fun leavingWithADraftPreservesReportedOffAndSendsNothing() {
        val app = ApplicationProvider.getApplicationContext<WeBackApplication>()
        val dispatcher = StandardTestDispatcher()
        val writes = mutableListOf<SettingRequest>()
        val sim = SimulatorRobotTransport(RobotState(), TestDispatcherProvider(dispatcher), SimulatorConfig(),
            MonotonicClock { dispatcher.scheduler.currentTime }, SimulatorSettingsProfile(initialSoundEnabled = false),
            autoReportSettings = false, onFixtureWrite = writes::add)
        app.replaceContainerForTesting(DefaultPilotContainer(context = app, robotTransportOverride = sim))
        try {
            ActivityScenario.launch(MainActivity::class.java).use { activity ->
                ui.onNodeWithTag("settings_SOUND_1").performScrollTo().performClick()
                ui.onNodeWithText("Selected: On").assertExists()
                ui.onNodeWithTag("btn_open_pilot_readiness").performScrollTo().performClick()
                ui.onNodeWithTag("pilot_mode_badge").assertIsDisplayed()
                ui.onNodeWithTag("settings_SOUND_apply").assertDoesNotExist()
                ui.runOnIdle { dispatcher.scheduler.advanceTimeBy(501) }
                activity.onActivity { it.onBackPressedDispatcher.onBackPressed() }
                ui.onNodeWithText("Sound reported: Off").performScrollTo().assertIsDisplayed()
                ui.onNodeWithTag("settings_SOUND_apply").assertIsNotEnabled()
                assertEquals(emptyList<SettingRequest>(), writes)

                ui.onNodeWithTag("settings_SOUND_1").performScrollTo().performClick()
                ui.onNodeWithTag("settings_SOUND_apply").performScrollTo().performClick()
                ui.runOnIdle { dispatcher.scheduler.advanceTimeBy(251) }
                assertEquals(listOf(SettingRequest(1, SOUND, 1)), writes)
            }
        } finally {
            app.replaceContainerForTesting(VariantAppContainerFactory.create(app))
            sim.close()
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class TrainingSoundReadbackTest {
    @Test fun unsupportedAndUnconfirmedSoundNeverWriteOrChangeTheLastReport() {
        val dispatcher = StandardTestDispatcher()
        val writes = mutableListOf<SettingRequest>()
        fun fixture(sound: Boolean?) = SimulatorRobotTransport(RobotState(), TestDispatcherProvider(dispatcher),
            SimulatorConfig(), MonotonicClock { dispatcher.scheduler.currentTime },
            SimulatorSettingsProfile(initialSoundEnabled = sound), autoReportSettings = false, onFixtureWrite = writes::add)
        fixture(null).use { sim ->
            assertNull(sim.submitSetting(SOUND, 1))
            dispatcher.scheduler.advanceTimeBy(251)
            assertEquals(emptyList<SettingRequest>(), writes)
        }
        fixture(false).use { sim ->
            assertNull(sim.submitSetting(SOUND, 2))
            dispatcher.scheduler.advanceTimeBy(251)
            assertEquals(emptyList<SettingRequest>(), writes)
            val first = requireNotNull(sim.submitSetting(SOUND, 1))
            sim.receiveSettingReport(first, SOUND, 1)
            assertEquals(SettingStatus.Pending, sim.settingFeedback.value.status)
            dispatcher.scheduler.advanceTimeBy(251)
            assertEquals(listOf(first), writes)
            sim.rejectSetting(first)
            assertEquals(SettingStatus.Rejected, sim.settingFeedback.value.status)
            assertEquals(0, sim.settingFeedback.value.reported[SOUND])

            val second = requireNotNull(sim.submitSetting(SOUND, 1))
            dispatcher.scheduler.advanceTimeBy(251)
            sim.receiveSettingReport(first, SOUND, 1)
            assertEquals(SettingStatus.Pending, sim.settingFeedback.value.status)
            sim.receiveSettingReport(second, SOUND, 0)
            assertEquals(SettingStatus.Uncertain, sim.settingFeedback.value.status)
            assertEquals(0, sim.settingFeedback.value.reported[SOUND])
            sim.receiveSettingReport(second, SOUND, 1)
            assertEquals(SettingStatus.Applied, sim.settingFeedback.value.status)
            assertEquals(1, sim.settingFeedback.value.reported[SOUND])
            assertEquals(listOf(first, second), writes)
        }
    }
}
