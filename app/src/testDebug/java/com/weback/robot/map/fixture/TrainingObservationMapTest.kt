package com.weback.robot.map.fixture

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.MainActivity
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TrainingObservationMapTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun image(): Bitmap {
        val raster = ui.onNodeWithTag("training_observation_raster").performScrollTo().assertIsDisplayed().fetchSemanticsNode()
        val bounds = raster.boundsInRoot
        assertEquals(bounds.width, bounds.height, 1f)
        return ui.runOnIdle {
            Bitmap.createBitmap(bounds.width.toInt(), bounds.height.toInt(), Bitmap.Config.ARGB_8888).also {
                val canvas = Canvas(it)
                canvas.translate(-bounds.left, -bounds.top)
                (raster.root as ViewRootForTest).view.draw(canvas)
            }
        }
    }

    private fun Bitmap.cell(x: Int, y: Int) = getPixel((width * (x + .5) / 8).toInt(), (height * (y + .5) / 8).toInt())

    @Test fun explicitTrajectoryDrawsAcrossTheFixtureRasterAndMapReplacementClearsIt() {
        ui.onNodeWithText("Simulator map observations").performScrollTo().performClick()
        val before = image()
        assertNotEquals(before.cell(1, 5), before.cell(5, 1))
        for ((x, y) in listOf(1 to 1, 3 to 3, 5 to 5, 1 to 5)) {
            val color = before.cell(x, y)
            assertEquals(Color.red(color), Color.green(color))
            assertEquals(Color.green(color), Color.blue(color))
        }
        ui.onNodeWithText("Receive training trajectory").performScrollTo().performClick()
        val withRoute = image()
        for ((x, y) in listOf(1 to 1, 3 to 3, 5 to 5)) {
            assertNotEquals("Expected route at ($x,$y)", before.cell(x,y), withRoute.cell(x,y))
        }
        assertEquals(before.cell(1,5), withRoute.cell(1,5))
        ui.onNodeWithTag("fixture_pose_marker").assertDoesNotExist()
        ui.onNodeWithText("Pose unavailable").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Switch training map").performScrollTo().performClick()
        ui.onNodeWithText("Training map B").assertExists()
        ui.onNodeWithText("Current route: 0 points").assertExists()
        ui.onNodeWithTag("fixture_pose_marker").assertDoesNotExist()
        val replacement = image()
        for ((x,y) in listOf(1 to 1, 3 to 3, 5 to 5)) {
            assertEquals("Unexpected route ink on B", Color.red(replacement.cell(x,y)), Color.green(replacement.cell(x,y)))
        }
    }
}
