package com.weback.robot.ui.navigation

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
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
@Config(qualifiers = "en-w360dp-h740dp-port-mdpi")
class LocalizedPilotWorkflowTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun click(tag: String) = ui.onNodeWithTag(tag).performScrollTo().performClick()

    private fun openMock() {
        ui.onNodeWithText("Tiếng Việt").performScrollTo().performClick()
        click("btn_open_pilot_readiness")
        click("btn_start_mock_pilot")
    }

    private fun fillCredentials() {
        for ((tag, value) in listOf(
            "pilot_input_region" to "+1",
            "pilot_input_account" to "mock-pilot@offline.invalid",
            "pilot_input_password" to "MockSecret1!"
        )) ui.onNodeWithTag(tag).performScrollTo().performTextInput(value)
    }

    @Test fun mockSignInNamesTheFixtureAndAllCredentialActions() {
        openMock()
        for (text in listOf(
            "Nhập thông tin đăng nhập mô phỏng (dữ liệu giả lập ngoại tuyến, không dùng mạng)",
            "Chỉ dùng dữ liệu mô phỏng trong tiến trình ứng dụng. Không gửi yêu cầu mạng ra bên ngoài.",
            "Chế độ thí điểm này không hỗ trợ đăng ký hoặc khôi phục tài khoản.",
            "Mã vùng (+1 / +86)", "Tài khoản giả lập", "Mật khẩu giả lập",
            "Đăng nhập bằng dữ liệu giả lập", "Hủy"
        )) ui.onNodeWithText(text).performScrollTo().assertIsDisplayed()
        ui.onNodeWithTag("btn_open_live_auth_review").assertDoesNotExist()
        fillCredentials()
        click("btn_pilot_cancel_login")
        ui.onNodeWithText("mock-pilot@offline.invalid").assertDoesNotExist()
    }

    @Test fun inventoryActionsAndReportedFieldsStayWithTheSelectedMockSource() {
        openMock()
        fillCredentials()
        click("btn_pilot_submit_login")
        ui.onNodeWithText("Danh mục thiết bị chỉ đọc").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Làm mới").performScrollTo().performClick()
        ui.onNodeWithTag("btn_observe_offline_laser_01").performScrollTo()
            .assertTextContains("Quan sát").performClick()
        ui.onNodeWithTag("pilot_selected_status").performScrollTo()
            .assertTextContains("Kết nối và trạng thái rô-bốt đã chọn")
            .assertTextContains("Nguồn: dữ liệu đo từ xa mô phỏng ngoại tuyến")
            .assertTextContains("Pin: 100% | Chế độ: DOCK | Lỗi: 0")
            .assertTextContains("Thời gian từ khi nhận mức pin:", substring = true)
        ui.onNodeWithTag("pilot_observation_timer").assertTextContains("Thời gian quan sát còn lại:", substring = true)
        ui.onNodeWithTag("btn_pilot_emergency_disconnect").performScrollTo()
            .assertTextContains("Ngắt kết nối khẩn cấp và xóa dữ liệu").performClick()
        ui.onNodeWithTag("pilot_auth_summary").assertTextContains("Trạng thái: OFFLINE_DEFAULT")
        ui.onNodeWithTag("pilot_disconnect_status").performScrollTo()
            .assertTextContains("Đã khôi phục trình mô phỏng=true", substring = true)
        ui.onNodeWithTag("btn_observe_offline_laser_01").assertDoesNotExist()
    }
}
