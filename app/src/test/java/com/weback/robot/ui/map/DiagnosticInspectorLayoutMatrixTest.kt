package com.weback.robot.ui.map

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import com.weback.robot.app.local.LocalMapConnectionState
import com.weback.robot.app.local.LocalMapTerminalReason
import com.weback.robot.protocol.local.LocalStreamFailureCode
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

    @Test @Config(qualifiers = "w320dp-h640dp-port-mdpi")
    fun compactDisconnected() = checkInspector(LocalMapRepositoryState(
        connectionState = LocalMapConnectionState.DISCONNECTED,
        terminalReason = LocalMapTerminalReason.REMOTE_EOF
    ))

    @Test @Config(qualifiers = "w640dp-h320dp-land-mdpi")
    fun compactError() = checkInspector(LocalMapRepositoryState(
        connectionState = LocalMapConnectionState.ERROR,
        terminalReason = LocalMapTerminalReason.STREAM_IO_ERROR,
        streamErrorCode = LocalStreamFailureCode.IO_FAILURE
    ))

    @Test @Config(qualifiers = "w640dp-h320dp-land-mdpi")
    fun rotationReasonAndRejectedCopyKeepHistoryReachable() {
        val summary = DiagnosticSummary.from(LocalMapRepositoryState(
            sourceKind = com.weback.robot.protocol.local.LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY,
            connectionState = LocalMapConnectionState.DISCONNECTED,
            terminalReason = LocalMapTerminalReason.CONFIG_CHANGE_RECONNECT_REQUIRED
        ))
        val history = List(24) { "fixture event $it" }
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                WeBackTheme(dynamicColor = false) {
                    DiagnosticInspectorScreen(summary, history, {}) { _, _, _ ->
                        DiagnosticExportRejection.STALE_GENERATION
                    }
                }
            }
        }
        fun inspect() {
            for ((tag, expected) in mapOf(
                "diagnostic_source_badge" to "LOCAL READ-ONLY",
                "diagnostic_state_label" to "DISCONNECTED",
                "diagnostic_terminal_reason" to "CONFIG_CHANGE_RECONNECT_REQUIRED"
            )) {
                val field = ui.onNodeWithTag(tag).assertIsDisplayed().assert(!hasAnyAncestor(hasScrollAction()))
                val layouts = mutableListOf<TextLayoutResult>()
                field.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
                val text = layouts.single()
                assertEquals(tag, expected, text.layoutInput.text.text)
                val node = field.fetchSemanticsNode()
                val origin = node.positionInRoot
                val visible = node.boundsInRoot
                fun contains(left: Float, top: Float, right: Float, bottom: Float) =
                    origin.x + left >= visible.left - 0.5f && origin.y + top >= visible.top - 0.5f &&
                        origin.x + right <= visible.right + 0.5f && origin.y + bottom <= visible.bottom + 0.5f
                assertTrue("$tag paragraph exceeds its text box", text.multiParagraph.height <= text.size.height + 0.5f)
                for (line in 0 until text.lineCount) {
                    assertTrue("$tag ellipsized on line $line", !text.isLineEllipsized(line))
                    assertTrue("$tag line $line outside $visible", contains(text.getLineLeft(line),
                        text.getLineTop(line), text.getLineRight(line), text.getLineBottom(line)))
                }
                for (offset in text.layoutInput.text.indices) {
                    val glyph = text.getBoundingBox(offset)
                    assertTrue("$tag character $offset outside $visible",
                        contains(glyph.left, glyph.top, glyph.right, glyph.bottom))
                }
                assertEquals(text.layoutInput.text.length, text.getLineEnd(text.lineCount - 1))
            }
            ui.onNodeWithTag("diagnostic_history_list").assertIsDisplayed().performScrollToNode(hasText(history.last()))
            ui.onNodeWithText(history.last()).assertIsDisplayed()
            for (label in listOf("Back to Map", "Copy summary", "Export details")) {
                ui.onNodeWithText(label).assertIsDisplayed().assert(!hasAnyAncestor(hasScrollAction()))
            }
        }
        inspect()
        ui.onNodeWithTag("btn_diagnostic_copy_summary").performClick()
        ui.onNodeWithTag("btn_diagnostic_export_details").assertIsNotEnabled()
        ui.onNodeWithTag("diagnostic_stale_generation_notice").assertExists()
        inspect()
    }

    private fun checkInspector(state: LocalMapRepositoryState = LocalMapRepositoryState()) {
        val taps = mutableListOf<String>()
        val history = List(24) { "fixture event $it" }
        val summary = DiagnosticSummary.from(state)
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
        val disclosure = ui.onNodeWithTag("diagnostic_disclosure")
        val pinned = hasAnyAncestor(hasTestTag("diagnostic_header"))
        val inHeader = pinned.matches(disclosure.fetchSemanticsNode())
        val screen = ui.onRoot().fetchSemanticsNode().size
        if (screen.width == 320 && fontScale == 2f) assertTrue("disclosure must reflow", !inHeader)
        if (screen.width == 412 && fontScale == 1f) assertTrue("roomy header fits both notices", inHeader)
        val clipboard = ui.onNodeWithText("A copy on the system clipboard can outlive the app and may be readable by other apps.")
        for (notice in listOf(clipboard, disclosure)) {
            if (inHeader) notice.assert(pinned) else notice.assert(hasAnyAncestor(hasScrollAction())).performScrollTo()
            notice.assertIsDisplayed()
            val results = mutableListOf<TextLayoutResult>()
            notice.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
            val text = results.single()
            assertTrue("notice text clipped", text.multiParagraph.height <= text.size.height + 0.5f)
            assertEquals(text.layoutInput.text.length, text.getLineEnd(text.lineCount - 1))
        }
        list.performScrollToNode(hasText(history.last()))
        ui.onNodeWithText(history.last()).assertIsDisplayed()
        for ((index, label) in labels.withIndex()) {
            assertEquals("action moved during scroll: $label", bounds[index],
                ui.onNodeWithText(label).assertIsDisplayed().fetchSemanticsNode().touchBoundsInRoot)
        }
        ui.onNodeWithTag("btn_diagnostic_copy_summary").performClick()
        ui.onNodeWithTag("btn_diagnostic_export_details").performClick()
        ui.onNodeWithText(labels.first()).performClick()
        assertEquals(listOf("summary", "details", "back"), taps)
    }

    @Test @Config(qualifiers = "w640dp-h320dp-land-mdpi")
    fun staleExportShowsRejectionAndStillAllowsHistoryScroll() {
        val history = List(24) { "fixture event $it" }
        val summary = DiagnosticSummary.from(LocalMapRepositoryState(
            connectionState = LocalMapConnectionState.ERROR,
            terminalReason = LocalMapTerminalReason.STREAM_IO_ERROR,
            streamErrorCode = LocalStreamFailureCode.IO_FAILURE
        ))
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                WeBackTheme(dynamicColor = false) {
                    DiagnosticInspectorScreen(summary, history, {}) { _, _, _ ->
                        DiagnosticExportRejection.STALE_GENERATION
                    }
                }
            }
        }
        val list = ui.onNodeWithTag("diagnostic_history_list")
        list.performScrollToNode(hasText(history.last()))
        ui.onNodeWithTag("btn_diagnostic_export_details").performClick()
        ui.onNodeWithTag("diagnostic_stale_generation_notice").assertIsDisplayed()
        ui.onNodeWithTag("btn_diagnostic_copy_summary").assertIsNotEnabled()
        list.assertIsDisplayed().performScrollToNode(hasText(history.last()))
        ui.onNodeWithText(history.last()).assertIsDisplayed()
        ui.onNodeWithText("Back to Map").assertIsDisplayed().assertHasClickAction()
    }
}
