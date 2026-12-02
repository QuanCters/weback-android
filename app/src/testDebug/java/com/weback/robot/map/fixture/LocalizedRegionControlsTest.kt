package com.weback.robot.map.fixture

import android.os.Looper
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.MainActivity
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "en")
class LocalizedRegionControlsTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun openEditor() {
        ui.onNodeWithText("Tiếng Việt").performScrollTo().performClick()
        ui.onNodeWithText("Các vùng mô phỏng").performScrollTo().performClick()
    }

    private fun gridAction(label: String) {
        val actions = ui.onNodeWithTag("fixture_region_grid").fetchSemanticsNode().config[SemanticsActions.CustomActions]
        val action = actions.single { it.label == label }
        ui.runOnIdle { assertTrue(action.action()) }
    }

    @Test fun spokenGridActionsPreviewCoordinatesAndOnlyConfirmationSubmits() {
        openEditor()
        val grid = ui.onNodeWithTag("fixture_region_grid")
        grid.assertContentDescriptionEquals("Lưới mô phỏng 8 × 8, con trỏ (0, 0)")
        assertEquals(
            listOf("Sang trái", "Sang phải", "Lên trên", "Xuống dưới", "Chọn ô"),
            grid.fetchSemanticsNode().config[SemanticsActions.CustomActions].map { it.label }
        )
        gridAction("Sang phải")
        gridAction("Xuống dưới")
        gridAction("Chọn ô")
        ui.onNodeWithText("Điểm: (1, 1) px").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Hình chữ nhật").performScrollTo().performClick()
        gridAction("Chọn ô")
        ui.onNodeWithText("Chọn góc đối diện").assertExists()
        gridAction("Sang phải")
        gridAction("Xuống dưới")
        gridAction("Chọn ô")
        ui.onNodeWithText("Hình chữ nhật: (1, 1) đến (2, 2) px").assertExists()
        ui.onNodeWithText("Số lần ghi mô phỏng: 0").assertExists()
        ui.onNodeWithText("Xác nhận vùng").assertIsEnabled().performClick()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250))
        ui.onNodeWithText("Số lần ghi mô phỏng: 1").assertExists()
        ui.onNodeWithText("Kết quả mô phỏng: (1.0, 6.0) đến (2.0, 5.0) cm").performScrollTo().assertIsDisplayed()
    }

    @Test fun switchedMapNamesItsTargetAndBlocksUncalibratedConfirmation() {
        openEditor()
        ui.onNodeWithText("Mục tiêu: Training map A").assertIsDisplayed()
        ui.onNodeWithText("Dùng bản đồ huấn luyện chưa hiệu chuẩn").performScrollTo().performClick()
        ui.onNodeWithText("Mục tiêu: Training map B").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Chưa có hiệu chuẩn").performScrollTo().assertIsDisplayed()
        gridAction("Chọn ô")
        ui.onNodeWithText("Vùng không hợp lệ").assertExists()
        ui.onNodeWithText("Xác nhận vùng").assertIsNotEnabled()
        ui.onNodeWithText("Số lần ghi mô phỏng: 0").assertExists()
        ui.onNodeWithText("Đóng").performClick()
        ui.onNodeWithTag("fixture_region_grid").assertDoesNotExist()
    }
}
