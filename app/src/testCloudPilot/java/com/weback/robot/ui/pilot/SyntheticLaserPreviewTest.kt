package com.weback.robot.ui.pilot

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.protocol.ws.SyntheticCloudLaserGrid
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SyntheticLaserPreviewTest {
    @get:Rule val screen = createComposeRule()

    @Test fun asymmetricPackedRowsAreDrawnInFixtureOrder() {
        val grid = requireNotNull(SyntheticCloudLaserGrid.fromDescriptor("""{"MapWidth":4,"MapHigh":2,"MapData":"G+Q="}"""))
        lateinit var host: View
        screen.setContent {
            host = LocalView.current
            SyntheticLaserPreview(grid)
        }
        val bounds = screen.onNodeWithTag("mock_laser_grid").fetchSemanticsNode().boundsInRoot
        val bitmap = screen.runOnIdle {
            Bitmap.createBitmap(host.width, host.height, Bitmap.Config.ARGB_8888).also { host.draw(Canvas(it)) }
        }
        val side = minOf(bounds.width / 4, bounds.height / 2)
        val expected = intArrayOf(0xff000000.toInt(), 0xff555555.toInt(), 0xffaaaaaa.toInt(), 0xffffffff.toInt())
        for (x in 0..3) {
            val column = (bounds.center.x + (x - 1.5f) * side).toInt()
            assertEquals("top cell $x", expected[x], bitmap.getPixel(column, (bounds.center.y - side / 2).toInt()))
            assertEquals("bottom cell $x", expected[3 - x], bitmap.getPixel(column, (bounds.center.y + side / 2).toInt()))
        }
    }
}
