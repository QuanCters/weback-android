package com.weback.robot.ui.screens

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.MainActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "en")
class LocalizedDashboardVersionTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun switchingLanguageRefreshesTheDisplayedMilestone() {
        val english = "v0.1.0-alpha (FCT-002 Simulated Robot Control)"
        val vietnamese = "v0.1.0-alpha (FCT-002 Điều khiển rô-bốt mô phỏng)"
        fun expectCaption(text: String) {
            ui.onNodeWithTag("app_version_text").performScrollTo().assertIsDisplayed().assertTextEquals(text)
        }

        expectCaption(english)
        ui.onNodeWithText("Tiếng Việt").performScrollTo().performClick()
        expectCaption(vietnamese)
        ui.activityRule.scenario.recreate()
        expectCaption(vietnamese)
        ui.onNodeWithText("English").performScrollTo().performClick()
        expectCaption(english)
    }
}
