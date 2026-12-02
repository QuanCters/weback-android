package com.weback.robot.ui.map

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.graphics.ColorUtils
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.MainActivity
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class InspectorActivityContrastTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test @Config(qualifiers = "w360dp-h780dp-port-notnight-mdpi")
    fun dayModeHeaderIsLegibleOnTheActivityWindow() = checkWindow()

    @Test @Config(qualifiers = "w360dp-h780dp-port-night-mdpi")
    fun nightModeHeaderIsLegibleOnTheActivityWindow() = checkWindow()

    private fun checkWindow() {
        ui.onNodeWithTag("btn_open_local_map").performScrollTo().performClick()
        ui.onNodeWithTag("btn_open_diagnostic_inspector").performClick()
        for (tag in listOf("diagnostic_source_badge", "diagnostic_state_label", "diagnostic_terminal_reason")) {
            assertWindowTextContrast(ui, ui.onNodeWithTag(tag), tag)
        }
    }
}

@OptIn(androidx.compose.ui.InternalComposeUiApi::class)
internal fun assertWindowTextContrast(ui: ComposeTestRule, text: SemanticsNodeInteraction, tag: String) {
    val node = text.assertIsDisplayed().fetchSemanticsNode()
    val image = ui.runOnIdle {
        val root = (node.root as ViewRootForTest).view
        val decor = root.rootView
        val offset = IntArray(2).also(root::getLocationInWindow)
        val window = IntArray(2).also(decor::getLocationInWindow)
        Bitmap.createBitmap(node.size.width, node.size.height, Bitmap.Config.ARGB_8888).also {
            val canvas = Canvas(it)
            canvas.translate(window[0] - offset[0] - node.positionInRoot.x,
                window[1] - offset[1] - node.positionInRoot.y)
            decor.draw(canvas)
        }
    }
    val pixels = IntArray(image.width * image.height)
    image.getPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
    val counts = pixels.asIterable().groupingBy { it }.eachCount()
    val background = counts.maxBy { it.value }.key
    // A solid glyph interior occupies multiple pixels in these labels.
    val visible = counts.filter { (color, count) ->
        count >= 4 && android.graphics.Color.alpha(color) == 255
    }.keys
    assertTrue("$tag needs an opaque backing", android.graphics.Color.alpha(background) == 255)
    val contrast = visible.maxOf { ColorUtils.calculateContrast(it, background) }
    assertTrue("$tag contrast $contrast on ${Integer.toHexString(background)}", contrast >= 4.5)
}
