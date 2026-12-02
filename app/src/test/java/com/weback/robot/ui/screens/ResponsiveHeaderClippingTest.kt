package com.weback.robot.ui.screens

import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.R
import com.weback.robot.app.local.LocalMapConnectionState
import com.weback.robot.app.local.LocalMapRepositoryState
import com.weback.robot.app.local.LocalMapTerminalReason
import com.weback.robot.domain.map.RasterSnapshot
import com.weback.robot.protocol.local.LocalTelemetrySourceKind
import com.weback.robot.ui.RobotUiState
import com.weback.robot.ui.map.MapScreen
import com.weback.robot.ui.map.MapViewModel
import java.util.Locale
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
class ResponsiveHeaderClippingTest {

    @get:Rule
    val ui = createComposeRule()

    private fun localizedContext(tag: String): Context {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val cfg = Configuration(app.resources.configuration).apply { setLocale(Locale.forLanguageTag(tag)) }
        return app.createConfigurationContext(cfg)
    }

    @Test
    @Config(qualifiers = "vi-w360dp-h780dp-port-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun dashboardHeaderAdaptsWithoutClippingAcrossFontScalesInVietnamese() {
        val expectedTitle = localizedContext("vi").getString(R.string.app_name)
        var scale by mutableFloatStateOf(1f)
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, scale)) {
                Box(Modifier.requiredSize(360.dp, 780.dp).let { it }) {
                    DashboardScreen(uiState = RobotUiState(), onIntent = {})
                }
            }
        }
        val baselineTitle = ui.onNodeWithText(expectedTitle).assertIsDisplayed()
        val baselineBadge = ui.onNodeWithTag("simulator_badge").assertIsDisplayed().getUnclippedBoundsInRoot()
        val baselineTitleBounds = baselineTitle.getUnclippedBoundsInRoot()
        assertTrue(
            "Baseline 1.0x badge top (${baselineBadge.top}) should preserve standard >= 64.dp bar below root top",
            baselineBadge.top >= 64.dp
        )
        assertTrue(
            "Baseline title (${baselineTitleBounds.bottom}) must stay above badge (${baselineBadge.top})",
            baselineTitleBounds.bottom <= baselineBadge.top
        )

        for (fontScale in listOf(1f, 1.3f, 1.5f, 2f)) {
            ui.runOnIdle { scale = fontScale }
            val titleNode = ui.onNodeWithText(expectedTitle).assertIsDisplayed()
            val results = mutableListOf<TextLayoutResult>()
            titleNode.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
            val layout = results.single()
            assertFalse(
                "V01 Dashboard header height-clipped at ${fontScale}x: size=${layout.size}, " +
                    "didOverflowHeight=${layout.didOverflowHeight}, lines=${layout.lineCount}",
                layout.didOverflowHeight
            )
            val barBounds = ui.onNodeWithTag("dashboard_top_bar").assertIsDisplayed().getUnclippedBoundsInRoot()
            val titleBounds = titleNode.getUnclippedBoundsInRoot()
            assertTrue(
                "Dashboard title clipped outside header box at ${fontScale}x: title=$titleBounds bar=$barBounds",
                titleBounds.top >= barBounds.top && titleBounds.bottom <= barBounds.bottom && titleBounds.right <= barBounds.right
            )
            val badgeBounds = ui.onNodeWithTag("simulator_badge").assertIsDisplayed().getUnclippedBoundsInRoot()
            assertTrue(
                "Dashboard title bottom (${titleBounds.bottom}) clipped/overlapped simulator_badge top (${badgeBounds.top}) at ${fontScale}x",
                titleBounds.bottom <= badgeBounds.top && barBounds.bottom <= badgeBounds.top
            )
        }
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp-port-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun dashboardNarrowEnglishHeaderAdaptsWithoutClippingAtDoubleScale() {
        val expectedTitle = ApplicationProvider.getApplicationContext<Context>().getString(R.string.app_name)
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 2f)) {
                Box(Modifier.requiredSize(320.dp, 640.dp)) {
                    DashboardScreen(uiState = RobotUiState(), onIntent = {})
                }
            }
        }
        val titleNode = ui.onNodeWithText(expectedTitle).assertIsDisplayed()
        val results = mutableListOf<TextLayoutResult>()
        titleNode.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        val layout = results.single()
        assertFalse(
            "Dashboard narrow 320dp 2.0x header height-clipped: ${layout.size}, lines=${layout.lineCount}",
            layout.didOverflowHeight
        )
        val barBounds = ui.onNodeWithTag("dashboard_top_bar").assertIsDisplayed().getUnclippedBoundsInRoot()
        val titleBounds = titleNode.getUnclippedBoundsInRoot()
        assertTrue(
            "Dashboard title clipped outside bar bounds: title=$titleBounds bar=$barBounds",
            titleBounds.top >= barBounds.top && titleBounds.bottom <= barBounds.bottom && titleBounds.right <= barBounds.right
        )
        val badgeBounds = ui.onNodeWithTag("simulator_badge").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(titleBounds.bottom <= badgeBounds.top && barBounds.bottom <= badgeBounds.top)
    }

    @Test
    @Config(qualifiers = "vi-w780dp-h360dp-land-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun mapLandscape780AtDoubleScaleWithDiagnosticsNeverClipsTitleAndKeepsRasterFloor() {
        val vi = localizedContext("vi")
        val expectedTitle = vi.getString(R.string.local_map_viewer_title)
        val state = MapViewModel.mapToUiState(
            LocalMapRepositoryState(
                connectionState = LocalMapConnectionState.DISCONNECTED,
                sourceKind = LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY,
                supportsLiveLan = true,
                currentSnapshot = RasterSnapshot(2, 2, byteArrayOf(0, 1, 2, 3)),
                terminalReason = LocalMapTerminalReason.CONFIG_CHANGE_RECONNECT_REQUIRED,
                mapAgeMs = 42
            )
        ).copy(canStopLive = true)
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 2f)) {
                Box(Modifier.requiredSize(780.dp, 360.dp)) {
                    MapScreen(state, {}, {}, {}, {}, onOpenDiagnostics = {})
                }
            }
        }
        val titleNode = ui.onNodeWithText(expectedTitle).assertIsDisplayed()
        val titleResults = mutableListOf<TextLayoutResult>()
        titleNode.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(titleResults) }
        val titleLayout = titleResults.single()
        assertFalse(
            "V02 Map landscape 780x360 2.0x title clipped: size=${titleLayout.size}, " +
                "didOverflowHeight=${titleLayout.didOverflowHeight}, lines=${titleLayout.lineCount}",
            titleLayout.didOverflowHeight
        )
        val dockTop = ui.onNodeWithTag("source_state_dock").getUnclippedBoundsInRoot().top
        assertTrue(
            "Map title bottom (${titleNode.getUnclippedBoundsInRoot().bottom}) extends past dock top ($dockTop)",
            titleNode.getUnclippedBoundsInRoot().bottom <= dockTop
        )
        for (btnTag in listOf("btn_open_diagnostic_inspector", "btn_back_to_simulator")) {
            val btn = ui.onNodeWithTag(btnTag).assertIsDisplayed().assertIsEnabled()
            val b = btn.getUnclippedBoundsInRoot()
            assertTrue("$btnTag target too small: $b", (b.right - b.left) >= 48.dp && (b.bottom - b.top) >= 48.dp)
            assertTrue("$btnTag overlaps dock: $b vs dockTop=$dockTop", b.bottom <= dockTop)
        }
        val canvas = ui.onNodeWithTag("map_canvas").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("Map canvas height < 180dp: ${canvas.bottom - canvas.top}", (canvas.bottom - canvas.top) >= 180.dp)
        ui.onNodeWithTag("btn_live_stop").assertIsDisplayed().assertIsEnabled()
    }

    @Test
    @Config(qualifiers = "vi-w640dp-h320dp-land-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun mapLandscape640AtDoubleScaleWithDiagnosticsNeverClipsTitleAndKeepsRasterFloor() {
        val vi = localizedContext("vi")
        val expectedTitle = vi.getString(R.string.local_map_viewer_title)
        val state = MapViewModel.mapToUiState(
            LocalMapRepositoryState(
                connectionState = LocalMapConnectionState.STREAMING,
                sourceKind = LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY,
                supportsLiveLan = true,
                currentSnapshot = RasterSnapshot(2, 2, byteArrayOf(0, 1, 2, 3)),
                mapAgeMs = 15
            )
        ).copy(canStopLive = true)
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 2f)) {
                Box(Modifier.requiredSize(640.dp, 320.dp)) {
                    MapScreen(state, {}, {}, {}, {}, onOpenDiagnostics = {})
                }
            }
        }
        val titleNode = ui.onNodeWithText(expectedTitle).assertIsDisplayed()
        val titleResults = mutableListOf<TextLayoutResult>()
        titleNode.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(titleResults) }
        assertFalse(
            "Map landscape 640x320 2.0x title clipped: size=${titleResults.single().size}",
            titleResults.single().didOverflowHeight
        )
        val dockTop = ui.onNodeWithTag("source_state_dock").getUnclippedBoundsInRoot().top
        assertTrue(titleNode.getUnclippedBoundsInRoot().bottom <= dockTop)
        for (btnTag in listOf("btn_open_diagnostic_inspector", "btn_back_to_simulator")) {
            val btn = ui.onNodeWithTag(btnTag).assertIsDisplayed().assertIsEnabled()
            val b = btn.getUnclippedBoundsInRoot()
            assertTrue("$btnTag 640x320 target < 48dp: $b", (b.right - b.left) >= 48.dp && (b.bottom - b.top) >= 48.dp)
            assertTrue("$btnTag overlaps dock: $b vs dockTop=$dockTop", b.bottom <= dockTop)
        }
        val canvasRect = ui.onNodeWithTag("map_canvas").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue("Map canvas 640x320 height < 180dp: ${canvasRect.height}", canvasRect.height >= 180f)
        val stop = ui.onNodeWithTag("btn_live_stop").assertIsDisplayed().assertIsEnabled().getUnclippedBoundsInRoot()
        assertTrue("Stop 640x320 target < 48dp: $stop", (stop.right - stop.left) >= 48.dp && (stop.bottom - stop.top) >= 48.dp)
    }
}
