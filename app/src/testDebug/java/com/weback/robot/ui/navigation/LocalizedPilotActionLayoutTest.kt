package com.weback.robot.ui.navigation

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ActivityScenario
import com.weback.robot.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LocalizedPilotActionLayoutTest(private val scale: Float) {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "scale={0}")
        fun scales() = listOf(arrayOf(1f), arrayOf(1.5f), arrayOf(2f))
    }

    @get:Rule val ui = createEmptyComposeRule()

    @Test @Config(qualifiers = "en-w320dp-h640dp-port-mdpi") fun portrait320() = exercise()
    @Test @Config(qualifiers = "en-w360dp-h780dp-port-mdpi") fun portrait360() = exercise()
    @Test @Config(qualifiers = "en-w412dp-h915dp-port-mdpi") fun portrait412() = exercise()
    @Test @Config(qualifiers = "en-w640dp-h320dp-land-mdpi") fun landscape320() = exercise()
    @Test @Config(qualifiers = "en-w780dp-h360dp-land-mdpi") fun landscape360() = exercise()
    @Test @Config(qualifiers = "en-w915dp-h412dp-land-mdpi") fun landscape412() = exercise()

    private fun exercise() {
        val original = RuntimeEnvironment.getFontScale()
        RuntimeEnvironment.setFontScale(scale)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { assertEquals(scale, it.resources.configuration.fontScale, 0f) }
                ui.onNodeWithText("Tiếng Việt").performScrollTo().performClick()
                ui.onNodeWithTag("btn_open_pilot_readiness").performScrollTo().performClick()
                val start = "btn_start_mock_pilot"
                measure(start, "Bắt đầu thí điểm mô phỏng ngoại tuyến (dữ liệu giả lập)")
                ui.onNodeWithTag(start).performClick()

                val submit = "btn_pilot_submit_login"
                val cancel = "btn_pilot_cancel_login"
                measure(submit, "Đăng nhập bằng dữ liệu giả lập")
                measure(cancel, "Hủy")
                // Read both input rectangles in the same scroll position.
                val submitTarget = ui.onNodeWithTag(submit).fetchSemanticsNode().touchBoundsInRoot
                val cancelTarget = ui.onNodeWithTag(cancel).fetchSemanticsNode().touchBoundsInRoot
                assertFalse("Submit and Cancel overlap: $submitTarget / $cancelTarget", submitTarget.overlaps(cancelTarget))
                ui.onNodeWithTag(cancel).performClick()
                measure("btn_pilot_emergency_disconnect", "Ngắt kết nối khẩn cấp và xóa dữ liệu")
                measure("btn_pilot_close_sheet", "Đóng")
                ui.onNodeWithTag("btn_pilot_close_sheet").performClick()
                ui.onNodeWithTag("pilot_mode_badge").assertDoesNotExist()
            }
        } finally {
            RuntimeEnvironment.setFontScale(original)
        }
    }

    private fun measure(tag: String, label: String) {
        val button = ui.onNodeWithTag(tag).performScrollTo().assertIsDisplayed().assertHasClickAction()
        val target = button.fetchSemanticsNode().touchBoundsInRoot
        assertTrue("$tag has a clipped input target: $target", target.width >= 48f && target.height >= 48f)
        val text = ui.onNodeWithText(label, useUnmergedTree = true).assertIsDisplayed()
        val results = mutableListOf<TextLayoutResult>()
        text.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        val layout = results.single()
        assertEquals(label, layout.layoutInput.text.text)
        val node = text.fetchSemanticsNode()
        val visible = node.boundsInRoot.intersect(target)
        val origin = node.positionInRoot
        for (line in 0 until layout.lineCount) {
            assertFalse(label, layout.isLineEllipsized(line))
            val rect = Rect(layout.getLineLeft(line), layout.getLineTop(line),
                layout.getLineRight(line), layout.getLineBottom(line)).translate(origin)
            assertTrue("$tag line $line at $rect leaves $visible",
                rect.left >= visible.left - 0.5f && rect.right <= visible.right + 0.5f &&
                    rect.top >= visible.top - 0.5f && rect.bottom <= visible.bottom + 0.5f)
        }
        assertEquals(label, label.length, layout.getLineEnd(layout.lineCount - 1, visibleEnd = true))
    }
}
