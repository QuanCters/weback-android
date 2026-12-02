package com.weback.robot.ui.map

import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.weback.robot.MainActivity
import com.weback.robot.WeBackApplication
import com.weback.robot.core.MonotonicClock
import com.weback.robot.core.OfflineAppContainer
import com.weback.robot.protocol.local.SyntheticReplayTelemetrySource
import com.weback.robot.protocol.local.codec.HoslamTestFixtures
import com.weback.robot.testutils.TestDispatcherProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.app.local.LocalMapConnectionState
import com.weback.robot.app.local.LocalMapRepositoryState
import com.weback.robot.app.local.ReplayClockFixture
import com.weback.robot.app.local.SyntheticReplayPlaybackState
import com.weback.robot.protocol.local.LocalTelemetrySourceKind
import com.weback.robot.ui.theme.WeBackTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReplayClockTruthfulnessUiTest {
    @get:Rule val compose = createComposeRule()

    private fun show(fixture: ReplayClockFixture) {
        compose.setContent {
            val state by fixture.repo.state.collectAsState()
            WeBackTheme(dynamicColor = false) {
                MapScreen(MapViewModel.mapToUiState(state), {}, {}, {}, {})
            }
        }
    }

    @Test fun rep019_pausedIdentityForStaleConnectingAndWaiting() {
        for (connection in listOf(LocalMapConnectionState.STALE, LocalMapConnectionState.CONNECTING,
                                   LocalMapConnectionState.WAITING_FOR_MAP)) {
            val ui = MapViewModel.mapToUiState(LocalMapRepositoryState(
                sourceKind = LocalTelemetrySourceKind.SYNTHETIC_REPLAY,
                replayState = SyntheticReplayPlaybackState.PAUSED, connectionState = connection))
            assertTrue(ui.connectionStateLabel, ui.connectionStateLabel.contains("PAUSED (SYNTHETIC REPLAY)"))
            assertFalse(ui.connectionStateLabel.contains("(LIVE)"))
        }
    }

    @Test fun rep021_ageNodeKeepsFiveSecondsDuringPause() = ReplayClockFixture().use {
        it.mapped()
        it.refresh(5000)
        it.repo.pauseReplay()
        show(it)
        compose.onNodeWithTag("local_map_age_label").assertTextContains("Map Age: 5000 ms (5s)")
        compose.runOnIdle { it.refresh(60000) }
        compose.onNodeWithTag("local_map_age_label").assertTextContains("Map Age: 5000 ms (5s)")
        assertEquals(5000L, it.state.mapAgeMs)
    }

    @Test fun rep035_pausedLabelSurvivesConnectionEventOnScreen(): Unit = ReplayClockFixture().use {
        it.repo.pauseReplay()
        show(it)
        compose.onNodeWithTag("local_map_state_label").assertTextContains("PAUSED (SYNTHETIC REPLAY)")
        compose.runOnIdle { it.connected() }
        assertEquals(LocalMapConnectionState.WAITING_FOR_MAP, it.state.connectionState)
        compose.onNodeWithTag("local_map_state_label").assertTextContains("PAUSED (SYNTHETIC REPLAY)")
    }

    @Test fun rep037_eachReachablePausedStateKeepsSourceIdentity() {
        val active = listOf(LocalMapConnectionState.CONNECTING, LocalMapConnectionState.WAITING_FOR_MAP,
            LocalMapConnectionState.STREAMING, LocalMapConnectionState.STALE)
        val labels = active.map { state ->
            MapViewModel.mapToUiState(LocalMapRepositoryState(
                connectionState = state, replayState = SyntheticReplayPlaybackState.PAUSED)).connectionStateLabel
        }
        assertTrue(labels.toString(), labels.all { it.contains("PAUSED (SYNTHETIC REPLAY)") && !it.contains("(LIVE)") })
    }

    @Test fun rep020_sourceAndAccessibilityRemainSyntheticThroughEveryPlaybackState() = ReplayClockFixture().use {
        it.repo.stopSession()
        show(it)
        fun checkLabel(label: String) {
            compose.onNodeWithTag("local_map_source_badge").assertTextContains("SYNTHETIC REPLAY")
            compose.onNodeWithTag("local_map_state_label").assertTextContains(label)
            val summary = MapViewModel.mapToUiState(it.state).accessibilitySummary
            assertTrue(summary.contains("SYNTHETIC REPLAY"))
            assertFalse(summary.replace("NOT LIVE", "").contains("LIVE"))
            assertFalse(it.state.isLive)
        }
        checkLabel("IDLE")
        it.repo.playOrResumeReplay()
        it.scheduler.runCurrent()
        it.mapped()
        checkLabel("PLAYING (SYNTHETIC REPLAY — NOT LIVE)")
        it.repo.pauseReplay()
        checkLabel("PAUSED (SYNTHETIC REPLAY)")
        it.repo.playOrResumeReplay()
        it.event(com.weback.robot.protocol.local.LocalTelemetryEvent.EndOfStream)
        checkLabel("DISCONNECTED / STALE")
        it.repo.restartReplay()
        it.scheduler.runCurrent()
        it.connected()
        it.bytes(HoslamTestFixtures.loadResourceBytes("bad_checksum.bin"))
        checkLabel("ERROR (INVALID_CHECKSUM)")
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class ReplayClockRecreationTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun rep022_recreateWhilePlaying() = recreateReplay(paused = false)
    @Test fun rep023_recreateWhilePaused() = recreateReplay(paused = true)

    private fun recreateReplay(paused: Boolean) {
        val app = ApplicationProvider.getApplicationContext<WeBackApplication>()
        val scheduler = TestCoroutineScheduler()
        val dispatcher = StandardTestDispatcher(scheduler)
        var now = 0L
        var opens = 0
        val map = HoslamTestFixtures.buildMapFrameBytes(1, 1, byteArrayOf(7))
        val container = OfflineAppContainer(
            context = app, dispatcherProvider = TestDispatcherProvider(dispatcher), clock = MonotonicClock { now },
            localStreamSourceOverride = SyntheticReplayTelemetrySource(
                fixtureBytesProvider = { opens++; map + map }, expectedSha256Hex = null,
                chunkSizeBytes = map.size, stepDelayMs = 1000, ioDispatcher = dispatcher
            )
        )
        app.replaceContainerForTesting(container)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.onNodeWithTag("btn_open_local_map").performScrollTo().performClick()
            compose.onNodeWithTag("btn_replay_play").performScrollTo().performClick()
            scheduler.runCurrent()
            val repo = container.localMapRepository
            now = 5000
            repo.refreshClock()
            if (paused) repo.pauseReplay()
            scheduler.runCurrent()
            val before = repo.state.value
            assertEquals(1L, before.mapCount)
            assertEquals(5000L, before.mapAgeMs)
            scenario.recreate()
            if (paused) now += 60000
            repo.refreshClock()
            compose.onNodeWithTag("local_map_source_badge").assertTextContains("SYNTHETIC REPLAY")
            val label = if (paused) "PAUSED (SYNTHETIC REPLAY)" else "PLAYING (SYNTHETIC REPLAY — NOT LIVE)"
            compose.onNodeWithTag("local_map_state_label").assertTextContains(label)
            assertEquals(before, repo.state.value)
            if (paused) {
                scheduler.advanceTimeBy(60000)
                scheduler.runCurrent()
                assertEquals(before, repo.state.value)
                repo.playOrResumeReplay()
            }
            scheduler.advanceTimeBy(1000)
            scheduler.runCurrent()
            assertEquals(1, opens)
            assertEquals(2L, repo.state.value.mapCount)
            assertEquals(SyntheticReplayPlaybackState.COMPLETED, repo.state.value.replayState)
        }
    }
}
