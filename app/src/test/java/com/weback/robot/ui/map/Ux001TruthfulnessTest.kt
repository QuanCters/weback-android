package com.weback.robot.ui.map

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.getOrNull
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

    @Test fun nonLiveStatesMakeNoPositiveLiveClaimInVisibleOrSpokenText() {
        val frame = RasterSnapshot(2, 2, ByteArray(4))
        var state by mutableStateOf(LocalMapRepositoryState())
        ui.setContent { MapScreen(MapViewModel.mapToUiState(state), {}, {}, {}, {}) }
        val word = Regex("""\bLIVE\b""", RegexOption.IGNORE_CASE)
        val negative = Regex("""\bNOT LIVE\b""", RegexOption.IGNORE_CASE)
        for (source in LocalTelemetrySourceKind.entries) {
            for (connection in LocalMapConnectionState.entries) {
                ui.runOnIdle {
                    state = LocalMapRepositoryState(sourceKind = source, connectionState = connection,
                        supportsLiveLan = source == LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY,
                        currentSnapshot = if (connection in listOf(LocalMapConnectionState.STREAMING,
                            LocalMapConnectionState.STALE, LocalMapConnectionState.ERROR,
                            LocalMapConnectionState.DISCONNECTED)) frame else null)
                }
                val positive = source == LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY &&
                    connection == LocalMapConnectionState.STREAMING
                assertEquals(positive, state.isLive)
                val nodes = ui.onAllNodes(SemanticsMatcher("all semantics") { true }, useUnmergedTree = true)
                    .fetchSemanticsNodes()
                val visible = nodes.flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }.map { it.text }
                val spoken = nodes.flatMap { it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }
                for (channel in listOf(visible, spoken)) {
                    val claims = channel.filter {
                        it !in setOf("Stop Live", "Connect Live") && word.containsMatchIn(negative.replace(it, ""))
                    }
                    assertEquals("$source / $connection: $claims", positive, claims.isNotEmpty())
                }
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
                        assertEquals("STALE — last received frame retained", text)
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
        fun labels(source: String) = StateLiteralScanner(source).scan()
        assertEquals(listOf("\"STREAMING (LIVE)\""), labels("// \"STALE\"\nText(\"STREAMING (LIVE)\")"))
        val nested = """Text("${'$'}{if (active) "LIVE" else ""}")"""
        assertEquals(listOf("\"LIVE\""), labels(nested))
        val adjacent = """Text("${'$'}prefix${'$'}{if (active) "LIVE" else ""}")"""
        assertEquals(listOf("\"LIVE\""), labels(adjacent))
        for (literal in listOf("Status:\\nLIVE", "ST\\u0041LE")) {
            val quoted = "\"" + literal + "\""
            assertEquals(listOf(quoted), labels("Text(" + quoted + ")"))
        }
        for (file in presentationFiles()) {
            assertEquals(file.name, emptyList<String>(), labels(file.readText()))
        }
    }

    @Test fun inspectionScreenIsIncludedInThePresentationScan() {
        assertTrue("Inspector displays connection state", presentationFiles().any { it.name == "DiagnosticInspectorScreen.kt" })
    }

    @Test fun quotedIdentifiersDoNotConcealStateLiterals() {
        val identifier = "`operator's label`"
        val source = "val $identifier = \"LIVE\"\nText($identifier)"
        assertEquals(listOf("\"LIVE\""), StateLiteralScanner(source).scan())
    }

    private fun presentationFiles(): List<File> {
        val path = "src/main/java/com/weback/robot/ui/map"
        val folder = listOf(File(path), File("app/$path")).first { it.isDirectory }
        return requireNotNull(folder.listFiles()).filter {
            it.isFile && it.extension == "kt" && it.name != "MapViewModel.kt"
        }.sortedBy { it.name }
    }

    /** Scan string fragments as text, switching back to Kotlin code inside template expressions. */
    private class StateLiteralScanner(private val source: String) {
        private val keyword = Regex("""\b(?:IDLE|CONNECTING|WAITING FOR|STREAMING|STALE|DISCONNECTED|ERROR|SYNTHETIC|LIVE)\b""")
        private val found = mutableListOf<String>()
        private var offset = 0

        fun scan(): List<String> {
            scanCode(inTemplate = false)
            return found
        }

        private fun scanCode(inTemplate: Boolean) {
            var depth = 0
            while (offset < source.length) {
                when {
                    source.startsWith("//", offset) -> offset = source.indexOf('\n', offset)
                        .let { if (it < 0) source.length else it }
                    source.startsWith("/*", offset) -> skipComment()
                    source[offset] == '`' -> skipQuotedIdentifier()
                    source.startsWith("\"\"\"", offset) -> scanString("\"\"\"")
                    source[offset] == '"' -> scanString("\"")
                    source[offset] == '\'' -> {
                        offset++
                        while (offset < source.length) {
                            when (source[offset++]) {
                                '\\' -> offset++
                                '\'' -> break
                            }
                        }
                    }
                    else -> when (source[offset++]) {
                        '{' -> depth++
                        '}' -> if (inTemplate && depth-- == 0) return
                    }
                }
            }
        }

        private fun skipQuotedIdentifier() {
            val end = source.indexOf('`', offset + 1)
            require(end >= 0) { "Unterminated quoted Kotlin identifier" }
            offset = end + 1
        }

        private fun skipComment() {
            offset += 2
            var depth = 1
            while (depth > 0 && offset < source.length) {
                when {
                    source.startsWith("/*", offset) -> { depth++; offset += 2 }
                    source.startsWith("*/", offset) -> { depth--; offset += 2 }
                    else -> offset++
                }
            }
        }

        private fun scanString(delimiter: String) {
            val start = offset
            offset += delimiter.length
            val decoded = StringBuilder()
            while (offset < source.length) {
                when {
                    source.startsWith(delimiter, offset) -> {
                        offset += delimiter.length
                        if (keyword.containsMatchIn(decoded)) found += source.substring(start, offset)
                        return
                    }
                    source.startsWith("\${", offset) -> {
                        offset += 2
                        scanCode(inTemplate = true)
                        decoded.append(' ')
                    }
                    source[offset] == '$' && source.getOrNull(offset + 1)?.let { it == '_' || it.isLetter() } == true -> {
                        offset += 2
                        while (offset < source.length && (source[offset] == '_' || source[offset].isLetterOrDigit())) offset++
                        decoded.append(' ')
                    }
                    delimiter.length == 1 && source[offset] == '\\' -> {
                        offset++
                        decoded.append(readEscape())
                    }
                    else -> decoded.append(source[offset++])
                }
            }
        }

        private fun readEscape(): Char = when (val escaped = source[offset++]) {
            'n' -> '\n'
            'r' -> '\r'
            'b' -> '\b'
            't' -> '\t'
            'u' -> source.substring(offset, offset + 4).toInt(16).toChar().also { offset += 4 }
            else -> escaped
        }
    }
}
