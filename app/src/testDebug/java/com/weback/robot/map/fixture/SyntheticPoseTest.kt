package com.weback.robot.map.fixture

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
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
        ui.runOnIdle { current.value = map.copy(width = 0) }
        marker.assertDoesNotExist()
        ui.runOnIdle { current.value = map; sample.value = null }
        marker.assertDoesNotExist()
    }
}
