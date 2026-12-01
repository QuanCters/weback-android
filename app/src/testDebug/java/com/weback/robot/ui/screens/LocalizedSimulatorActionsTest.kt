package com.weback.robot.ui.screens

import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.MainActivity
import com.weback.robot.WeBackApplication
import com.weback.robot.core.DefaultPilotContainer
import com.weback.robot.core.VariantAppContainerFactory
import com.weback.robot.domain.settings.SimulatorSettingsProfile
import com.weback.robot.protocol.SimulatorRobotTransport
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "en")
class LocalizedSimulatorActionsTest {
    @get:Rule val ui = createEmptyComposeRule()

    private fun switchToVietnamese() {
        ui.onNodeWithText("Tiếng Việt").performScrollTo().performClick()
        ui.onNodeWithText("Trạng thái rô-bốt").performScrollTo().assertIsDisplayed()
    }

    @Test fun settingsReadbackAndDraftUseTheChosenLanguage() {
        ActivityScenario.launch(MainActivity::class.java).use {
            switchToVietnamese()
            ui.onNodeWithText("Âm thanh theo báo cáo: Tắt").performScrollTo().assertIsDisplayed()
            ui.onNodeWithText("Lực hút theo báo cáo: Chưa rõ").performScrollTo().assertIsDisplayed()
            ui.onNodeWithTag("settings_SUCTION_19").performScrollTo().performClick()
            ui.onNodeWithText("Đã chọn: Mạnh").performScrollTo().assertIsDisplayed()
            ui.onNodeWithText("Lực hút theo báo cáo: Chưa rõ").assertExists()
            ui.onNodeWithTag("settings_SUCTION_apply").performScrollTo().assertIsEnabled().performClick()
            ui.waitUntil(5000) {
                ui.onAllNodes(androidx.compose.ui.test.hasText("Lực hút theo báo cáo: Mạnh"))
                    .fetchSemanticsNodes().size == 1
            }
            ui.onNodeWithText("Lực hút: Đã áp dụng").performScrollTo().assertIsDisplayed()
            ui.onNodeWithText("English").performScrollTo().performClick()
            ui.onNodeWithText("Suction power reported: Strong").performScrollTo().assertIsDisplayed()
            ui.onNodeWithTag("settings_SUCTION_apply").assertTextEquals("Apply Suction power")
        }
    }

    @Test fun choiceAndApplyActionsExposeLocalizedLabels() {
        ActivityScenario.launch(MainActivity::class.java).use {
            switchToVietnamese()
            for ((tag, label) in listOf(
                "SUCTION_4" to "Êm", "SUCTION_19" to "Mạnh", "SUCTION_apply" to "Áp dụng: Lực hút",
                "WATER_7" to "Thấp", "WATER_23" to "Cao", "WATER_apply" to "Áp dụng: Lưu lượng nước",
                "MODE_11" to "Tự động", "MODE_31" to "Tại chỗ", "MODE_apply" to "Áp dụng: Chế độ dọn dẹp",
                "SOUND_0" to "Tắt", "SOUND_1" to "Bật", "SOUND_apply" to "Áp dụng: Âm thanh"
            )) {
                ui.onNodeWithTag("settings_$tag").performScrollTo().assertIsDisplayed()
                    .assertHasClickAction().assertTextEquals(label)
            }
            ui.onNodeWithTag("settings_SUCTION_apply").assertIsNotEnabled()
            ui.onNodeWithText("Định vị trình mô phỏng").performScrollTo().assertHasClickAction()
        }
    }

    @Test fun mapEntryUsesTheLanguageSelectedInTheDashboard() {
        ActivityScenario.launch(MainActivity::class.java).use {
            switchToVietnamese()
            ui.onNodeWithTag("btn_open_local_map").performScrollTo().performClick()
            ui.onNodeWithTag("btn_open_diagnostic_inspector").assertIsDisplayed()
                .assertTextEquals("Chẩn đoán").assertHasClickAction().performClick()
            ui.onNodeWithText("Về bản đồ").assertIsDisplayed().performClick()
            ui.onNodeWithTag("btn_open_diagnostic_inspector").assertTextEquals("Chẩn đoán")
        }
    }

    @Test fun configuredSpotTextSurvivesCollisionWithAnEnglishChoice() {
        val app = ApplicationProvider.getApplicationContext<WeBackApplication>()
        SimulatorRobotTransport(settingsProfile = SimulatorSettingsProfile(spotLabel = "Automatic")).use { sim ->
            app.replaceContainerForTesting(DefaultPilotContainer(context = app, robotTransportOverride = sim))
            try {
                ActivityScenario.launch(MainActivity::class.java).use {
                    switchToVietnamese()
                    ui.onNodeWithTag("settings_MODE_11").assertTextEquals("Tự động")
                    ui.onNodeWithTag("settings_MODE_31").assertTextEquals("Automatic").performScrollTo().performClick()
                    ui.onNodeWithText("Đã chọn: Automatic").performScrollTo().assertIsDisplayed()
                }
            } finally {
                app.replaceContainerForTesting(VariantAppContainerFactory.create(app))
            }
        }
    }
}
