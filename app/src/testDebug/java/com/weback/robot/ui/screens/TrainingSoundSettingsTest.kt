package com.weback.robot.ui.screens

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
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

@OptIn(ExperimentalCoroutinesApi::class)
class TrainingSoundReadbackTest {
    @Test fun unsupportedAndUnconfirmedSoundNeverWriteOrChangeTheLastReport() {
        val dispatcher = StandardTestDispatcher()
        val writes = mutableListOf<SettingRequest>()
        fun fixture(sound: Boolean?) = SimulatorRobotTransport(RobotState(), TestDispatcherProvider(dispatcher),
            SimulatorConfig(), MonotonicClock { dispatcher.scheduler.currentTime },
            SimulatorSettingsProfile(initialSoundEnabled = sound), autoReportSettings = false, onFixtureWrite = writes::add)
        fixture(null).use { assertNull(it.submitSetting(SOUND, 1)) }
        fixture(false).use { sim ->
            assertNull(sim.submitSetting(SOUND, 2))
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
