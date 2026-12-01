package com.weback.robot.ui.navigation

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "en-w320dp-h640dp-port-mdpi")
class LocalizedPilotNavigationTest {
    @get:Rule val ui = createEmptyComposeRule()

    @Test fun dashboardEntryChangesLanguageAndOpensTheOfflineSheet() {
        ActivityScenario.launch(MainActivity::class.java).use {
            val entry = ui.onNodeWithTag("btn_open_pilot_readiness")
            entry.assertTextEquals("Pilot Readiness (Offline / Mock)")
            ui.onNodeWithText("Tiếng Việt").performScrollTo().performClick()
            entry.performScrollTo().assertIsDisplayed().assertHasClickAction()
                .assertTextEquals("Chuẩn bị thí điểm (ngoại tuyến / mô phỏng)").performClick()
            ui.onNodeWithText("Chuẩn bị thí điểm chỉ đọc").performScrollTo().assertIsDisplayed()
            ui.onNodeWithTag("btn_open_live_auth_review").assertDoesNotExist()
        }
    }

    @Test fun sheetKeepsTheOfflineSourceAndLocalizesItsNavigationActions() {
        ActivityScenario.launch(MainActivity::class.java).use {
            ui.onNodeWithText("Tiếng Việt").performScrollTo().performClick()
            ui.onNodeWithTag("btn_open_pilot_readiness").performScrollTo().performClick()
            val expected = mapOf(
                "pilot_mode_badge" to listOf(
                    "Thí điểm mô phỏng ngoại tuyến — chỉ dùng dữ liệu giả lập (không kết nối mạng)",
                    "Vẫn sử dụng trình mô phỏng ngoại tuyến. Chế độ thí điểm chặn các lệnh điều khiển rô-bốt thật."
                ),
                "btn_start_mock_pilot" to listOf("Bắt đầu thí điểm mô phỏng ngoại tuyến (dữ liệu giả lập)"),
                "btn_start_short_mock_pilot" to listOf("Kiểm tra hết hạn sau 1 phút (mô phỏng ngoại tuyến, không kết nối mạng)"),
                "btn_pilot_close_sheet" to listOf("Đóng")
            )
            val observed = expected.keys.associateWith { tag ->
                val node = ui.onNodeWithTag(tag)
                if (tag == "pilot_mode_badge") node.assertIsDisplayed()
                else node.performScrollTo().assertIsDisplayed().assertHasClickAction()
                node.fetchSemanticsNode().config[SemanticsProperties.Text].map { it.text }
            }
            assertEquals(expected, observed)
            ui.onNodeWithTag("btn_pilot_close_sheet").performScrollTo().performClick()
            ui.onNodeWithTag("pilot_mode_badge").assertDoesNotExist()
            ui.onNodeWithText("Trạng thái rô-bốt").performScrollTo().assertIsDisplayed()
        }
    }
}
