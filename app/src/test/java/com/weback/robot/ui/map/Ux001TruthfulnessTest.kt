package com.weback.robot.ui.map

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.app.local.LocalMapConnectionState
import com.weback.robot.app.local.LocalMapRepositoryState
import com.weback.robot.protocol.local.LocalTelemetrySourceKind
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class Ux001TruthfulnessTest {
    @get:Rule val ui = createComposeRule()

    @Test fun dockAndDetailEchoTheSameModelFieldsForEveryStateAndSource() {
        var model by mutableStateOf(MapViewModel.mapToUiState(LocalMapRepositoryState()))
        ui.setContent { MapScreen(model, {}, {}, {}, {}) }
        for (source in LocalTelemetrySourceKind.entries) {
            for (connection in LocalMapConnectionState.entries) {
                val selected = MapViewModel.mapToUiState(LocalMapRepositoryState(
                    connectionState = connection, sourceKind = source,
                    supportsLiveLan = source == LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY
                ))
                ui.runOnIdle { model = selected }
                val dock = hasAnyAncestor(hasTestTag("source_state_dock"))
                ui.onNode(hasTestTag("local_map_state_label") and dock)
                    .assertIsDisplayed().assertTextEquals(selected.connectionStateLabel)
                ui.onNode(hasTestTag("local_map_source_badge") and dock)
                    .assertIsDisplayed().assertTextEquals(selected.sourceBadgeLabel)
                ui.onNode(hasText(selected.connectionStateLabel) and
                    hasAnyAncestor(hasTestTag("local_map_status_card"))).assertExists()
                if (!selected.supportsLiveLan) ui.onNodeWithTag("btn_live_stop").assertDoesNotExist()
            }
        }
    }
}
