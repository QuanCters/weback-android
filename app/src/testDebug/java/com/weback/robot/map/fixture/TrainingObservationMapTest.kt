package com.weback.robot.map.fixture

import android.os.Looper
import androidx.compose.runtime.State
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.weback.robot.WeBackApplication
import com.weback.robot.core.DefaultPilotContainer
import com.weback.robot.core.VariantAppContainerFactory
import com.weback.robot.domain.settings.SimulatorSettingsProfile
import com.weback.robot.protocol.SimulatorLocateWriter
import com.weback.robot.protocol.SimulatorRobotTransport
import com.weback.robot.testutils.TestDispatcherProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import org.robolectric.Shadows.shadowOf
import java.time.Duration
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
        fun assertRouteCleared(replacement: Bitmap) {
            for ((x,y) in listOf(1 to 1, 3 to 3, 5 to 5)) {
                assertEquals("Unexpected route ink on B", Color.red(replacement.cell(x,y)), Color.green(replacement.cell(x,y)))
            }
        }
        assertThrows(AssertionError::class.java) { assertRouteCleared(withRoute) }
        assertRouteCleared(image())
    }
}

@RunWith(AndroidJUnit4::class)
@OptIn(ExperimentalCoroutinesApi::class)
class TrainingPoseNavigationTest {
    @get:Rule val ui = createEmptyComposeRule()

    @Test fun locateAcceptancePreservesMissingPose() = checkLocate(seeded = false, accepted = true)
    @Test fun locateAcceptancePreservesTheIndependentPose() = checkLocate(seeded = true, accepted = true)
    @Test fun locateRejectionPreservesTheIndependentPose() = checkLocate(seeded = true, accepted = false)

    private fun checkLocate(seeded: Boolean, accepted: Boolean) {
        val app = ApplicationProvider.getApplicationContext<WeBackApplication>()
        val dispatcher = StandardTestDispatcher()
        val ids = mutableListOf<Long>()
        val replies = mutableListOf<(Boolean) -> Unit>()
        val sim = SimulatorRobotTransport(SimulatorSettingsProfile(), SimulatorLocateWriter { id, reply ->
            ids += id
            replies += reply
        }, TestDispatcherProvider(dispatcher))
        app.replaceContainerForTesting(DefaultPilotContainer(context = app, robotTransportOverride = sim))
        // Observe applied state changes from the real Activity. The explicit pose input
        // is a positive control for the same observer used during Locate.
        val observations = mutableListOf<SyntheticPoseSample>()
        val observer = Snapshot.registerApplyObserver { changed, _ ->
            val samples = changed.filterIsInstance<State<*>>().mapNotNull { it.value as? SyntheticPoseSample }
            synchronized(observations) { observations.addAll(samples) }
        }
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                fun tap(label: String) = ui.onNodeWithText(label).performScrollTo().performClick()
                val marker = ui.onNodeWithTag("fixture_pose_marker")
                val description = "Simulator pose at (2.0, 3.0) pixels, heading 90.0 degrees clockwise from up, uncertainty 0.5 pixels"
                tap("Simulator map observations")
                marker.assertDoesNotExist()
                if (seeded) {
                    tap("Receive training pose")
                    marker.assertContentDescriptionEquals(description)
                }
                val before = synchronized(observations) { observations.toList() }
                assertEquals(if (seeded) 1 else 0, before.size)
                tap("Locate simulator")
                ui.runOnIdle {
                    dispatcher.scheduler.advanceTimeBy(250)
                    dispatcher.scheduler.runCurrent()
                    assertEquals(listOf(1L), ids)
                    replies.single()(accepted)
                }
                ui.onNodeWithText(if (accepted) "Simulator locate acknowledged" else "Simulator locate rejected")
                    .performScrollTo().assertIsDisplayed()
                if (seeded) marker.assertContentDescriptionEquals(description) else marker.assertDoesNotExist()
                assertEquals(before, synchronized(observations) { observations.toList() })

                if (!seeded) tap("Receive training pose")
                marker.assertContentDescriptionEquals(description)
                if (accepted && seeded) {
                    tap("Switch training map")
                    marker.assertDoesNotExist()
                    tap("Receive training pose")
                    marker.assertContentDescriptionEquals(description)
                    ui.runOnIdle { sim.close() }
                    marker.assertDoesNotExist()
                    ui.onNodeWithText("Close simulator map observations").assertIsNotEnabled()
                } else {
                    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1_001))
                    marker.assertDoesNotExist()
                    ui.onNodeWithText("Pose unavailable").performScrollTo().assertIsDisplayed()
                }
            }
        } finally {
            observer.dispose()
            app.replaceContainerForTesting(VariantAppContainerFactory.create(app))
        }
    }
}
