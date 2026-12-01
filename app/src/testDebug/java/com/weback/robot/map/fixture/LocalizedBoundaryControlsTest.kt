package com.weback.robot.map.fixture

import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.MainActivity
import java.time.Duration
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "en")
class LocalizedBoundaryControlsTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun tap(label: String) = ui.onNodeWithText(label).performScrollTo().performClick()

    @Test fun boundaryReviewAndReadbackNameTheChangeShapeAndTarget() {
        tap("Tiếng Việt")
        tap("Ranh giới mô phỏng")
        val wall = ui.onNodeWithText("Đã xác nhận 1 · Tường ảo từ (0,0) đến (2,0)")
        wall.performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Kết quả đọc lại từ trình mô phỏng: Đang chỉnh sửa").assertExists()
        tap("Phác thảo vùng cấm")
        ui.onNodeWithText("Số yêu cầu về ranh giới mô phỏng: 0").assertExists()
        ui.onNodeWithText("Xác nhận thêm trên Training map A").assertIsEnabled().performClick()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250))
        val zone = ui.onNodeWithText("Đã xác nhận 2 · Vùng cấm từ (1,2) đến (4,4)")
        zone.performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Kết quả đọc lại từ trình mô phỏng: Đã xác nhận").assertExists()
        tap("Chỉnh sửa ranh giới 2")
        ui.onNodeWithText("Xác nhận cập nhật trên Training map A").assertExists()
        tap("Xem trước việc xóa ranh giới 2")
        ui.onNodeWithText("Xác nhận xóa trên Training map A").assertExists()
        tap("Hủy xác nhận")
        ui.onNodeWithText("Xác nhận xóa trên Training map A").assertDoesNotExist()
        wall.assertExists()
        zone.assertExists()
        ui.onNodeWithText("Số yêu cầu về ranh giới mô phỏng: 1").assertExists()
    }
}
