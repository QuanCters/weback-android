package com.weback.robot.ui.map

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.MainActivity
import com.weback.robot.WeBackApplication
import com.weback.robot.protocol.local.LocalTelemetrySourceKind
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "en")
class TrainingMapVariantBoundaryTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun localViewerDoesNotExposeTrainingMapMutations() {
        ui.onNodeWithTag("btn_open_local_map").performScrollTo().performClick()
        ui.onNodeWithTag("local_map_state_label").assertExists()
        ui.onNodeWithTag("btn_replay_play").performScrollTo().performClick()
        val repository = (ui.activity.application as WeBackApplication).container.localMapRepository
        ui.waitUntil(timeoutMillis = 5_000) {
            repository.state.value.sourceKind == LocalTelemetrySourceKind.SYNTHETIC_REPLAY
        }
        ui.onNodeWithText("Browse training maps", useUnmergedTree = true).assertDoesNotExist()
        ui.onNodeWithText("M · revision 8", useUnmergedTree = true).assertDoesNotExist()
        ui.onNodeWithText("Remove from training list", useUnmergedTree = true).assertDoesNotExist()
    }
}
