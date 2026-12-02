package com.weback.robot.ui.navigation

import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.MainActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "en")
class LocalizedTrainingNavigationTest {
    @get:Rule val ui = createEmptyComposeRule()

    private fun openVietnameseDashboard() {
        ui.onNodeWithText("Tiếng Việt").performScrollTo().performClick()
        ui.onNodeWithText("Trạng thái rô-bốt").performScrollTo().assertIsDisplayed()
    }

    @Test fun cancellingTranslatedFilterConfirmationPreservesTheFixtureCounter() {
        ActivityScenario.launch(MainActivity::class.java).use {
            openVietnameseDashboard()
            val reset = ui.onNodeWithText("Đặt lại bộ lọc mô phỏng")
            reset.performScrollTo().assertHasClickAction().performClick()
            ui.onNodeWithText("Đặt lại bộ đếm của bộ lọc mô phỏng?").assertIsDisplayed()
            ui.onNodeWithText("Xác nhận đặt lại").assertHasClickAction()
            ui.onNodeWithText("Hủy").performClick()
            ui.onNodeWithText("Bộ lọc mô phỏng còn lại: 64%").performScrollTo().assertIsDisplayed()
            ui.onNodeWithText("Số yêu cầu đặt lại mô phỏng: 0").performScrollTo().assertIsDisplayed()
        }
    }

    @Test fun trainingSetupDisclosesSimulationAndNamesEachRequestedPermission() {
        ActivityScenario.launch(MainActivity::class.java).use {
            openVietnameseDashboard()
            val entry = ui.onNodeWithText("Thiết lập rô-bốt mô phỏng")
            entry.performScrollTo().performClick()
            ui.onNodeWithText("Thiết lập rô-bốt huấn luyện").assertIsDisplayed()
            ui.onNodeWithText("Chỉ mô phỏng trong tiến trình ứng dụng").performScrollTo().assertIsDisplayed()
            ui.onNodeWithText("Mạng của máy khách: network-A").performScrollTo().assertIsDisplayed()
            ui.onNodeWithText("Trạng thái máy khách: Đang chờ").performScrollTo().assertIsDisplayed()
            ui.onNodeWithText("Mô phỏng bằng BLE").performScrollTo().performClick()
            ui.onNodeWithText("Quyền mô phỏng: thiết bị ở gần").performScrollTo().assertIsDisplayed()
            ui.onNodeWithText("Từ chối").performScrollTo().performClick()
            ui.onNodeWithText("Đã từ chối quyền mô phỏng").performScrollTo().assertIsDisplayed()
            ui.onNodeWithText("Mô phỏng bằng SoftAP").performScrollTo().performClick()
            ui.onNodeWithText("Quyền mô phỏng: mạng Wi-Fi ở gần").performScrollTo().assertIsDisplayed()
            ui.onNodeWithText("Cho phép trong mô phỏng").performScrollTo().performClick()
            ui.onNodeWithText("Rô-bốt huấn luyện · SoftAP").performScrollTo().assertIsDisplayed()
            ui.onNodeWithText("Mật khẩu giả lập").assertExists()
            ui.onNodeWithText("Xác nhận thiết lập mô phỏng").assertIsNotEnabled()
            ui.onNodeWithText("Đóng").performClick()
            entry.performScrollTo().assertIsDisplayed()
        }
    }
}
