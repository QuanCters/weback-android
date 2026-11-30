package com.weback.robot.ui.map

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.app.local.LocalMapConnectionState
import com.weback.robot.app.local.LocalMapRepositoryState
import com.weback.robot.protocol.local.LocalTelemetrySourceKind
import com.weback.robot.domain.map.RasterSnapshot
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class Ux001TruthfulnessTest {
    @get:Rule val ui = createComposeRule()

    @Test fun dockAndDetailEchoTheSameModelFieldsForEveryStateAndSource() {
        var model by mutableStateOf(MapViewModel.mapToUiState(LocalMapRepositoryState()))
        ui.setContent { MapScreen(model, {}, {}, {}, {}) }
        for (source in LocalTelemetrySourceKind.entries) {
            for (connection in LocalMapConnectionState.entries) {
                val selected = MapViewModel.mapToUiState(LocalMapRepositoryState(
                    connectionState = connection, sourceKind = source,
                    supportsLiveLan = source == LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY
                ))
                ui.runOnIdle { model = selected }
                val dock = hasAnyAncestor(hasTestTag("source_state_dock"))
                ui.onNode(hasTestTag("local_map_state_label") and dock)
                    .assertIsDisplayed().assertTextEquals(selected.connectionStateLabel)
                ui.onNode(hasTestTag("local_map_source_badge") and dock)
                    .assertIsDisplayed().assertTextEquals(selected.sourceBadgeLabel)
                ui.onNode(hasText(selected.connectionStateLabel) and
                    hasAnyAncestor(hasTestTag("local_map_status_card"))).assertExists()
                if (!selected.supportsLiveLan) ui.onNodeWithTag("btn_live_stop").assertDoesNotExist()
            }
        }
    }

    @Test fun retainedFrameNoticeTracksFramePresenceAndLeavesViewportTextIntact() {
        val frame = RasterSnapshot(2, 2, ByteArray(4))
        var model by mutableStateOf(MapViewModel.mapToUiState(LocalMapRepositoryState()))
        ui.setContent { MapScreen(model, {}, {}, {}, {}) }
        val retainedStates = setOf(LocalMapConnectionState.STALE,
            LocalMapConnectionState.DISCONNECTED, LocalMapConnectionState.ERROR)
        for (source in LocalTelemetrySourceKind.entries) {
            for (connection in LocalMapConnectionState.entries) {
                for (snapshot in listOf(null, frame)) {
                    val state = LocalMapRepositoryState(sourceKind = source, connectionState = connection,
                        currentSnapshot = snapshot, supportsLiveLan = source == LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY)
                    ui.runOnIdle { model = MapViewModel.mapToUiState(state) }
                    ui.onNodeWithTag("map_viewport_label").assertTextEquals("Zoom: 1.0x | Pan: (0, 0)")
                    val indicator = ui.onNodeWithTag("map_stale_indicator")
                    if (snapshot != null && connection in retainedStates) {
                        assertFalse(state.isLive)
                        val config = indicator.fetchSemanticsNode().config
                        val text = config[SemanticsProperties.Text].single().text
                        assertTrue(text.contains("last received frame retained", ignoreCase = true))
                        assertEquals(listOf(text), config[SemanticsProperties.ContentDescription])
                    } else {
                        indicator.assertDoesNotExist()
                    }
                }
            }
        }
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w360dp-h780dp-port-mdpi")
    fun retainedRasterHasADiagonalPatternThatClearsOnFreshFrames() {
        val frame = RasterSnapshot(2, 4, ByteArray(8) { 127 })
        var connection by mutableStateOf(LocalMapConnectionState.STREAMING)
        lateinit var host: View
        ui.setContent {
            host = LocalView.current
            val state = LocalMapRepositoryState(sourceKind = LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY,
                connectionState = connection, currentSnapshot = frame, supportsLiveLan = true)
            MapScreen(MapViewModel.mapToUiState(state), {}, {}, {}, {})
        }
        var freshMargin: List<Int>? = null
        val freshGray = 0xff7f7f7f.toInt()
        for (phase in listOf(LocalMapConnectionState.STREAMING, LocalMapConnectionState.STALE,
            LocalMapConnectionState.DISCONNECTED, LocalMapConnectionState.ERROR, LocalMapConnectionState.STREAMING)) {
            ui.runOnIdle { connection = phase }
            val bounds = ui.onNodeWithTag("map_canvas").fetchSemanticsNode().boundsInRoot
            val center = bounds.center
            val (rows, margin) = ui.runOnIdle {
                val bitmap = Bitmap.createBitmap(host.width, host.height, Bitmap.Config.ARGB_8888)
                try {
                    host.draw(Canvas(bitmap))
                    val interior = List(12) { y ->
                        List(64) { x -> bitmap.getPixel(center.x.toInt() - 32 + x, center.y.toInt() + y) }
                    }
                    val margin = List(32) { x -> bitmap.getPixel(bounds.left.toInt() + 8 + x, center.y.toInt()) }
                    interior to margin
                } finally {
                    bitmap.recycle()
                }
            }
            if (freshMargin == null) {
                assertEquals(LocalMapConnectionState.STREAMING, phase)
                assertFalse("Fixture must have a margin beside its raster", freshGray in margin)
                freshMargin = margin
            }
            assertEquals("Hatch leaked into the letterbox at $phase", freshMargin, margin)
            if (phase == LocalMapConnectionState.STREAMING) {
                assertTrue("Fresh raster must show its uniform fixture", rows.flatten().all { it == freshGray })
            } else {
                for (row in rows) {
                    assertTrue("$phase must retain the raster under the hatch", freshGray in row)
                    assertTrue("$phase needs a repeating pattern", row.zipWithNext().count { it.first != it.second } >= 4)
                }
                assertTrue("$phase needs sloping strokes", rows.zipWithNext().all { (first, next) ->
                    first.drop(1) == next.dropLast(1) || first.dropLast(1) == next.drop(1)
                })
            }
        }
    }

    @Test fun presentationSourcesContainNoHardcodedStateLabels() {
        val keyword = Regex("""\b(?:IDLE|CONNECTING|WAITING FOR|STREAMING|STALE|DISCONNECTED|ERROR|SYNTHETIC|LIVE)\b""")
        val literalOrComment = Regex("""(?s)//[^\n]*|/\*.*?\*/|"{3}.*?"{3}|"(?:\\.|[^"\\])*" """.trimEnd())
        fun labels(source: String) = literalOrComment.findAll(source).map { it.value }
            .filter { it.startsWith('"') && keyword.containsMatchIn(it) }.toList()
        assertEquals(listOf("\"STREAMING (LIVE)\""), labels("// \"STALE\"\nText(\"STREAMING (LIVE)\")"))
        val nested = """Text("${'$'}{if (active) "LIVE" else ""}")"""
        assertEquals(listOf("\"LIVE\""), labels(nested))
        val path = "src/main/java/com/weback/robot/ui/map"
        val folder = listOf(File(path), File("app/$path")).first { it.isDirectory }
        for (file in listOf("MapScreen.kt", "MapCanvas.kt")) {
            assertEquals(file, emptyList<String>(), labels(folder.resolve(file).readText()))
        }
    }
}
