package com.weback.robot.ui.map

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.os.Bundle
import android.view.View
import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.app.local.LocalMapConnectionState
import com.weback.robot.app.local.LocalMapRepository
import com.weback.robot.app.local.LocalMapRepositoryState
import com.weback.robot.core.MonotonicClock
import com.weback.robot.protocol.local.SyntheticReplayTelemetrySource
import com.weback.robot.protocol.local.codec.HoslamTestFixtures
import com.weback.robot.testutils.TestDispatcherProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
class Ux001AccessibilityTest {
    @get:Rule val ui = createComposeRule()

    private val liveState = MapViewModel.mapToUiState(LocalMapRepositoryState(
        sourceKind = com.weback.robot.protocol.local.LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY,
        connectionState = LocalMapConnectionState.STREAMING,
        currentSnapshot = com.weback.robot.domain.map.RasterSnapshot(2, 3, byteArrayOf(0, 1, 2, 3, 4, 5)),
        mapCount = 7, auxCount = 2, trajectoryCount = 3, mapAgeMs = 417
    )).copy(supportsLiveLan = true)

    @Test fun onlyTheConnectionLabelAnnouncesPoliteUpdates() {
        ui.setContent { MapScreen(liveState, {}, {}, {}, {}) }
        assertSingleLiveRegion()
        ui.onNodeWithTag("local_map_state_label", useUnmergedTree = true)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
    }

    private fun assertSingleLiveRegion() {
        ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion), useUnmergedTree = true)
            .assertCountEquals(1)
    }

    @Test fun aSecondAnnouncementRegionFailsTheSingleRegionOracle() {
        ui.setContent {
            Column {
                Text("Connection", Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                Text("Duplicate", Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
        }
        assertThrows(AssertionError::class.java) { assertSingleLiveRegion() }
    }

    @Test @Config(qualifiers = "w360dp-h780dp-port-mdpi")
    fun everyMapControlHasBothMinimumTouchDimensions() {
        var diagnostics by mutableStateOf(false)
        ui.setContent {
            MapScreen(liveState, {}, {}, {}, {}, onOpenDiagnostics = if (diagnostics) ({}) else null)
        }
        for (enabled in listOf(false, true)) {
            ui.runOnIdle { diagnostics = enabled }
            val nodes = ui.onAllNodes(hasClickAction() or
                SemanticsMatcher.keyIsDefined(SemanticsActions.SetText)).fetchSemanticsNodes()
            val entry = if (enabled) "btn_open_diagnostic_inspector" else "obs_diag_reserved_slot"
            val tags = nodes.map { it.config.getOrElse(SemanticsProperties.TestTag) { "" } }
            assertTrue("Missing map interaction surface: $tags",
                tags.containsAll(listOf(entry, "btn_live_stop", "checkbox_live_confirm", "input_live_target_ip")))
            for (node in nodes) {
                val size = node.size
                assertTrue("Touch surface ${node.config} measures $size at mdpi",
                    size.width >= 48 && size.height >= 48)
            }
        }
    }

    @Test fun consentCheckboxExposesOneLabelAndItsCheckedState() {
        var checked by mutableStateOf(false)
        ui.setContent {
            MapScreen(liveState.copy(isTargetConfirmed = checked), {}, {}, {}, {},
                onToggleTargetConfirmed = { checked = it })
        }
        val label = "Confirm manual RFC1918 read-only observation on port 9999"
        val checkbox = ui.onNodeWithTag("checkbox_live_confirm")
        checkbox.performScrollTo().assertIsDisplayed().assertTextEquals(label).assertIsOff().performClick()
        checkbox.assertTextEquals(label).assertIsOn()
        ui.onAllNodes(hasText(label)).assertCountEquals(1)
    }

    @Test fun allFourControlSectionTitlesAreHeadings() {
        ui.setContent { MapScreen(liveState, {}, {}, {}, {}) }
        val headings = ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading), useUnmergedTree = true)
            .fetchSemanticsNodes().map { it.config[SemanticsProperties.Text].single().text }
        assertEquals(4, headings.size)
        assertEquals(setOf("Local LAN Read-Only HOSLAM Stream (Fixed Port 9999)",
            "Synthetic Fixture Replay Controls", "Map Status Detail",
            "Unsupported Capabilities (Explicitly Disabled)"), headings.toSet())
    }

    @Test fun spokenSummaryRetainsFactsAndDiffersFromVisibleCopy() {
        ui.setContent { MapScreen(liveState, {}, {}, {}, {}) }
        val node = ui.onNodeWithTag("local_map_a11y_summary", useUnmergedTree = true).fetchSemanticsNode()
        val visible = node.config[SemanticsProperties.Text].single().text
        val spoken = node.config[SemanticsProperties.ContentDescription].single()
        assertEquals(liveState.accessibilitySummary, visible)
        assertTrue("Spoken summary duplicates visible text", spoken != visible)
        for (fact in listOf(liveState.sourceBadgeLabel, "STREAMING (LIVE)", liveState.acceptanceStatusLabel,
            "2x3", "417 ms", "Maps: 7", "Aux: 2", "Trajectory (opaque counts only): 3")) {
            assertTrue("Missing spoken fact: $fact", spoken.contains(fact))
        }
    }

    @Test @Config(qualifiers = "w360dp-h780dp-port-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun platformFocusOrderWithDiagnostics() = assertPlatformFocusOrder(inspectorAvailable = true)

    @Test @Config(qualifiers = "w360dp-h780dp-port-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun platformFocusOrderWithReservation() = assertPlatformFocusOrder(inspectorAvailable = false)

    @Test @Config(qualifiers = "w640dp-h320dp-land-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun enlargedLandscapeFocusOrderWithDiagnostics() = assertPlatformFocusOrder(true, 2f)

    @Test @Config(qualifiers = "w640dp-h320dp-land-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun enlargedLandscapeFocusOrderWithReservation() = assertPlatformFocusOrder(false, 2f)

    private fun assertPlatformFocusOrder(inspectorAvailable: Boolean, fontScale: Float = 1f) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = context.getSystemService(AccessibilityManager::class.java)
        shadowOf(manager).apply {
            setEnabledAccessibilityServiceList(listOf(AccessibilityServiceInfo()))
            setEnabled(true)
            setTouchExplorationEnabled(true)
        }
        lateinit var host: View
        ui.setContent {
            host = LocalView.current
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                MapScreen(liveState, {}, {}, {}, {}, onOpenDiagnostics = if (inspectorAvailable) ({}) else null)
            }
        }
        val tags = listOf("btn_back_to_simulator", "local_map_state_label", "btn_live_stop", "local_map_source_badge")
        val firstFour = tags.map { ui.onNodeWithTag(it).assertIsDisplayed().fetchSemanticsNode().id }
        val inspector = ui.onNodeWithTag(if (inspectorAvailable) "btn_open_diagnostic_inspector" else "obs_diag_reserved_slot")
            .assertIsDisplayed().fetchSemanticsNode().id
        ui.runOnIdle {
            val provider = requireNotNull(host.accessibilityNodeProvider)
            // Compose exports these links from the same maps it uses for platform traversalBefore/After.
            fun adjacent(id: Int, key: String): Int {
                val node = requireNotNull(provider.createAccessibilityNodeInfo(id)) { "Missing platform node $id on ${host.javaClass.simpleName}" }
                provider.addExtraDataToAccessibilityNodeInfo(id, node, key, Bundle())
                return node.extras.getInt(key, -1)
            }
            val before = "android.view.accessibility.extra.EXTRA_DATA_TEST_TRAVERSALBEFORE_VAL"
            val after = "android.view.accessibility.extra.EXTRA_DATA_TEST_TRAVERSALAFTER_VAL"
            assertEquals("Back must be first", -1, adjacent(firstFour.first(), after))
            val order = mutableSetOf<Int>()
            var current = firstFour.first()
            while (current != -1) {
                assertTrue("Accessibility traversal cycle at $current", order.add(current))
                current = adjacent(current, before)
            }
            assertEquals("Back, state, Stop and source must be consecutive", firstFour, order.take(4))
            assertTrue("Inspector must be reachable", inspector in order)
            if (!inspectorAvailable) assertEquals("Disabled inspector must be last", inspector, order.last())
        }
    }

    @Test fun onlyOneInspectorEntryExistsInEitherCompositionAcrossAllConnectionStates() {
        var available by mutableStateOf(false)
        var connection by mutableStateOf(LocalMapConnectionState.IDLE)
        var opens = 0
        ui.setContent {
            val model = MapViewModel.mapToUiState(LocalMapRepositoryState(connectionState = connection))
            val openInspector: (() -> Unit)? = if (available) ({ opens++ }) else null
            MapScreen(model, {}, {}, {}, {}, onOpenDiagnostics = openInspector)
        }
        val slot = ui.onNodeWithTag("obs_diag_reserved_slot")
        val entry = ui.onNodeWithTag("btn_open_diagnostic_inspector")
        for (state in LocalMapConnectionState.entries) {
            ui.runOnIdle { available = false; connection = state }
            slot.assertIsDisplayed().assertIsNotEnabled().assertHeightIsEqualTo(48.dp)
                .assertTextEquals("Diagnostics — PLANNED (OBS-001)")
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Not available"))
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.TraversalIndex, 1f))
                .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.LiveRegion))
            entry.assertDoesNotExist()
            assertReservationFollowsControls()
            val count = opens
            slot.performTouchInput { click() }
            ui.runOnIdle { assertEquals(count, opens); available = true }
            slot.assertDoesNotExist()
            entry.assertIsDisplayed().assertIsEnabled().performClick()
            ui.runOnIdle { assertEquals(count + 1, opens) }
        }
    }

    private fun assertReservationFollowsControls() {
        val slot = ui.onNodeWithTag("obs_diag_reserved_slot").fetchSemanticsNode()
        val controls = ui.onAllNodes(hasClickAction()).fetchSemanticsNodes().filter { it.id != slot.id }
        assertTrue("Expected at least one other control", controls.isNotEmpty())
        for (control in controls) {
            val index = control.config.getOrElse(SemanticsProperties.TraversalIndex) { 0f }
            assertTrue("Control has later traversal index", index <= slot.config[SemanticsProperties.TraversalIndex])
            val bounds = control.boundsInRoot
            if (!bounds.isEmpty) {
                assertTrue("Visible control follows the footer", bounds.bottom <= slot.boundsInRoot.top + 1f)
            }
        }
    }

    @Test fun orderOracleRejectsAControlBelowTheReservation() {
        ui.setContent {
            Column {
                Button(onClick = {}, enabled = false, modifier = Modifier.testTag("obs_diag_reserved_slot")
                    .semantics { traversalIndex = 1f }) { Text("Reserved") }
                Button(onClick = {}) { Text("Later control") }
            }
        }
        assertThrows(AssertionError::class.java) { assertReservationFollowsControls() }
    }

    @Test @Config(qualifiers = "w320dp-h640dp-port-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun narrowLargeTextReservationFitsOneLineAndFollowsAllControls() {
        val state = MapViewModel.mapToUiState(LocalMapRepositoryState())
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 2f)) {
                MapScreen(state, {}, {}, {}, {})
            }
        }
        assertReservationFollowsControls()
        val slot = ui.onNodeWithTag("obs_diag_reserved_slot")
        val layouts = mutableListOf<TextLayoutResult>()
        slot.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val label = layouts.single()
        assertEquals(1, label.lineCount)
        assertTrue("Label clipped inside its one-line bounds",
            !label.hasVisualOverflow || label.isLineEllipsized(0))
        slot.assertTextEquals("Diagnostics — PLANNED (OBS-001)").assertHeightIsEqualTo(48.dp)
    }

    @Test fun composingAndTappingTheReservationLeavesSessionAndHistoryIntact() {
        val scheduler = TestCoroutineScheduler()
        val dispatcher = StandardTestDispatcher(scheduler)
        val dispatchers = TestDispatcherProvider(dispatcher)
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        var fixtureReads = 0
        val source = SyntheticReplayTelemetrySource(
            fixtureBytesProvider = {
                fixtureReads++
                HoslamTestFixtures.loadResourceBytes("valid_mixed.bin")
            },
            expectedSha256Hex = null,
            ioDispatcher = dispatcher
        )
        val repository = LocalMapRepository(source, dispatchers, MonotonicClock { 0L })
        try {
            val vm = MapViewModel(repository, dispatchers, scope)
            val initial = repository.state.value
            assertTrue(repository.diagnosticSink.snapshotEntries().isEmpty())
            ui.setContent { MapScreen(viewModel = vm, onNavigateBack = {}) }
            ui.onNodeWithTag("obs_diag_reserved_slot").assertIsDisplayed().performTouchInput { click() }
            scheduler.runCurrent()
            assertEquals(initial, repository.state.value)
            assertTrue(repository.diagnosticSink.snapshotEntries().isEmpty())
            assertEquals(0, fixtureReads)
            // A real operator action on the same screen must be observable through both oracles.
            ui.onNodeWithTag("btn_replay_play").performScrollTo().assertIsDisplayed().assertIsEnabled().performClick()
            scheduler.runCurrent()
            assertEquals(1, fixtureReads)
            assertTrue(repository.state.value.sessionGeneration > initial.sessionGeneration)
            assertTrue(repository.diagnosticSink.snapshotEntries().isNotEmpty())
        } finally {
            repository.close()
            scope.cancel()
        }
    }
}
