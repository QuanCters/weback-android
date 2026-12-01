package com.weback.robot.ui.map

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import com.weback.robot.app.local.LocalMapRepositoryState
import com.weback.robot.app.local.diagnostics.DiagnosticSummary
import com.weback.robot.ui.theme.WeBackTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DiagnosticInspectorLayoutMatrixTest(private val fontScale: Float) {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "scale={0}")
        fun scales() = listOf(arrayOf(1f), arrayOf(1.5f), arrayOf(2f))
    }

    @get:Rule val ui = createComposeRule()

    @Test @Config(qualifiers = "w320dp-h640dp-port-mdpi")
    fun portrait320() = checkInspector()

    @Test @Config(qualifiers = "w360dp-h780dp-port-mdpi")
    fun portrait360() = checkInspector()

    @Test @Config(qualifiers = "w412dp-h915dp-port-mdpi")
    fun portrait412() = checkInspector()

    @Test @Config(qualifiers = "w640dp-h320dp-land-mdpi")
    fun landscape320() = checkInspector()

    @Test @Config(qualifiers = "w780dp-h360dp-land-mdpi")
    fun landscape360() = checkInspector()

    @Test @Config(qualifiers = "w915dp-h412dp-land-mdpi")
    fun landscape412() = checkInspector()

    private fun checkInspector() {
        val taps = mutableListOf<String>()
        val history = List(24) { "fixture event $it" }
        val summary = DiagnosticSummary.from(LocalMapRepositoryState())
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                WeBackTheme(dynamicColor = false) {
                    DiagnosticInspectorScreen(summary, history, { taps += "back" }) { _, details, _ ->
                        taps += if (details) "details" else "summary"
                        null
                    }
                }
            }
        }
        val labels = listOf("Back to Map", "Copy summary", "Export details")
        val bounds = labels.map { label ->
            val button = ui.onNodeWithText(label).assertIsDisplayed().assertHasClickAction()
                .assert(!hasAnyAncestor(hasScrollAction())).fetchSemanticsNode()
            val text = ui.onNodeWithText(label, useUnmergedTree = true)
            val layouts = mutableListOf<TextLayoutResult>()
            text.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val layout = layouts.single()
            val node = text.fetchSemanticsNode()
            val origin = node.positionInRoot
            val box = button.boundsInRoot
            assertTrue("$label paragraph height exceeds its box: ${layout.multiParagraph.height} > ${layout.size.height}",
                layout.multiParagraph.height <= layout.size.height + 0.5f)
            assertTrue("$label clipped within action $box",
                origin.x >= box.left - 0.5f && origin.x + layout.size.width <= box.right + 0.5f &&
                    origin.y >= box.top - 0.5f && origin.y + layout.size.height <= box.bottom + 0.5f)
            val touch = button.touchBoundsInRoot
            assertTrue("$label input bounds $touch, painted bounds $box", touch.width >= 48f && touch.height >= 48f)
            for (line in 0 until layout.lineCount) assertTrue(!layout.isLineEllipsized(line))
            touch
        }
        for (i in bounds.indices) for (j in 0 until i) {
            assertTrue("overlapping controls: ${labels[i]} and ${labels[j]}", !bounds[i].overlaps(bounds[j]))
        }
        val list = ui.onNodeWithTag("diagnostic_history_list").assertIsDisplayed()
        list.performScrollToNode(hasText(history.last()))
        ui.onNodeWithText(history.last()).assertIsDisplayed()
        ui.onNodeWithTag("btn_diagnostic_copy_summary").performClick()
        ui.onNodeWithTag("btn_diagnostic_export_details").performClick()
        ui.onNodeWithText(labels.first()).performClick()
        assertEquals(listOf("summary", "details", "back"), taps)
    }
}
