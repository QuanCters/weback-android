package com.weback.robot.ui.navigation

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.MainActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "en-w320dp-h640dp-port-mdpi")
class LocalizedPilotDetailsTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun selectedFixtureShowsLocalizedReadOnlyDetailsAndReturnsToItsEntry() {
        fun click(tag: String) = ui.onNodeWithTag(tag).performScrollTo().performClick()

        ui.onNodeWithText("Tiếng Việt").performScrollTo().performClick()
        click("btn_open_pilot_readiness")
        click("btn_start_mock_pilot")
        for ((field, value) in listOf(
            "pilot_input_region" to "+1",
            "pilot_input_account" to "mock-pilot@offline.invalid",
            "pilot_input_password" to "MockSecret1!"
        )) {
            ui.onNodeWithTag(field).performScrollTo().performTextInput(value)
        }
        click("btn_pilot_submit_login")
        click("btn_pilot_refresh_inventory")
        click("btn_observe_offline_laser_01")

        val title = "Thông tin thiết bị"
        ui.onNodeWithText(title).performScrollTo().assertHasClickAction().performClick()
        val insideDialog = hasAnyAncestor(isDialog())
        ui.onNode(insideDialog and hasText(title)).assertIsDisplayed()
        for (fact in listOf(
            "Nguồn: dữ liệu thí điểm mô phỏng ngoại tuyến",
            "Mẫu thiết bị: Chưa rõ",
            "Phần mềm điều khiển đã cài: Chưa rõ",
            "Bo mạch phần cứng: Chưa rõ",
            "Không có cài đặt thiết bị",
            "Bộ lọc còn lại: 64% (dữ liệu mô phỏng ngoại tuyến)",
            "Chổi: Không có dữ liệu",
            "Giẻ lau: Không có dữ liệu"
        )) {
            ui.onNode(insideDialog and hasText(fact)).performScrollTo().assertIsDisplayed()
        }
        ui.onAllNodes(insideDialog and hasClickAction()).assertCountEquals(1)
        ui.onNode(insideDialog and hasText("Xong")).assertHasClickAction().performClick()
        ui.onNode(isDialog()).assertDoesNotExist()
        ui.onNodeWithText(title).performScrollTo().assertIsDisplayed()
    }
}
