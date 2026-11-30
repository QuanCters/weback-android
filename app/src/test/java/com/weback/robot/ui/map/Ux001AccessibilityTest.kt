package com.weback.robot.ui.map

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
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
import androidx.compose.ui.unit.dp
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
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class Ux001AccessibilityTest {
    @get:Rule val ui = createComposeRule()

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
            val count = opens
            slot.performTouchInput { click() }
            ui.runOnIdle { assertEquals(count, opens); available = true }
            slot.assertDoesNotExist()
            entry.assertIsDisplayed().assertIsEnabled().performClick()
            ui.runOnIdle { assertEquals(count + 1, opens) }
        }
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
