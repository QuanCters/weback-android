package com.weback.robot.ui.navigation

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WorkspaceAccessibilityTest {
    @get:Rule val ui = createEmptyComposeRule()

    @Test @Config(qualifiers = "w320dp-h640dp-port-mdpi")
    fun compactPortrait() = checkWorkspace(1f)

    @Test @Config(qualifiers = "w320dp-h640dp-port-mdpi")
    fun compactPortraitWithEnlargedText() = checkWorkspace(2f)

    @Test @Config(qualifiers = "w640dp-h320dp-land-mdpi")
    fun compactLandscape() = checkWorkspace(1f)

    @Test @Config(qualifiers = "w640dp-h320dp-land-mdpi")
    fun compactLandscapeWithEnlargedText() = checkWorkspace(2f)

    private fun checkWorkspace(scale: Float) {
        val previous = RuntimeEnvironment.getFontScale()
        RuntimeEnvironment.setFontScale(scale)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { activity ->
                activity.onActivity { assertEquals(scale, it.resources.configuration.fontScale, 0f) }
                checkLabel("Simulator Mode (Offline)", scroll = false)
                checkLabel("Clean", ancestor = "btn_clean")
                ui.onNodeWithTag("btn_clean").assertHasClickAction().assertTextEquals("Clean")
                for (label in listOf("Apply Suction power", "Add schedule", "View sample history")) {
                    checkLabel(label)
                    ui.onNodeWithText(label).assertHasClickAction()
                }
                ui.onNodeWithText("View sample history").performClick()
                checkLabel("Source: in-memory fixture · Sample robot")
                checkLabel("Close sample history")
                ui.onNodeWithText("Close sample history").performClick()

                ui.onNodeWithTag("btn_open_pilot_readiness").performScrollTo().performClick()
                checkLabel("Start Offline Mock Pilot (Synthetic Fixture)")
                ui.onNodeWithTag("btn_start_mock_pilot").assertHasClickAction()
                checkLabel("Close")
                ui.onNodeWithTag("btn_pilot_close_sheet").performClick()
                ui.onNodeWithTag("pilot_mode_badge").assertDoesNotExist()

                ui.onNodeWithTag("btn_open_local_map").performScrollTo().performClick()
                ui.onNodeWithTag("btn_open_diagnostic_inspector").assertIsDisplayed().performClick()
                for (label in listOf("Back to Map", "Copy summary", "Export details")) {
                    checkLabel(label, scroll = false)
                    ui.onNodeWithText(label).assertHasClickAction()
                }
                ui.onNodeWithText("Back to Map").performClick()
                ui.onNodeWithTag("diagnostic_inspector_screen").assertDoesNotExist()
                ui.onNodeWithTag("btn_back_to_simulator").assertIsDisplayed()
            }
        } finally {
            RuntimeEnvironment.setFontScale(previous)
        }
    }

    private fun checkLabel(label: String, scroll: Boolean = true, ancestor: String? = null) {
        val match = hasText(label)
        val text = ui.onNode(if (ancestor == null) match else match and hasAnyAncestor(hasTestTag(ancestor)),
            useUnmergedTree = true)
        if (scroll) text.performScrollTo()
        text.assertIsDisplayed().assertTextEquals(label)
        val layouts = mutableListOf<TextLayoutResult>()
        text.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        val visible = text.fetchSemanticsNode().boundsInRoot
        val lines = (0 until layout.lineCount).map { line ->
            listOf(layout.getLineLeft(line), layout.getLineRight(line),
                layout.getLineTop(line), layout.getLineBottom(line), layout.isLineEllipsized(line))
        }
        val glyphs = label.indices.map { layout.getBoundingBox(it) }
        val extent = "glyph x=${glyphs.minOf { it.left }}..${glyphs.maxOf { it.right }}"
        assertFalse("$label overflows ${layout.size}, paragraph ${layout.multiParagraph.width} × " +
            "${layout.multiParagraph.height}, constraints ${layout.layoutInput.constraints}, " +
            "lines $lines, $extent, visible=$visible", layout.hasVisualOverflow)
        assertTrue("$label clipped to $visible from ${layout.size}",
            visible.width + 1 >= layout.size.width && visible.height + 1 >= layout.size.height)
    }
}
