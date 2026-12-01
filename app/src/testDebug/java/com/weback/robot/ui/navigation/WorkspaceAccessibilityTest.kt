package com.weback.robot.ui.navigation

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.ui.semantics.SemanticsNode
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.Color
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import org.junit.Assert.assertThrows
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
        assertVisibleText(text, label)
    }

    @OptIn(androidx.compose.ui.InternalComposeUiApi::class)
    private fun assertVisibleText(text: SemanticsNodeInteraction, label: String) {
        text.assertIsDisplayed().assertTextEquals(label)
        val layouts = mutableListOf<TextLayoutResult>()
        text.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        val node = text.fetchSemanticsNode()
        val origin = node.positionInRoot
        val visible = node.boundsInRoot
        assertTrue("$label box ${layout.size} at $origin clipped to $visible",
            origin.x + 0.5f >= visible.left && origin.y + 0.5f >= visible.top &&
                origin.x + layout.size.width <= visible.right + 0.5f &&
                origin.y + layout.size.height <= visible.bottom + 0.5f)
        val ranges = (0 until layout.lineCount).map { line ->
            assertTrue("$label line $line ellipsized", !layout.isLineEllipsized(line))
            layout.getLineStart(line) until layout.getLineEnd(line, visibleEnd = true)
        }
        assertTrue("$label has undisplayed characters",
            label.indices.all { label[it].isWhitespace() || ranges.any { range -> it in range } })

        // Render the literal without a line limit. Compare its ink to the actual
        // activity or dialog surface, including any draw-time clipping by ancestors.
        val input = layout.layoutInput
        val reference = TextMeasurer(input.fontFamilyResolver, input.density, input.layoutDirection)
            .measure(label, style = input.style, softWrap = input.softWrap,
                constraints = Constraints(maxWidth = input.constraints.maxWidth))
        assertEquals("$label line count", reference.lineCount, layout.lineCount)
        val w = maxOf(reference.size.width, layout.size.width)
        val h = maxOf(reference.size.height, layout.size.height)
        val expected = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        reference.multiParagraph.paint(androidx.compose.ui.graphics.Canvas(expected.asImageBitmap()), Color.White)
        val actual = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val backdrop = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        ui.runOnIdle {
            val host = (node.root as ViewRootForTest).view
            val scene = Canvas(actual).apply { translate(-origin.x, -origin.y) }
            host.draw(scene)
            val withoutLabel = Canvas(backdrop).apply { translate(-origin.x, -origin.y) }
            drawWithoutLabelInk(node, host, withoutLabel)
        }
        val surface = HashMap<Int, Int>()
        var ink = 0
        for (y in 0 until h) for (x in 0 until w) {
            val alpha = android.graphics.Color.alpha(expected.getPixel(x, y))
            if (alpha > 0) {
                assertTrue("$label reference ink outside the text box at ($x,$y)",
                    x < layout.size.width && y < layout.size.height)
            } else if (x < layout.size.width && y < layout.size.height) {
                val pixel = actual.getPixel(x, y)
                surface[pixel] = (surface[pixel] ?: 0) + 1
            }
        }
        val background = surface.maxByOrNull { it.value }?.key
        val foreground = input.style.color
        assertTrue("$label needs a resolved foreground", foreground != Color.Unspecified)
        // Capture the same coordinate with the label's native text draw omitted.
        // Paints before and after the label, including an overlay, still execute.
        val nativeReference = backdrop.copy(Bitmap.Config.ARGB_8888, true)
        reference.multiParagraph.paint(androidx.compose.ui.graphics.Canvas(nativeReference.asImageBitmap()), foreground)
        for (y in 0 until h) for (x in 0 until w) {
            if (android.graphics.Color.alpha(expected.getPixel(x, y)) >= 192) {
                ink++
                val observed = actual.getPixel(x, y)
                assertTrue("$label missing ink at ($x,$y)", observed != background)
                val backing = backdrop.getPixel(x, y)
                assertTrue("$label indistinguishable from local background at ($x,$y)", observed != backing)
                val predicted = nativeReference.getPixel(x, y)
                // Allow small integer rounding differences in native antialiasing.
                for (shift in listOf(0, 8, 16, 24)) {
                    val difference = abs(((observed ushr shift) and 255) - ((predicted ushr shift) and 255))
                    assertTrue("$label ink at ($x,$y): actual=${observed.toUInt().toString(16)}, " +
                        "expected=${predicted.toUInt().toString(16)}, background=${backing.toUInt().toString(16)}",
                        difference <= 8)
                }
            }
        }
        assertTrue("$label has no reference ink", ink > 0)
    }

    // The semantics layout can be a newly measured copy. Use the selected node's
    // own text painter so siblings, including matching glyphs, draw normally.
    @Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")
    private fun drawWithoutLabelInk(node: SemanticsNode, host: View, canvas: Canvas) {
        val target = node.layoutNode
        val original = target.modifier
        var painters = 0
        var omitted = 0
        val backdrop = original.foldIn<Modifier>(Modifier) { outer, element ->
            when (element) {
                is androidx.compose.foundation.text.modifiers.TextStringSimpleElement,
                is androidx.compose.foundation.text.modifiers.TextAnnotatedStringElement -> {
                    painters++
                    outer.drawWithContent { omitted++ }.then(element)
                }
                else -> outer.then(element)
            }
        }
        assertEquals("Expected a single text painter on the selected node", 1, painters)
        try {
            target.modifier = backdrop
            host.draw(canvas)
            assertTrue("Selected text painter was never reached", omitted > 0)
        } finally {
            target.modifier = original
        }
    }

    @Test fun visibilityOracleRejectsTruncationPaintClipsAndViewportEdges() {
        ActivityScenario.launch(ComponentActivity::class.java).use { activity ->
            activity.onActivity { host -> host.setContent {
                Column(Modifier.background(Color.White)) {
                    Text("Short", Modifier.testTag("short"), color = Color.Black)
                    Text("Two\nlines", Modifier.testTag("wrapped"), color = Color.Black)
                    for (overflow in listOf(TextOverflow.Clip, TextOverflow.Ellipsis)) {
                        Text("Two\nlines", Modifier.testTag(overflow.toString()), color = Color.Black,
                            maxLines = 1, overflow = overflow)
                    }
                    Text("gyp", Modifier.testTag("paint").drawWithContent {
                        drawContent()
                        drawRect(Color.White, Offset(0f, size.height * 0.5f), Size(size.width, size.height * 0.5f))
                    }, color = Color.Black, fontSize = 22.sp)
                    for ((tag, offset) in listOf("left" to (-10 to 0), "right" to (36 to 0),
                        "top" to (0 to -12), "bottom" to (0 to 20))) {
                        Box(Modifier.size(48.dp, 32.dp).clipToBounds()) {
                            Text("Edge", Modifier.offset(offset.first.dp, offset.second.dp).testTag(tag), color = Color.Black)
                        }
                    }
                }
            } }
            fun check(tag: String, label: String) = assertVisibleText(ui.onNodeWithTag(tag, useUnmergedTree = true), label)
            check("short", "Short")
            check("wrapped", "Two\nlines")
            for (overflow in listOf(TextOverflow.Clip, TextOverflow.Ellipsis)) {
                assertThrows(AssertionError::class.java) { check(overflow.toString(), "Two\nlines") }
            }
            assertThrows(AssertionError::class.java) { check("paint", "gyp") }
            for (tag in listOf("left", "right", "top", "bottom")) {
                assertThrows(AssertionError::class.java) { check(tag, "Edge") }
            }
        }
    }

    @Test fun visibilityOracleRejectsAnUndersizedNativeTextBox() {
        ActivityScenario.launch(ComponentActivity::class.java).use { activity ->
            activity.onActivity { host -> host.setContent {
                Text("gyp", Modifier.background(Color.White).height(20.dp).clipToBounds().testTag("descender"),
                    color = Color.Black, fontSize = 22.sp, maxLines = 1)
            } }
            assertThrows(AssertionError::class.java) {
                assertVisibleText(ui.onNodeWithTag("descender", useUnmergedTree = true), "gyp")
            }
        }
    }

    @Test fun visibilityOracleAcceptsNaturalWrapAtBothFontScales() {
        val previous = RuntimeEnvironment.getFontScale()
        try {
            for (scale in listOf(1f, 2f)) {
                RuntimeEnvironment.setFontScale(scale)
                ActivityScenario.launch(ComponentActivity::class.java).use { activity ->
                    activity.onActivity { host -> host.setContent {
                        Text("top top top", Modifier.width(64.dp).background(Color.White).testTag("natural"),
                            color = Color.Black, fontSize = 14.sp)
                    } }
                    val text = ui.onNodeWithTag("natural", useUnmergedTree = true)
                    val layouts = mutableListOf<TextLayoutResult>()
                    text.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
                    assertTrue(layouts.single().lineCount >= 2)
                    assertVisibleText(text, "top top top")
                }
            }
        } finally {
            RuntimeEnvironment.setFontScale(previous)
        }
    }

    @Test fun visibilityOracleRejectsNearWhitePaintOverDescenders() {
        ActivityScenario.launch(ComponentActivity::class.java).use { activity ->
            activity.onActivity { host -> host.setContent {
                Text("gyp", Modifier.testTag("erased_descenders").background(Color.White).drawWithContent {
                    drawContent()
                    drawRect(Color(0xfffefefe), Offset(0f, size.height * 0.65f),
                        Size(size.width, size.height * 0.35f))
                }, color = Color.Black, fontSize = 22.sp)
            } }
            assertThrows(AssertionError::class.java) {
                assertVisibleText(ui.onNodeWithTag("erased_descenders"), "gyp")
            }
        }
    }

    @Test @Config(qualifiers = "w320dp-h640dp-port-mdpi")
    fun gradientCoveringWhiteDescendersMustBeRejected() {
        ActivityScenario.launch(ComponentActivity::class.java).use { activity ->
            activity.onActivity { host -> host.setContent {
                Column(Modifier.background(Color.Black)) {
                    for (covered in listOf(false, true)) {
                        Text("gyp", Modifier.testTag(if (covered) "gradient_cover" else "gradient_backing").drawWithContent {
                            if (covered) drawContent()
                            // An opaque linear gradient, specified independently of the glyph mask.
                            // Its lower strip crosses the tails of g, y and p at native 22 px.
                            val top = size.height - 4f
                            for (x in 0 until size.width.toInt()) {
                                val t = x.coerceAtMost(31) / 31f
                                val shade = Color(247 + t.roundToInt(), 247 + (6 * t).roundToInt(), 247 + (8 * t).roundToInt())
                                drawRect(shade, Offset(x.toFloat(), top), Size(1f, 3f))
                            }
                            if (!covered) drawContent()
                        }, color = Color.White, fontSize = 22.sp)
                    }
                }
            } }
            assertVisibleText(ui.onNodeWithTag("gradient_backing"), "gyp")
            val error = assertThrows(AssertionError::class.java) {
                assertVisibleText(ui.onNodeWithTag("gradient_cover"), "gyp")
            }
            assertTrue("Expected an ink failure, got ${error.message}",
                error.message.orEmpty().contains("ink") || error.message.orEmpty().contains("background"))
        }
    }

    @Test @Config(qualifiers = "w320dp-h640dp-port-mdpi")
    fun siblingGlyphCannotReplaceTheSelectedLabelsDescender() {
        ActivityScenario.launch(ComponentActivity::class.java).use { activity ->
            activity.onActivity { host -> host.setContent {
                Column(Modifier.background(Color.Black)) {
                    for (covered in listOf(false, true)) {
                        Box {
                            Text("gyp", Modifier.testTag(if (covered) "covered_target" else "intact_target")
                                .drawWithContent {
                                    drawContent()
                                    if (covered) {
                                        drawRect(Color.Black, Offset(0f, size.height - 4f), Size(12f, 3f))
                                    }
                                }, color = Color.White, fontSize = 22.sp)
                            if (covered) {
                                // This sibling alone supplies the missing tail of the first glyph.
                                Text("g", Modifier.drawWithContent {
                                    clipRect(0f, size.height - 4f, 12f, size.height - 1f) {
                                        this@drawWithContent.drawContent()
                                    }
                                }, color = Color.White, fontSize = 22.sp)
                            }
                        }
                    }
                }
            } }
            assertVisibleText(ui.onNodeWithTag("intact_target"), "gyp")
            val failure = assertThrows(AssertionError::class.java) {
                assertVisibleText(ui.onNodeWithTag("covered_target"), "gyp")
            }
            assertTrue("Expected an ink failure, got ${failure.message}",
                failure.message.orEmpty().contains("ink") || failure.message.orEmpty().contains("background"))
        }
    }

    @Test fun whiteDescendersOnBlackMustSurviveANearWhiteOverlay() {
        ActivityScenario.launch(ComponentActivity::class.java).use { activity ->
            activity.onActivity { host -> host.setContent {
                Column(Modifier.background(Color.Black)) {
                    Text("gyp", Modifier.testTag("intact_white"), color = Color.White, fontSize = 22.sp)
                    Text("gyp", Modifier.testTag("erased_white").drawWithContent {
                        drawContent()
                        drawRect(Color(0xfffefefe), Offset(0f, size.height * 0.65f),
                            Size(size.width, size.height * 0.35f))
                    }, color = Color.White, fontSize = 22.sp)
                }
            } }
            assertVisibleText(ui.onNodeWithTag("intact_white"), "gyp")
            assertThrows(AssertionError::class.java) {
                assertVisibleText(ui.onNodeWithTag("erased_white"), "gyp")
            }
        }
    }
}
