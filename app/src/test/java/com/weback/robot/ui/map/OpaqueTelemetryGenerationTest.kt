package com.weback.robot.ui.map

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.app.local.LocalMapRepository
import com.weback.robot.core.MonotonicClock
import com.weback.robot.domain.map.HoslamFrameKind
import com.weback.robot.protocol.local.LocalTelemetryEvent
import com.weback.robot.protocol.local.LocalTelemetrySourceKind
import com.weback.robot.protocol.local.LocalTelemetryStreamSource
import com.weback.robot.protocol.local.codec.HoslamTestFixtures
import com.weback.robot.testutils.TestDispatcherProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class OpaqueTelemetryGenerationTest {
    private lateinit var hostView: View

    @get:Rule
    val screen = createComposeRule()

    @Test
    fun opaqueFramesRemainCountsAcrossSessionReplacementAndResize() {
        verifyReplacementAndResize(checkRenderedPixels = false)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun renderedRasterSurvivesLateCallbackAndOpaqueBurst() {
        verifyReplacementAndResize(checkRenderedPixels = true)
    }

    private fun verifyReplacementAndResize(checkRenderedPixels: Boolean) {
        val scheduler = TestCoroutineScheduler()
        val dispatcher = StandardTestDispatcher(scheduler)
        val dispatchers = TestDispatcherProvider(dispatcher)
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        val first = MutableSharedFlow<LocalTelemetryEvent>(extraBufferCapacity = 1)
        val second = MutableSharedFlow<LocalTelemetryEvent>(extraBufferCapacity = 1)
        lateinit var oldCollector: FlowCollector<LocalTelemetryEvent>
        val firstSubscription = object : Flow<LocalTelemetryEvent> {
            override suspend fun collect(collector: FlowCollector<LocalTelemetryEvent>) {
                oldCollector = collector
                first.collect(collector)
            }
        }
        val source = object : LocalTelemetryStreamSource {
            override val sourceKind = LocalTelemetrySourceKind.SYNTHETIC_REPLAY
            var stream = first
            override fun openStream() = if (stream === first) firstSubscription else stream
            override fun close() = Unit
        }
        val repository = LocalMapRepository(source, dispatchers, MonotonicClock { scheduler.currentTime })
        val viewer = MapViewModel(repository, dispatchers, scope)
        val trajectory = HoslamTestFixtures.buildValidFrame(
            HoslamFrameKind.TRAJECTORY,
            byteArrayOf(1, 0, 0, 0, 2, 0, 0, 0, 3, 0, 0, 0, 4, 0, 0, 0)
        )
        val aux = HoslamTestFixtures.buildValidFrame(HoslamFrameKind.AUX, byteArrayOf(90, 0, 0, 0))

        fun deliver(event: LocalTelemetryEvent) {
            assertTrue(source.stream.tryEmit(event))
            scheduler.runCurrent()
        }

        fun assertPresentation(maps: Int, auxFrames: Int, trajectories: Int) {
            screen.onNodeWithTag("local_map_counters_label").assertTextEquals(
                "Maps: $maps | Aux: $auxFrames | Trajectory (opaque counts only): $trajectories"
            )
            screen.onNodeWithTag("unsupported_overlay_row")
                .assertTextEquals("Trajectory / Pose / Heading Overlay — UNSUPPORTED")
        }

        fun assertRaster(description: String, pixels: ByteArray) {
            screen.onNodeWithTag("map_canvas").assertContentDescriptionEquals(description)
            assertArrayEquals(pixels, requireNotNull(viewer.uiState.value.currentSnapshot).copyPixels())
        }

        try {
            screen.setContent {
                hostView = LocalView.current
                MapScreen(viewModel = viewer, onNavigateBack = {})
            }
            repository.startSession()
            scheduler.runCurrent()
            deliver(LocalTelemetryEvent.Connected())
            deliver(LocalTelemetryEvent.BytesChunk(trajectory))
            assertPresentation(0, 0, 1)
            screen.onNodeWithTag("map_empty_placeholder").assertExists()
            screen.onNodeWithTag("map_canvas").assertDoesNotExist()

            deliver(LocalTelemetryEvent.BytesChunk(twoPixelMap(2, 1, 17, 34)))
            assertPresentation(1, 0, 1)
            assertRaster("Local HOSLAM map raster 2 by 1, generation 1", byteArrayOf(17, 34))

            source.stream = second
            repository.startSession()
            scheduler.runCurrent()
            deliver(LocalTelemetryEvent.Connected())
            assertTrue(first.tryEmit(LocalTelemetryEvent.BytesChunk(trajectory)))
            deliver(LocalTelemetryEvent.BytesChunk(aux))
            assertPresentation(0, 1, 0)
            screen.onNodeWithTag("map_empty_placeholder").assertExists()
            screen.onNodeWithTag("map_canvas").assertDoesNotExist()

            deliver(LocalTelemetryEvent.BytesChunk(twoPixelMap(2, 1, 51, 68)))
            assertPresentation(1, 1, 0)
            assertRaster("Local HOSLAM map raster 2 by 1, generation 2", byteArrayOf(51, 68))

            // Invoke the repository's original callback even though the source job was cancelled.
            assertEquals(0, first.subscriptionCount.value)
            assertEquals(1, second.subscriptionCount.value)
            runBlocking {
                oldCollector.emit(LocalTelemetryEvent.BytesChunk(trajectory + twoPixelMap(2, 1, 7, 9)))
            }
            scheduler.runCurrent()
            assertPresentation(1, 1, 0)
            assertRaster("Local HOSLAM map raster 2 by 1, generation 2", byteArrayOf(51, 68))
            if (checkRenderedPixels) assertRenderedPair(horizontal = true, 0xff333333, 0xff444444)

            deliver(LocalTelemetryEvent.BytesChunk(twoPixelMap(1, 2, 85, 102)))
            val burst = ByteArray(trajectory.size * 64)
            repeat(64) { trajectory.copyInto(burst, it * trajectory.size) }
            deliver(LocalTelemetryEvent.BytesChunk(burst))
            assertPresentation(2, 1, 64)
            assertRaster("Local HOSLAM map raster 1 by 2, generation 3", byteArrayOf(85, 102))
            if (checkRenderedPixels) {
                assertRenderedPair(horizontal = false, 0xff555555, 0xff666666)

                // Held-out non-square fixture: each row and column has a distinct signature.
                val body = ByteArray(32)
                HoslamTestFixtures.writeU32Le(body, 16, 3)
                HoslamTestFixtures.writeU32Le(body, 20, 2)
                byteArrayOf(15, 37, 69, 91, 117, -19).copyInto(body, 24)
                deliver(LocalTelemetryEvent.BytesChunk(HoslamTestFixtures.buildValidFrame(HoslamFrameKind.MAP, body)))
                deliver(LocalTelemetryEvent.BytesChunk(trajectory + aux))
                assertPresentation(3, 2, 65)
                val image = captureDisplayedRaster()
                val pixels = image.toPixelMap()
                val cell = minOf(image.width / 3, image.height / 2)
                assertTrue("held-out raster should be visible", cell >= 8)
                val expected = listOf(0xff0f0f0f, 0xff252525, 0xff454545, 0xff5b5b5b, 0xff757575, 0xffededed)
                for ((i, argb) in expected.withIndex()) {
                    val x = image.width / 2 + (i % 3 - 1) * cell
                    val y = image.height / 2 + (if (i < 3) -cell else cell) / 2
                    assertEquals("held-out cell $i", argb.toInt(), pixels[x, y].toArgb())
                }
            }
        } finally {
            repository.close()
            scope.cancel()
        }
    }

    // Draw the composed host with Robolectric native graphics. Window PixelCopy needs a
    // platform redraw callback that the headless test window does not deliver.
    private fun captureDisplayedRaster(): androidx.compose.ui.graphics.ImageBitmap {
        val bounds = screen.onNodeWithTag("map_canvas").performScrollTo().fetchSemanticsNode().boundsInRoot
        return screen.runOnIdle {
            val bitmap = Bitmap.createBitmap(bounds.width.toInt(), bounds.height.toInt(), Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.translate(-bounds.left, -bounds.top)
            hostView.draw(canvas)
            bitmap.asImageBitmap()
        }
    }

    private fun assertRenderedPair(horizontal: Boolean, firstArgb: Long, secondArgb: Long) {
        val image = captureDisplayedRaster()
        val pixels = image.toPixelMap()
        val cx = image.width / 2
        val cy = image.height / 2
        // A centered 2:1 (or 1:2) fitted raster. Sample two interior points per cell.
        val cell = if (horizontal) minOf(cx, image.height) else minOf(image.width, cy)
        assertTrue("canvas must have room for distinct interior probes", cell >= 8)
        for (offset in listOf(cell / 4, 3 * cell / 4)) {
            val cross = if (offset == cell / 4) -cell / 4 else cell / 4
            val a = if (horizontal) pixels[cx - offset, cy + cross] else pixels[cx + cross, cy - offset]
            val b = if (horizontal) pixels[cx + offset, cy + cross] else pixels[cx + cross, cy + offset]
            assertEquals("first cell at offset $offset", firstArgb.toInt(), a.toArgb())
            assertEquals("second cell at offset $offset", secondArgb.toInt(), b.toArgb())
        }
    }

    private fun twoPixelMap(width: Int, height: Int, first: Byte, second: Byte): ByteArray {
        val body = ByteArray(28)
        HoslamTestFixtures.writeU32Le(body, 16, width.toLong())
        HoslamTestFixtures.writeU32Le(body, 20, height.toLong())
        body[24] = first
        body[25] = second
        return HoslamTestFixtures.buildValidFrame(HoslamFrameKind.MAP, body)
    }
}
