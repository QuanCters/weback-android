package com.weback.robot.ui.navigation

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.BuildConfig
import com.weback.robot.MainActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EditorAvailabilityTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun dashboardOffersOnlyTheEditorsAllocatedToItsVariant() {
        ui.onNodeWithTag("simulator_badge").assertIsDisplayed()
        val editorEntries = listOf(ui.onNodeWithText("Add schedule"),
            ui.onNodeWithTag("settings_SUCTION_apply"), ui.onNodeWithTag("settings_WATER_apply"),
            ui.onNodeWithTag("settings_MODE_apply"))
        for (entry in editorEntries) {
            if (BuildConfig.BUILD_TYPE == "debug") entry.performScrollTo().assertIsDisplayed()
            else entry.assertDoesNotExist()
        }
    }
}
