package com.weback.robot.ui.map

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.app.local.LocalMapConnectionState
import com.weback.robot.app.local.LocalMapTerminalReason
import com.weback.robot.app.local.LocalMapRepositoryState
import com.weback.robot.domain.map.RasterSnapshot
import com.weback.robot.protocol.local.LocalTelemetrySourceKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
class Ux001LayoutTest {
    @get:Rule val ui = createComposeRule()

    @Test @Config(qualifiers = "w411dp-h780dp-port-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun tenSafetyControlsKeepTheirFullLabelsOnOneLineAcrossWidthsAndScales() {
        val labels = mapOf(
            "btn_live_stop" to "Stop Live", "btn_live_connect" to "Connect Live",
            "btn_live_reconnect" to "Reconnect", "btn_replay_play" to "Play Replay",
            "btn_replay_pause" to "Pause Replay", "btn_replay_restart" to "Restart Replay",
            "btn_map_zoom_in" to "Zoom +", "btn_map_zoom_out" to "Zoom -",
            "btn_map_pan_right" to "Pan +", "btn_map_reset_view" to "Reset View"
        )
        val state = MapViewModel.mapToUiState(LocalMapRepositoryState(
            sourceKind = LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY
        )).copy(supportsLiveLan = true)
        var width by mutableStateOf(320)
        var scale by mutableStateOf(2f)
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, scale)) {
                Box(Modifier.requiredSize(width.dp, 780.dp)) {
                    MapScreen(state, {}, {}, {}, {})
                }
            }
        }
        for (testWidth in listOf(320, 360, 411)) {
            for (testScale in listOf(2f, 1.3f, 1f)) {
                ui.runOnIdle { width = testWidth; scale = testScale }
                for ((tag, label) in labels) {
                    ui.onNodeWithTag(tag).assertTextEquals(label)
                    val actual = height(tag)
                    assertTrue("$tag measured ${actual}dp at ${testWidth}dp x $testScale", actual in 48f..56f)
                }
            }
        }
    }

    @Test @Config(qualifiers = "w360dp-h780dp-port-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun referenceDockAtDefaultScale() = assertReferenceDock(1f, 64)

    @Test @Config(qualifiers = "w360dp-h780dp-port-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun referenceDockAtIntermediateScale() = assertReferenceDock(1.3f, 96)

    @Test @Config(qualifiers = "w360dp-h780dp-port-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun referenceDockAtLargeScale() = assertReferenceDock(1.5f, 128)

    @Test @Config(qualifiers = "w360dp-h780dp-port-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun referenceDockAtDoubleScale() = assertReferenceDock(2f, 184)

    private fun assertReferenceDock(fontScale: Float, expectedHeight: Int) {
        val frame = RasterSnapshot(2, 2, byteArrayOf(0, 1, 2, 3))
        val state = MapViewModel.mapToUiState(LocalMapRepositoryState(
            connectionState = LocalMapConnectionState.STREAMING,
            sourceKind = LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY,
            currentSnapshot = frame, supportsLiveLan = true
        )).copy(canStopLive = true)
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, fontScale)) {
                Box(Modifier.requiredSize(360.dp, 780.dp)) {
                    MapScreen(state, {}, {}, {}, {})
                }
            }
        }
        val warning = ui.onNodeWithText("⚠ unauthenticated • unencrypted • receive-only")
        val stop = ui.onNodeWithTag("btn_live_stop")
        val source = ui.onNodeWithTag("local_map_source_badge")
        val dock = ui.onNodeWithTag("source_state_dock")
        val bounds = dock.getUnclippedBoundsInRoot()
        fun metrics(node: androidx.compose.ui.test.SemanticsNodeInteraction): String {
            val results = mutableListOf<TextLayoutResult>()
            node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
            val t = results.single()
            return "box=${t.size}, text=${t.multiParagraph.width}×${t.multiParagraph.height}, " +
                "lines=${t.lineCount}, widthOverflow=${t.didOverflowWidth}, heightOverflow=${t.didOverflowHeight}"
        }
        val textMetrics = "source ${metrics(source)}, state ${metrics(ui.onNodeWithTag("local_map_state_label"))}, " +
            "stop ${metrics(stop)}, warning ${metrics(warning)}"
        assertEquals("Dock height at scale $fontScale ($textMetrics)", expectedHeight.dp, bounds.bottom - bounds.top)
        assertFloor(height("map_canvas"), 240)
        stop.assertIsDisplayed().assertIsEnabled().assertTextEquals("Stop Live")
        val stopBounds = stop.getUnclippedBoundsInRoot()
        assertTrue(stopBounds.bottom - stopBounds.top >= 48.dp)
        val stopLayouts = mutableListOf<TextLayoutResult>()
        stop.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(stopLayouts) }
        assertEquals(1, stopLayouts.single().lineCount)
        assertTrue("Stop label overflow at $fontScale ($textMetrics)", !stopLayouts.single().hasVisualOverflow)
        val warningLayouts = mutableListOf<TextLayoutResult>()
        warning.assertIsDisplayed().performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(warningLayouts) }
        val layout = warningLayouts.single()
        assertTrue("Warning overflow at $fontScale", !layout.hasVisualOverflow)
        assertTrue(warning.getUnclippedBoundsInRoot().bottom <= bounds.bottom)
        if (fontScale == 2f) {
            assertTrue("Warning must wrap at double text size", layout.lineCount >= 2)
            assertEquals(source.getUnclippedBoundsInRoot().left, stopBounds.left)
            assertEquals(warning.getUnclippedBoundsInRoot().left - bounds.left, bounds.right - stopBounds.right)
        }
    }

    @Test @Config(qualifiers = "w320dp-h640dp-port-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun twoLineControlExceedsTheSingleLineHeightBound() {
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 2f)) {
                Button(onClick = {}, modifier = Modifier.testTag("two_line_control")) {
                    Text("First line\nSecond line")
                }
            }
        }
        assertTrue(height("two_line_control") > 56f)
    }

    @Test @Config(qualifiers = "w360dp-h780dp-port-mdpi")
    fun stopAndStateStayVisibleThroughLiveTransitionsAndRasterGestures() {
        val active = listOf(LocalMapConnectionState.CONNECTING, LocalMapConnectionState.WAITING_FOR_MAP,
            LocalMapConnectionState.STREAMING, LocalMapConnectionState.STALE)
        val raster = RasterSnapshot(2, 2, byteArrayOf(0, 1, 2, 3))
        var connection by mutableStateOf(active.first())
        var stops = 0
        ui.setContent {
            val state = MapViewModel.mapToUiState(LocalMapRepositoryState(
                sourceKind = LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY,
                connectionState = connection,
                currentSnapshot = if (connection in active.take(2)) null else raster,
                supportsLiveLan = true
            )).copy(canStopLive = connection in active)
            MapScreen(state, {}, {}, {}, {}, onStopLiveSession = { stops++ })
        }
        val stop = ui.onNodeWithTag("btn_live_stop")
        val label = ui.onNodeWithTag("local_map_state_label")
        val pinned = !hasAnyAncestor(hasScrollAction())
        for (phase in active) {
            ui.runOnIdle { connection = phase }
            stop.assertIsDisplayed().assertIsEnabled().assert(pinned)
            label.assertIsDisplayed().assert(pinned)
        }
        ui.onNodeWithTag("btn_map_interact_toggle").performClick()
        ui.onNodeWithTag("map_canvas").assertIsDisplayed().performTouchInput { swipeUp() }
        stop.assertIsDisplayed().assertIsEnabled().performClick()
        label.assertIsDisplayed()
        ui.runOnIdle { assertEquals(1, stops) }
        for (phase in listOf(LocalMapConnectionState.DISCONNECTED, LocalMapConnectionState.ERROR)) {
            ui.runOnIdle { connection = phase }
            stop.assertIsDisplayed().assertIsNotEnabled().assert(pinned)
            label.assertIsDisplayed()
        }
    }

    @Test @Config(qualifiers = "w411dp-h914dp-port-mdpi")
    fun portraitWindowsKeepMapControlsAndObservationStateReachable() =
        checkWindows(listOf(320 to 640, 360 to 780, 411 to 914))

    @Test @Config(qualifiers = "w780dp-h360dp-land-mdpi")
    fun landscapeWindowsPlaceTheRasterAndControlsInIndependentPanes() =
        checkWindows(listOf(780 to 360, 640 to 320))

    @Test @Config(qualifiers = "w780dp-h360dp-land-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun landscapeInitiallyDisplaysTheFullRasterFloor() {
        renderLandscape(780, 360, 1f)
        ui.onNodeWithTag("local_map_state_label").assertIsDisplayed()
        ui.onNodeWithTag("btn_live_stop").assertIsDisplayed().assertIsEnabled()
        val visible = ui.onNodeWithTag("map_canvas").fetchSemanticsNode().boundsInRoot
        assertTrue("Visible raster height ${visible.height}px at mdpi", visible.height >= 180f)
    }

    @Test @Config(qualifiers = "w780dp-h360dp-land-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun enlargedLandscapeKeepsTheVisibleRasterFloor() {
        renderLandscape(780, 360, 2f)
        ui.onNodeWithTag("btn_live_stop").assertIsDisplayed().assertIsEnabled()
        ui.onNodeWithTag("local_map_state_label").assertIsDisplayed()
        val visible = ui.onNodeWithTag("map_canvas").fetchSemanticsNode().boundsInRoot
        assertTrue("Visible raster at double scale: ${visible.height}px", visible.height >= 180f)
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun oddSparePixelDoesNotWrapTheControlLabel() {
        var width by mutableStateOf(240)
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 2f)) {
                Box(Modifier.requiredSize(width.dp, 100.dp)) {
                    FitRow(listOf(MapControl("Restart Replay", "sample") {}))
                }
            }
        }
        fun layout(): TextLayoutResult {
            val results = mutableListOf<TextLayoutResult>()
            ui.onNodeWithTag("sample").performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
            return results.single()
        }
        val original = layout()
        assertEquals(1, original.lineCount)
        val textWidth = kotlin.math.ceil(original.multiParagraph.maxIntrinsicWidth).toInt()
        ui.runOnIdle { width = textWidth + 11 }
        assertEquals("Single line within ${textWidth + 11}px", 1, layout().lineCount)
        assertTrue(!layout().hasVisualOverflow)
        val textBounds = ui.onNodeWithText("Restart Replay", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("The odd padding consumed a label pixel: $textBounds for $textWidth px",
            textBounds.right - textBounds.left >= textWidth.dp)

    }

    @Test @Config(qualifiers = "w640dp-h320dp-land-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun compactLandscapeRestartLabelFitsAtDoubleScale() {
        renderLandscape(640, 320, 2f)
        val restart = ui.onNodeWithTag("btn_replay_restart").assertTextEquals("Restart Replay")
        val results = mutableListOf<TextLayoutResult>()
        restart.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        val label = results.single()
        assertEquals("Restart Replay line count", 1, label.lineCount)
        assertTrue("Restart Replay overflows its text box", !label.hasVisualOverflow)
    }

    @Test @Config(qualifiers = "w780dp-h360dp-land-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun enlargedDockKeepsBothSecurityFactsPinnedAboveBothPanes() {
        renderLandscape(780, 360, 2f)
        val dock = ui.onNodeWithTag("source_state_dock").getUnclippedBoundsInRoot()
        val rail = ui.onNodeWithTag("local_live_controls_card").getUnclippedBoundsInRoot()
        assertTrue("Dock must span the right rail", dock.right >= rail.right)
        for (text in listOf("⚠ unauthenticated • unencrypted • receive-only", "App-level controls only")) {
            val node = ui.onNodeWithText(text).assertIsDisplayed()
                .assert(hasAnyAncestor(hasTestTag("source_state_dock")))
            val layouts = mutableListOf<TextLayoutResult>()
            node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            assertTrue("Clipped dock text: $text", !layouts.single().hasVisualOverflow)
        }
    }

    @Test @Config(qualifiers = "w411dp-h914dp-port-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun portraitDockKeepsEveryFactLegibleAtTheReferenceScales() {
        val model = MapViewModel.mapToUiState(LocalMapRepositoryState(
            connectionState = LocalMapConnectionState.STREAMING,
            sourceKind = LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY,
            supportsLiveLan = true, currentSnapshot = RasterSnapshot(2, 2, byteArrayOf(0, 1, 2, 3))
        )).copy(canStopLive = true)
        var scale by mutableStateOf(1f)
        var width by mutableStateOf(360)
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, scale)) {
                Box(Modifier.requiredSize(width.dp, 780.dp)) { MapScreen(model, {}, {}, {}, {}) }
            }
        }
        for (window in listOf(360, 320, 411)) {
            for (fontScale in listOf(2f, 1.5f, 1.3f, 1f)) {
                ui.runOnIdle { scale = fontScale; width = window }
                val dock = ui.onNodeWithTag("source_state_dock").getUnclippedBoundsInRoot()
                val labels = listOf("LOCAL READ-ONLY", "STREAMING (LIVE)", "age 0 ms", "Stop Live",
                    "⚠ unauthenticated • unencrypted • receive-only", "App-level controls only")
                val measurements = mutableListOf<String>()
                var legible = true
                for (label in labels) {
                    val node = ui.onNode(hasText(label) and hasAnyAncestor(hasTestTag("source_state_dock")))
                        .assertIsDisplayed()
                    val results = mutableListOf<TextLayoutResult>()
                    node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
                    val layout = results.single()
                    val bounds = node.getUnclippedBoundsInRoot()
                    measurements += "$label ${layout.size} intrinsic ${layout.multiParagraph.maxIntrinsicWidth} " +
                        "overflow ${layout.didOverflowWidth}/${layout.didOverflowHeight} at $bounds"
                    legible = legible && !layout.hasVisualOverflow && bounds.left >= dock.left &&
                        bounds.right <= dock.right && bounds.top >= dock.top && bounds.bottom <= dock.bottom
                }
                assertTrue("${window}dp × $fontScale dock $dock: \n" + measurements.joinToString("\n"), legible)
            }
        }
    }

    @Test @Config(qualifiers = "w640dp-h320dp-land-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun compactLandscapeDisplaysRasterAndSecurityFactsInBothInspectorConfigurations() {
        var diagnostics by mutableStateOf(false)
        val state = MapViewModel.mapToUiState(LocalMapRepositoryState(
            connectionState = LocalMapConnectionState.STREAMING, supportsLiveLan = true,
            sourceKind = LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY,
            currentSnapshot = RasterSnapshot(2, 2, byteArrayOf(0, 1, 2, 3))
        )).copy(canStopLive = true)
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1f)) {
                Box(Modifier.requiredSize(640.dp, 320.dp)) {
                    MapScreen(state, {}, {}, {}, {}, onOpenDiagnostics = if (diagnostics) ({}) else null)
                }
            }
        }
        for (available in listOf(false, true)) {
            ui.runOnIdle { diagnostics = available }
            ui.onNodeWithTag("btn_live_stop").assertIsDisplayed().assertIsEnabled()
            for (fact in listOf("⚠ unauthenticated • unencrypted • receive-only", "App-level controls only")) {
                val node = ui.onNode(hasText(fact) and hasAnyAncestor(hasTestTag("source_state_dock"))).assertIsDisplayed()
                val layout = mutableListOf<TextLayoutResult>()
                node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layout) }
                assertTrue("Clipped $fact with diagnostics=$available", !layout.single().hasVisualOverflow)
            }
            val visible = ui.onNodeWithTag("map_canvas").fetchSemanticsNode().boundsInRoot.height
            assertTrue("Visible raster at 640×320, diagnostics=$available: ${visible}px", visible >= 180f)
        }
    }

    @Test @Config(qualifiers = "w640dp-h320dp-land-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun compactLandscapeAtDoubleScaleKeepsRasterAndDockFullyVisible() =
        checkCompactLandscapeFrame(LocalMapConnectionState.STREAMING, LocalMapTerminalReason.NONE,
            0L, "STREAMING (LIVE)", true)

    @Test @Config(qualifiers = "w640dp-h320dp-land-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun compactLandscapeKeepsStaleAgeAndRetainedRasterVisible() =
        checkCompactLandscapeFrame(LocalMapConnectionState.STALE, LocalMapTerminalReason.NONE,
            10_001L, "STALE", true)

    @Test @Config(qualifiers = "w640dp-h320dp-land-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun compactLandscapeKeepsSessionLimitAndRetainedRasterVisible() =
        checkCompactLandscapeFrame(LocalMapConnectionState.DISCONNECTED, LocalMapTerminalReason.SESSION_LIMIT_REACHED,
            2_000L, "DISCONNECTED / STALE (180s session limit)", false)

    @Test @Config(qualifiers = "w640dp-h320dp-land-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun compactLandscapeKeepsErrorAndRetainedRasterVisible() =
        checkCompactLandscapeFrame(LocalMapConnectionState.ERROR, LocalMapTerminalReason.STREAM_IO_ERROR,
            2_000L, "ERROR / STALE (STREAM_IO_ERROR)", false)

    @Test @Config(qualifiers = "w640dp-h320dp-land-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun compactLandscapeDisclosuresFitAtIntermediateScales() = checkIntermediateDisclosures()

    @Test @Config(qualifiers = "w780dp-h360dp-land-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun referenceLandscapeDisclosuresFitAtIntermediateScales() = checkIntermediateDisclosures()

    private fun checkIntermediateDisclosures() {
        var scale by mutableStateOf(1.3f)
        val state = MapViewModel.mapToUiState(LocalMapRepositoryState(
            connectionState = LocalMapConnectionState.STREAMING, supportsLiveLan = true,
            sourceKind = LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY,
            currentSnapshot = RasterSnapshot(2, 2, ByteArray(4))
        )).copy(canStopLive = true)
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, scale)) {
                MapScreen(state, {}, {}, {}, {})
            }
        }
        for (fontScale in listOf(1.3f, 1.5f)) {
            ui.runOnIdle { scale = fontScale }
            for (fact in listOf("⚠ unauthenticated • unencrypted • receive-only", "App-level controls only")) {
                val label = ui.onNode(hasText(fact) and hasAnyAncestor(hasTestTag("source_state_dock")),
                    useUnmergedTree = true).assertIsDisplayed()
                val results = mutableListOf<TextLayoutResult>()
                label.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
                val text = results.single()
                val visible = label.fetchSemanticsNode().boundsInRoot
                assertTrue("$fact at ${fontScale}× exceeds $visible",
                    !text.hasVisualOverflow && visible.width >= text.size.width && visible.height >= text.size.height)
            }
        }
    }

    @Test @Config(qualifiers = "w320dp-h640dp-port-mdpi")
    fun stopWorksAfterPanningInCompactPortrait() = checkStopAfterPan(1f)

    @Test @Config(qualifiers = "w320dp-h640dp-port-mdpi")
    fun stopWorksAfterPanningInEnlargedPortrait() = checkStopAfterPan(2f)

    @Test @Config(qualifiers = "w640dp-h320dp-land-mdpi")
    fun stopWorksAfterPanningInCompactLandscape() = checkStopAfterPan(1f)

    @Test @Config(qualifiers = "w640dp-h320dp-land-mdpi")
    fun stopWorksAfterPanningInEnlargedLandscape() = checkStopAfterPan(2f)

    private fun checkStopAfterPan(fontScale: Float) {
        val state = MapViewModel.mapToUiState(LocalMapRepositoryState(
            connectionState = LocalMapConnectionState.STREAMING, supportsLiveLan = true,
            sourceKind = LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY,
            currentSnapshot = RasterSnapshot(2, 2, ByteArray(4))
        )).copy(canStopLive = true)
        var stops = 0
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, fontScale)) {
                MapScreen(state, {}, {}, {}, {}, onStopLiveSession = { stops++ })
            }
        }
        ui.onNodeWithTag("btn_map_interact_toggle").performScrollTo().performClick()
        val viewport = ui.onNodeWithTag("map_viewport_label")
        viewport.assertTextEquals("Zoom: 1.0x | Pan: (0, 0)")
        ui.onNodeWithTag("map_canvas").performScrollTo().performTouchInput { swipeUp() }
        val result = viewport.fetchSemanticsNode().config[SemanticsProperties.Text].single().text
        assertTrue("Gesture must pan the raster: $result", result != "Zoom: 1.0x | Pan: (0, 0)")
        ui.onNodeWithTag("btn_live_stop").assertIsDisplayed().assertIsEnabled()
            .assert(!hasAnyAncestor(hasScrollAction())).performClick()
        ui.runOnIdle { assertEquals(1, stops) }
    }

    @Test @Config(qualifiers = "w640dp-h320dp-land-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun rightPaneCanExposeTheFullScrolledActionAtDoubleScale() {
        val state = MapViewModel.mapToUiState(LocalMapRepositoryState(
            connectionState = LocalMapConnectionState.STREAMING,
            sourceKind = LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY, supportsLiveLan = true,
            currentSnapshot = RasterSnapshot(2, 2, byteArrayOf(0, 1, 2, 3))
        ))
        var inspector by mutableStateOf(false)
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 2f)) {
                Box(Modifier.requiredSize(640.dp, 320.dp)) {
                    MapScreen(state, {}, {}, {}, {}, onOpenDiagnostics = if (inspector) ({}) else null)
                }
            }
        }
        val heights = listOf(false, true).map {
            ui.runOnIdle { inspector = it }
            ui.onNodeWithTag("btn_replay_restart").performScrollTo().assertIsDisplayed()
                .fetchSemanticsNode().boundsInRoot.height
        }
        assertTrue("Visible scrolled targets (inspector off/on): $heights", heights.all { it >= 48f })
    }

    @Test @Config(qualifiers = "w640dp-h320dp-land-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun reconnectReasonsKeepTheEmptyLandscapeMapVisible() {
        var reason by mutableStateOf(LocalMapTerminalReason.BACKGROUNDED)
        var inspector by mutableStateOf(false)
        ui.setContent {
            val state = MapViewModel.mapToUiState(LocalMapRepositoryState(
                connectionState = LocalMapConnectionState.DISCONNECTED, terminalReason = reason,
                sourceKind = LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY, supportsLiveLan = true
            ))
            CompositionLocalProvider(LocalDensity provides Density(1f, 2f)) {
                Box(Modifier.requiredSize(640.dp, 320.dp)) {
                    MapScreen(state, {}, {}, {}, {}, onOpenDiagnostics = if (inspector) ({}) else null)
                }
            }
        }
        val reasons = mapOf(
            LocalMapTerminalReason.BACKGROUNDED to "DISCONNECTED (Backgrounded — Manual Reconnect Required)",
            LocalMapTerminalReason.CONFIG_CHANGE_RECONNECT_REQUIRED to
                "DISCONNECTED (Configuration Changed — Manual Reconnect Required)"
        )
        for ((terminal, label) in reasons) {
            for (available in listOf(false, true)) {
                ui.runOnIdle { reason = terminal; inspector = available }
                val stop = ui.onNodeWithTag("btn_live_stop").assertIsDisplayed().assertIsNotEnabled()
                    .fetchSemanticsNode().boundsInRoot
                assertTrue("Clipped Stop for $terminal", stop.width >= 48f && stop.height >= 48f)
                val state = ui.onNodeWithTag("local_map_state_label").assertIsDisplayed().assertTextEquals(label)
                val layouts = mutableListOf<TextLayoutResult>()
                state.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
                val text = layouts.single()
                val stateBounds = state.fetchSemanticsNode().boundsInRoot
                assertTrue("Clipped $label", !text.hasVisualOverflow && stateBounds.height >= text.size.height &&
                    stateBounds.width >= text.size.width)
                val empty = ui.onNodeWithTag("map_empty_placeholder").assertIsDisplayed().assert(hasAnyAncestor(hasScrollAction()))
                val size = empty.getUnclippedBoundsInRoot()
                assertEquals(180.dp, size.bottom - size.top)
                val visible = empty.fetchSemanticsNode().boundsInRoot
                assertTrue("Empty map starts above its header", visible.top >= maxOf(stop.bottom, stateBounds.bottom))
                assertEquals("Empty map uses available viewport", minOf(180f, 320f - visible.top), visible.height, 0f)
                assertTrue("Empty map visible for $terminal", visible.height > 0f)
            }
        }
    }

    @Test @Config(qualifiers = "w360dp-h780dp-port-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun retainedSessionLimitFitsThePortraitDockAtDoubleScale() {
        val state = MapViewModel.mapToUiState(LocalMapRepositoryState(
            connectionState = LocalMapConnectionState.DISCONNECTED,
            terminalReason = LocalMapTerminalReason.SESSION_LIMIT_REACHED, mapAgeMs = 2_000,
            sourceKind = LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY, supportsLiveLan = true,
            currentSnapshot = RasterSnapshot(2, 2, byteArrayOf(0, 1, 2, 3))
        ))
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 2f)) {
                Box(Modifier.requiredSize(360.dp, 780.dp)) { MapScreen(state, {}, {}, {}, {}) }
            }
        }
        val dock = ui.onNodeWithTag("source_state_dock").fetchSemanticsNode().boundsInRoot
        val facts = listOf("LOCAL READ-ONLY", "DISCONNECTED / STALE (180s session limit)", "age 2000 ms",
            "Stop Live", "⚠ unauthenticated • unencrypted • receive-only", "App-level controls only")
        val heights = mutableListOf<Float>()
        for (label in facts) {
            val node = ui.onNode(hasText(label) and hasAnyAncestor(hasTestTag("source_state_dock")),
                useUnmergedTree = true).assertIsDisplayed()
            val layouts = mutableListOf<TextLayoutResult>()
            node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            assertTrue("$label overflows its text layout", !layouts.single().hasVisualOverflow)
            val bounds = node.fetchSemanticsNode().boundsInRoot
            assertTrue("$label extends outside the dock", bounds.top >= dock.top && bounds.bottom <= dock.bottom &&
                bounds.left >= dock.left && bounds.right <= dock.right &&
                bounds.height >= layouts.single().size.height && bounds.width >= layouts.single().size.width)
            heights += bounds.height
        }
        val stop = ui.onNodeWithTag("btn_live_stop").assertIsNotEnabled().fetchSemanticsNode().boundsInRoot
        assertTrue("Stop target $stop", stop.height >= 48f && stop.width >= 48f)
        val (source, stateLabel, age, _, warning) = heights
        val isolation = heights.last()
        val needed = maxOf(source + stateLabel, age + isolation) + stop.height + warning
        assertEquals("Dock grows only for the measured rows", maxOf(184f, needed), dock.height, 0f)
        val raster = ui.onNodeWithTag("map_canvas").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue("Visible retained portrait raster $raster", raster.height >= 240f)
    }

    private fun checkCompactLandscapeFrame(
        connection: LocalMapConnectionState,
        terminalReason: LocalMapTerminalReason,
        ageMs: Long,
        expectedState: String,
        stopEnabled: Boolean
    ) {
        val state = MapViewModel.mapToUiState(LocalMapRepositoryState(
            connectionState = connection, terminalReason = terminalReason, mapAgeMs = ageMs,
            supportsLiveLan = true, sourceKind = LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY,
            currentSnapshot = RasterSnapshot(2, 2, byteArrayOf(0, 1, 2, 3))
        )).copy(canStopLive = stopEnabled)
        var diagnostics by mutableStateOf(false)
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 2f)) {
                Box(Modifier.requiredSize(640.dp, 320.dp)) {
                    MapScreen(state, {}, {}, {}, {}, onOpenDiagnostics = if (diagnostics) ({}) else null)
                }
            }
        }
        val failures = mutableListOf<String>()
        for (available in listOf(false, true)) {
            ui.runOnIdle { diagnostics = available }
            val dock = ui.onNodeWithTag("source_state_dock").fetchSemanticsNode().boundsInRoot
            val raster = ui.onNodeWithTag("map_canvas").fetchSemanticsNode().boundsInRoot
            val rail = ui.onNodeWithTag("local_live_controls_card").fetchSemanticsNode().boundsInRoot
            val stopNode = ui.onNodeWithTag("btn_live_stop").assertIsDisplayed()
            if (stopEnabled) stopNode.assertIsEnabled() else stopNode.assertIsNotEnabled()
            val stop = stopNode.fetchSemanticsNode().boundsInRoot
            assertTrue("Stop target $stop", stop.width >= 48f && stop.height >= 48f)
            val facts = listOf("LOCAL READ-ONLY", expectedState, "age $ageMs ms", "Stop Live",
                "⚠ unauthenticated • unencrypted • receive-only", "App-level controls only")
            val problems = mutableListOf<String>()
            val sizes = facts.map { label ->
                val node = ui.onNode(hasText(label) and hasAnyAncestor(hasTestTag("source_state_dock")),
                    useUnmergedTree = true).assertIsDisplayed()
                val result = mutableListOf<TextLayoutResult>()
                node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(result) }
                val text = result.single()
                val bounds = node.fetchSemanticsNode().boundsInRoot
                if (text.hasVisualOverflow || bounds.width < text.size.width || bounds.height < text.size.height ||
                    bounds.left < dock.left || bounds.right > dock.right ||
                    bounds.top < dock.top || bounds.bottom > dock.bottom) {
                    problems += label
                }
                val pane = if (label == expectedState || label == "Stop Live") raster else rail
                val leftHeader = label == expectedState || label == "Stop Live"
                if (bounds.bottom > pane.top || (leftHeader && bounds.right > rail.left) ||
                    (!leftHeader && bounds.left < raster.right)) {
                    problems += "$label overlaps the wrong pane or scrolled content"
                }
                "$label ${text.size} intrinsic ${text.multiParagraph.maxIntrinsicWidth} at $bounds"
            }
            if (problems.isNotEmpty() || raster.height < 180f) {
                failures += "Raster $raster with diagnostics=$available, dock $dock, clipped $problems, labels $sizes"
            }
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test @Config(qualifiers = "w320dp-h640dp-port-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun enlargedCompactInspectorActionsKeepTheirVisibleNames() {
        val model = MapViewModel.mapToUiState(LocalMapRepositoryState())
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 2f)) {
                Box(Modifier.requiredSize(320.dp, 640.dp)) {
                    MapScreen(model, {}, {}, {}, {}, onOpenDiagnostics = {})
                }
            }
        }
        for ((tag, label) in listOf("btn_back_to_simulator" to "Back to Simulator",
            "btn_open_diagnostic_inspector" to "Diagnostics")) {
            val node = ui.onNodeWithTag(tag).assertIsDisplayed().assertTextEquals(label)
            val layouts = mutableListOf<TextLayoutResult>()
            node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val layout = layouts.single()
            assertTrue("$label: ${layout.lineCount} lines, ${layout.size}, paragraph ${layout.multiParagraph.width}×${layout.multiParagraph.height}, constraints ${layout.layoutInput.constraints}",
                layout.lineCount == 1 && !layout.hasVisualOverflow)
        }
    }

    @Test @Config(qualifiers = "w411dp-h780dp-port-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun compactBarFitsItsTitleAndTargetsInBothInspectorConfigurations() {
        var available by mutableStateOf(false)
        var width by mutableStateOf(411)
        var scale by mutableStateOf(1f)
        val state = MapViewModel.mapToUiState(LocalMapRepositoryState())
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, scale)) {
                Box(Modifier.requiredSize(width.dp, 780.dp).testTag("map_window")) {
                    MapScreen(state, {}, {}, {}, {}, onOpenDiagnostics = if (available) ({}) else null)
                }
            }
        }
        val window = ui.onNodeWithTag("map_window").getUnclippedBoundsInRoot()
        val dock = ui.onNodeWithTag("source_state_dock")
        assertEquals("Labels fit in the standard portrait bar", 64.dp, dock.getUnclippedBoundsInRoot().top - window.top)
        ui.runOnIdle { width = 320; scale = 2f }
        for (enabled in listOf(false, true)) {
            ui.runOnIdle { available = enabled }
            val title = ui.onNodeWithText("Local Read-Only Map Viewer").assertIsDisplayed()
            val titleLayout = mutableListOf<TextLayoutResult>()
            title.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(titleLayout) }
            assertTrue("Full map title with diagnostics=$enabled", !titleLayout.single().hasVisualOverflow)
            val actions = if (enabled) listOf("btn_open_diagnostic_inspector", "btn_back_to_simulator")
                else listOf("btn_back_to_simulator")
            val boxes = actions.map { tag ->
                val button = ui.onNodeWithTag(tag).assertIsDisplayed().assertIsEnabled()
                val bounds = button.getUnclippedBoundsInRoot()
                assertTrue("$tag target: $bounds", bounds.right - bounds.left >= 48.dp && bounds.bottom - bounds.top >= 48.dp)
                assertTrue("$tag below app bar", bounds.bottom <= dock.getUnclippedBoundsInRoot().top)
                bounds
            }
            if (enabled) {
                val (diagnostics, back) = boxes
                assertTrue("Diagnostics before Back", diagnostics.bottom <= back.top ||
                    (diagnostics.top == back.top && diagnostics.right <= back.left))
            }
        }
    }

    private fun renderLandscape(width: Int, height: Int, scale: Float) {
        val state = MapViewModel.mapToUiState(LocalMapRepositoryState(
            connectionState = LocalMapConnectionState.STREAMING,
            sourceKind = LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY,
            supportsLiveLan = true,
            currentSnapshot = RasterSnapshot(2, 2, byteArrayOf(0, 1, 2, 3))
        )).copy(canStopLive = true)
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, scale)) {
                Box(Modifier.requiredSize(width.dp, height.dp)) {
                    MapScreen(state, {}, {}, {}, {})
                }
            }
        }
    }

    private fun checkWindows(sizes: List<Pair<Int, Int>>) {
        val raster = RasterSnapshot(2, 2, byteArrayOf(0, 1, 2, 3))
        val model = MapViewModel.mapToUiState(LocalMapRepositoryState(
            connectionState = LocalMapConnectionState.STREAMING,
            sourceKind = LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY,
            supportsLiveLan = true, currentSnapshot = raster
        )).copy(canStopLive = true)
        var width by mutableStateOf(320)
        var windowHeight by mutableStateOf(640)
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1f)) {
                Box(Modifier.requiredSize(width.dp, windowHeight.dp).testTag("window")) {
                    MapScreen(model, {}, {}, {}, {})
                }
            }
        }
        for ((w, h) in sizes) {
            ui.runOnIdle { width = w; windowHeight = h }
            val landscape = w >= 600 && w > h
            ui.onAllNodes(hasScrollAction() and
                SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
                .assertCountEquals(if (landscape) 2 else 1)
            val canvas = ui.onNodeWithTag("map_canvas").assertIsDisplayed().getUnclippedBoundsInRoot()
            val stop = ui.onNodeWithTag("btn_live_stop").assertIsDisplayed().assertIsEnabled().getUnclippedBoundsInRoot()
            ui.onNodeWithTag("local_map_state_label").assertIsDisplayed()
            val panel = ui.onNodeWithTag("local_live_controls_card").getUnclippedBoundsInRoot()
            val window = ui.onNodeWithTag("window").getUnclippedBoundsInRoot()
            if (landscape) {
                assertTrue("The control rail must sit to the right of the map", panel.left >= canvas.right)
                assertTrue("Stop must stay in the map pane", stop.right <= panel.left)
                assertTrue("Raster below its landscape floor", canvas.bottom - canvas.top >= 180.dp)
            } else {
                assertTrue("Portrait controls should follow the raster", panel.top >= canvas.bottom)
            }
            if (w == 320) {
                val tags = listOf("btn_map_zoom_in", "btn_map_zoom_out", "btn_map_pan_right", "btn_map_reset_view")
                val buttons = tags.map { ui.onNodeWithTag(it).getUnclippedBoundsInRoot() }
                for ((first, next) in buttons.zipWithNext()) {
                    assertEquals(first.left, next.left)
                    assertTrue("Compact map buttons must stack", next.top >= first.bottom)
                }
                for (button in buttons) assertTrue(button.left >= window.left && button.right <= window.right)
            }
        }
    }

    private fun height(tag: String): Float {
        val bounds = ui.onNodeWithTag(tag).getUnclippedBoundsInRoot()
        return (bounds.bottom - bounds.top).value
    }

    private fun assertFloor(measured: Float, floor: Int) {
        assertTrue("Raster measured ${measured}dp, floor ${floor}dp", measured >= floor)
    }

    private fun measureLayout(width: Int, windowHeight: Int, floor: Int) {
        var raster by mutableStateOf<RasterSnapshot?>(RasterSnapshot(2, 2, byteArrayOf(0, 1, 2, 3)))
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1f)) {
                Box(Modifier.requiredSize(width.dp, windowHeight.dp)) {
                    val state = LocalMapRepositoryState(
                        connectionState = LocalMapConnectionState.STREAMING,
                        currentSnapshot = raster
                    )
                    MapScreen(MapViewModel.mapToUiState(state), {}, {}, {}, {})
                }
            }
        }
        val canvasHeight = height("map_canvas")
        assertFloor(canvasHeight, floor)
        if (width == 360 && windowHeight == 780) {
            // The signed mdpi reference reserves 64 dp each for the top bar and dock, and 48 for OBS.
            assertTrue("Raster measured ${canvasHeight}dp at 360x780", canvasHeight >= 604 * 0.45f)
            assertTrue(canvasHeight >= 780 * 0.30f)
        }
        val order = ui.onAllNodes(hasTestTag("map_canvas") or hasTestTag("unsupported_firmware_row"),
            useUnmergedTree = true).fetchSemanticsNodes().map { it.config[SemanticsProperties.TestTag] }
        assertEquals(listOf("map_canvas", "unsupported_firmware_row"), order)
        ui.runOnIdle { raster = null }
        assertEquals(canvasHeight, height("map_empty_placeholder"), 0f)
    }

    @Test @Config(qualifiers = "w360dp-h780dp-port-mdpi")
    fun portraitRasterOccupiesTheSignedShareOfTheViewport() = measureLayout(360, 780, 240)

    @Test @Config(qualifiers = "w320dp-h640dp-port-mdpi")
    fun compactRasterAndEmptyStateKeepThePortraitFloor() = measureLayout(320, 640, 240)

    @Test @Config(qualifiers = "w780dp-h360dp-land-mdpi")
    fun landscapeRasterAndEmptyStateKeepTheLandscapeFloor() = measureLayout(780, 360, 180)

    @Test fun floorOracleRejectsAnUndersizedMeasuredNode() {
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1f)) {
                Box(Modifier.requiredSize(120.dp, 239.dp).testTag("undersized_raster"))
            }
        }
        val actual = height("undersized_raster")
        assertEquals(239f, actual, 0f)
        assertThrows(AssertionError::class.java) { assertFloor(actual, 240) }
    }
}
