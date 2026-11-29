package com.weback.robot.ui.map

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
}
