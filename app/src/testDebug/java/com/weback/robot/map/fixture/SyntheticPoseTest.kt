package com.weback.robot.map.fixture

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
class SyntheticPoseTest {
    @get:Rule val ui = createComposeRule()
    private val map = SyntheticMapScope("fixture", "1", "A", 8, 6, RasterPoint(1.0, 4.0), 7)
    private val pose = SyntheticPoseSample(map, "fixture-pose", "pixels-right-up", "degrees-clockwise-from-up",
        receivedMs = 100L, x = 1.0, y = 1.0, heading = 0.0, uncertaintyPixels = 0.5)

    @Test fun projectsOffsetsAndClockwiseHeadingsFromAnIndependentPose() {
        for ((degrees, direction) in listOf(
            0.0 to (0.0 to -1.0), 90.0 to (1.0 to 0.0),
            180.0 to (0.0 to 1.0), 270.0 to (-1.0 to 0.0),
            -90.0 to (-1.0 to 0.0), 450.0 to (1.0 to 0.0)
        )) {
            val marker = requireNotNull(pose.copy(heading = degrees).project(map, 1100))
            assertEquals(RasterPoint(2.0, 3.0), marker.pixel)
            assertEquals(direction.first, marker.direction.x, 1e-10)
            assertEquals(direction.second, marker.direction.y, 1e-10)
            assertEquals(0.5, marker.uncertaintyPixels, 0.0)
        }
    }

    @Test fun rejectsUnconfirmedUnitsSourcesTimesAndGeometry() {
        for (bad in listOf(pose.copy(source = "AUX"), pose.copy(source = "trajectory"),
            pose.copy(coordinates = "metres"), pose.copy(headingUnits = "radians"),
            pose.copy(receivedMs = null), pose.copy(receivedMs = -1), pose.copy(receivedMs = 101),
            pose.copy(x = -2.0), pose.copy(y = -2.0), pose.copy(x = Double.NaN),
            pose.copy(heading = Double.POSITIVE_INFINITY), pose.copy(uncertaintyPixels = -1.0),
            pose.copy(uncertaintyPixels = Double.NaN))) assertNull(bad.project(map, 100))
        assertNull(pose.project(map, 1101))
        for (other in listOf(map.copy(mapId = "B"), map.copy(width = 0), map.copy(generation = 8),
            map.copy(origin = RasterPoint(0.0, 4.0)))) assertNull(pose.project(other, 100))
        val outside = map.copy(origin = RasterPoint(-1.0, 4.0))
        assertNull(pose.copy(scope = outside).project(outside, 100))
    }

    @Test fun fractionalCenterMustFallInsideBothRenderedAxes() {
        // Origin (1,4); these offsets yield centers at or beyond x=8 or y=6.
        for (offset in listOf(6.5 to 1.0, 6.75 to 1.0, 1.0 to -1.5, 1.0 to -1.75)) {
            assertNull(pose.copy(x = offset.first, y = offset.second).project(map, 100))
        }
        val inside = requireNotNull(pose.copy(x = 6.25, y = -1.25).project(map, 100))
        assertEquals(RasterPoint(7.25, 5.25), inside.pixel)
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun drawsTheCenterAndClockwiseHeadingInsideTheFittedRaster() {
        lateinit var host: View
        val sample = mutableStateOf(pose)
        ui.setContent {
            host = LocalView.current
            CompositionLocalProvider(LocalDensity provides Density(1f)) {
                MaterialTheme(colorScheme = lightColorScheme(primary = Color.Red)) {
                    SyntheticPoseMarker(map, sample.value, 100, Modifier.size(200.dp, 120.dp).background(Color.White))
                }
            }
        }
        val marker = ui.onNodeWithTag("fixture_pose_marker")
        fun capture(): Bitmap {
            val bounds = marker.fetchSemanticsNode().boundsInRoot
            assertEquals(200f, bounds.width, 0f)
            assertEquals(120f, bounds.height, 0f)
            return ui.runOnIdle {
                Bitmap.createBitmap(200, 120, Bitmap.Config.ARGB_8888).also { image ->
                    val canvas = Canvas(image)
                    canvas.translate(-bounds.left, -bounds.top)
                    host.draw(canvas)
                }
            }
        }
        val ink = android.graphics.Color.RED
        val paper = android.graphics.Color.WHITE
        val north = capture()
        assertEquals(ink, north.getPixel(68, 71)) // Inside circle, outside shaft.
        assertEquals(ink, north.getPixel(70, 60))
        assertEquals(paper, north.getPixel(80, 70))
        ui.runOnIdle { sample.value = pose.copy(heading = 450.0) }
        marker.assertContentDescriptionContains("heading 90.0 degrees clockwise from up, uncertainty 0.5 pixels", substring = true)
        val east = capture()
        assertEquals(ink, east.getPixel(70, 70))
        assertEquals(ink, east.getPixel(80, 70))
        assertEquals(paper, east.getPixel(70, 60))
        ui.runOnIdle { sample.value = pose.copy(x = 6.0, heading = 90.0) }
        val edge = capture()
        assertEquals(ink, edge.getPixel(176, 70))
        assertEquals(paper, edge.getPixel(182, 70)) // Outside the fitted raster, inside Canvas.
    }

    @Test fun visibleMarkerDescribesUncertaintyAndWithdrawsAtEachBoundary() {
        val current = mutableStateOf(map)
        val now = mutableStateOf(1100L)
        val sample = mutableStateOf<SyntheticPoseSample?>(pose)
        ui.setContent { SyntheticPoseMarker(current.value, sample.value, now.value, Modifier.size(160.dp,120.dp)) }
        val marker = ui.onNodeWithTag("fixture_pose_marker")
        marker.assertIsDisplayed().assertContentDescriptionContains("0.5", substring = true)
        ui.runOnIdle { now.value = 1101 }
        marker.assertDoesNotExist()
        ui.runOnIdle { now.value = 100 }
        marker.assertIsDisplayed()
        ui.runOnIdle { current.value = map.copy(mapId = "B") }
        marker.assertDoesNotExist()
        ui.runOnIdle { current.value = map }
        marker.assertIsDisplayed()
        ui.runOnIdle {
            val invalid = map.copy(width = 0)
            current.value = invalid
            sample.value = pose.copy(scope = invalid)
        }
        marker.assertDoesNotExist()
        ui.runOnIdle { current.value = map; sample.value = null }
        marker.assertDoesNotExist()
    }
}
