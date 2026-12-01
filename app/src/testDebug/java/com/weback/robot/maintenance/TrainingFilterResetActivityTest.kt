package com.weback.robot.maintenance

import android.os.Looper
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.MainActivity
import java.time.Duration
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class TrainingFilterResetActivityTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun cancellingKeeps64PercentAndOnlyExplicitConfirmationCanProduceVerifiedReset() {
        fun show(label: String) = ui.onNodeWithText(label).performScrollTo().assertIsDisplayed()
        show("Training filter remaining: 64%")
        show("Reset training filter").performClick()
        ui.onNodeWithText("Reset the training filter counter?").assertIsDisplayed()
        ui.onNodeWithText("Cancel").performClick()
        show("Training filter remaining: 64%")
        show("Fixture reset requests: 0")
        show("Reset training filter").performClick()
        ui.onNodeWithText("Confirm reset").performClick()
        show("Fixture reset requests: 1")
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250))
        ui.waitUntil(5_000) {
            ui.onAllNodesWithText("Training filter remaining: 100%").fetchSemanticsNodes().size == 1
        }
        show("Filter reset confirmed by simulator readback")
        show("Fixture reset requests: 1")
    }
}
