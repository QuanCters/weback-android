package com.weback.robot.ui.map

import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.app.local.LocalMapRepositoryState
import com.weback.robot.app.local.diagnostics.DiagnosticSummary
import com.weback.robot.ui.theme.WeBackTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "vi-rVN-w412dp-h800dp-mdpi")
class DiagnosticInspectorResourceLabelsTest {
    @get:Rule val ui = createComposeRule()

    @Test fun vietnameseSummaryActionShowsRejectionAndReturnsToMap() {
        checkRejectedExport("Chép tóm tắt", details = false)
    }

    @Test fun vietnameseDetailsActionShowsRejectionAndReturnsToMap() {
        checkRejectedExport("Xuất chi tiết", details = true)
    }

    private fun checkRejectedExport(action: String, details: Boolean) {
        val summary = DiagnosticSummary.from(LocalMapRepositoryState())
        val history = List(24) { "Event ${it + 1}" }
        val deliveries = mutableListOf<Boolean>()
        var backs = 0
        ui.setContent {
            WeBackTheme(dynamicColor = false) {
                DiagnosticInspectorScreen(summary, history, { backs++ }) { _, expanded, _ ->
                    deliveries.add(expanded)
                    DiagnosticExportRejection.STALE_GENERATION
                }
            }
        }
        ui.onNodeWithText("Chẩn đoán").assertIsDisplayed()
        ui.onNodeWithText("Lý do kết thúc").assertIsDisplayed()
        ui.onNodeWithContentDescription(
            "Chẩn đoán, SYNTHETIC REPLAY, IDLE, lý do kết thúc NONE, 0 khung bản đồ, thế hệ 0"
        ).assertExists()
        val list = ui.onNodeWithTag("diagnostic_history_list")
        for (heading in listOf("Phân loại", "Phiên", "Số khung (trong phiên)", "Lịch sử chuyển trạng thái")) {
            ui.onNodeWithText(heading).assertExists()
        }
        ui.onNodeWithText("aux_count  0 (chỉ số lượng)").assertExists()
        list.performScrollToNode(hasText("Nhãn của người dùng (không bắt buộc)"))
        ui.onNodeWithText("Nhãn của người dùng (không bắt buộc)").assertIsDisplayed()
        assertEquals(emptyList<Boolean>(), deliveries)
        ui.onNodeWithText(action).assertIsDisplayed().assertHasClickAction().performClick()
        ui.onNodeWithTag("diagnostic_stale_generation_notice").assertIsDisplayed()
        ui.onNodeWithText("Chép tóm tắt").assertIsNotEnabled()
        ui.onNodeWithText("Xuất chi tiết").assertIsNotEnabled()
        list.performScrollToNode(hasText(history.last()))
        ui.onNodeWithText(history.last()).assertIsDisplayed()
        ui.onNodeWithText("Về bản đồ").assertIsDisplayed().assertHasClickAction().performClick()
        ui.runOnIdle {
            assertEquals(listOf(details), deliveries)
            assertEquals(1, backs)
        }
    }
}
