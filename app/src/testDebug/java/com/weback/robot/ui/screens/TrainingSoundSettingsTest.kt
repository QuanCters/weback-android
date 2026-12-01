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
