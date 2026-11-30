package com.weback.robot.ui.map

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.app.local.LocalMapRepository
import com.weback.robot.core.MonotonicClock
import com.weback.robot.protocol.local.LocalTelemetryEvent
import com.weback.robot.protocol.local.LocalTelemetrySourceKind
import com.weback.robot.protocol.local.LocalTelemetryStreamSource
import com.weback.robot.protocol.local.codec.HoslamTestFixtures
import com.weback.robot.testutils.TestDispatcherProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@OptIn(ExperimentalCoroutinesApi::class)
class UncalibratedCleaningMetricsTest {
    @get:Rule val screen = createComposeRule()

    private val zoomPercent = Regex("""\bzoom\s*:\s*\d+(?:[.,]\d+)?\s*%""", RegexOption.IGNORE_CASE)
    private val value = """\d+(?:[.,]\d+)?"""
    private val unit = """(?:%|percent\b|m²|m\^?2\b|sq\.?\s*m\b|square\s+met(?:er|re)s?\b)"""
    private val cleaningEstimate = Regex(
        """$value\s*$unit|$unit\s*\)?\s*[:=]?\s*$value""",
        RegexOption.IGNORE_CASE
    )

    private fun showsEstimate(labels: List<String>): Boolean {
        val text = labels.joinToString(" ").map { if (it.isWhitespace()) ' ' else it }.joinToString("")
            .replace(zoomPercent, "")
        return cleaningEstimate.containsMatchIn(text)
    }

    @Test fun estimateCheckCoversSplitUnitsAndSpokenProgress() {
        for (labels in listOf(listOf("Area", "2.4", "m²"), listOf("4 square metres"),
            listOf("Cleaning progress", "34", "%"), listOf("Zoom: 125% | Cleaning 16 percent"))) {
            assertTrue(labels.toString(), showsEstimate(labels))
        }
        assertFalse(showsEstimate(listOf("Maps: 64", "Map Age: 1000 ms", "Zoom: 125%")))
    }

    private fun screenShowsEstimate(): Boolean {
        val nodes = screen.onAllNodes(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.Text) or
                SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription) or
                SemanticsMatcher.keyIsDefined(SemanticsProperties.StateDescription) or
                SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo),
            useUnmergedTree = true
        ).fetchSemanticsNodes()
        val visible = nodes.map { node ->
            node.config.getOrElse(SemanticsProperties.Text) { emptyList() }.map { it.text }
        }
        val spoken = nodes.map { node ->
            node.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }
        }
        val states = nodes.map { node ->
            listOfNotNull(node.config.getOrElseNullable(SemanticsProperties.StateDescription) { null })
        }
        val labelsByNode = nodes.indices.map { visible[it] + spoken[it] + states[it] }
        val labelStreams = listOf(visible.flatten(), spoken.flatten(), states.flatten(), labelsByNode.flatten())
        val determinate = nodes.any { node ->
            val progress = node.config.getOrElseNullable(SemanticsProperties.ProgressBarRangeInfo) { null }
            progress != null && progress != ProgressBarRangeInfo.Indeterminate
        }
        return determinate || labelsByNode.any(::showsEstimate) || labelStreams.any(::showsEstimate)
    }

    @Test fun detectsUnitsBeforeTheirValues() {
        assertTrue(showsEstimate(listOf("Cleaning area (m²):", "6")))
        assertTrue(showsEstimate(listOf("Cleaning progress (%): 34")))
    }

    @Test fun detectsAProgressValueSpokenWithItsNodeLabel() {
        screen.setContent {
            Box(Modifier.semantics {
                contentDescription = "Cleaning progress (%):"
                stateDescription = "34"
            })
        }
        assertTrue(screenShowsEstimate())
    }

    @Test fun visibleMetricAndValueStayAdjacentDespiteAnAccessibilityLabel() {
        screen.setContent {
            Column {
                Text("Cleaning progress (%):", Modifier.semantics { contentDescription = "Cleaning progress" })
                Text("34")
            }
        }
        assertTrue(screenShowsEstimate())
    }

    @Test fun handlesNonbreakingSpacingInMetricsAndViewportZoom() {
        assertTrue(showsEstimate(listOf("Cleaning area: 6\u00a0m²")))
        assertTrue(showsEstimate(listOf("Cleaning progress: 34\u202f%")))
        assertFalse(showsEstimate(listOf("Zoom: 125\u202f%")))
    }

    @Test fun detectsAReadingExposedOnlyAsAStateDescription() {
        screen.setContent { Box(Modifier.semantics { stateDescription = "Cleaning progress: 34%" }) }
        assertTrue(screenShowsEstimate())
    }

    @Test fun detectsDeterminateProgressWithoutVisibleText() {
        screen.setContent { Box(Modifier.semantics { progressBarRangeInfo = ProgressBarRangeInfo(.34f, 0f..1f) }) }
        assertTrue(screenShowsEstimate())
    }

    @Test fun sixtyFourUncalibratedMapsNeverRenderCleaningAreaOrProgress() {
        val scheduler = TestCoroutineScheduler()
        val dispatcher = StandardTestDispatcher(scheduler)
        val dispatchers = TestDispatcherProvider(dispatcher)
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        val events = MutableSharedFlow<LocalTelemetryEvent>(extraBufferCapacity = 1)
        val source = object : LocalTelemetryStreamSource {
            override val sourceKind = LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY
            override fun openStream() = events
            override fun close() = Unit
        }
        val repository = LocalMapRepository(source, dispatchers, MonotonicClock { scheduler.currentTime })
        val viewer = MapViewModel(repository, dispatchers, scope)
        try {
            screen.setContent { MapScreen(viewModel = viewer, onNavigateBack = {}) }
            repository.startSession()
            scheduler.runCurrent()
            assertTrue(events.tryEmit(LocalTelemetryEvent.Connected()))
            scheduler.runCurrent()
            for (count in 1..64) {
                scheduler.advanceTimeBy(1_000L)
                val pixels = ByteArray(6) { index -> (count + index).toByte() }
                val frame = HoslamTestFixtures.buildMapFrameBytes(3, 2, pixels)
                assertTrue(events.tryEmit(LocalTelemetryEvent.BytesChunk(frame)))
                scheduler.runCurrent()
                screen.onNodeWithTag("local_map_counters_label")
                    .assertTextEquals("Maps: $count | Aux: 0 | Trajectory (opaque counts only): 0")
                assertFalse("Cleaning estimate after map $count", screenShowsEstimate())
            }
        } finally {
            repository.close()
            scope.cancel()
            scheduler.runCurrent()
        }
    }
}
