package com.weback.robot.app.local.diagnostics

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.test.core.app.ApplicationProvider
import java.security.MessageDigest
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.app.local.*
import com.weback.robot.core.MonotonicClock
import com.weback.robot.protocol.local.*
import com.weback.robot.protocol.local.codec.HoslamTestFixtures
import com.weback.robot.testutils.TestDispatcherProvider
import com.weback.robot.ui.map.DiagnosticInspectorScreen
import com.weback.robot.ui.map.DiagnosticInspectorViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@OptIn(ExperimentalCoroutinesApi::class)
class DiagnosticInspectorSensitiveDataExclusionTest {
    @get:Rule val ui = createComposeRule()
    private val probes = listOf("192.168.51.42", "10.0.0.7:9999", "ab:bc:cd:de:ef",
        "SSID_TEST_GARAGE", "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJUZXN0In0.TEST", "password=fixture_only_123",
        "2001:db8:1::cafe", "秘密_診断_δοκιμή", "java.io.IOException: fixture-private-detail-927")
    private val scheduler = TestCoroutineScheduler()
    private val events = MutableSharedFlow<LocalTelemetryEvent>(extraBufferCapacity = 8)
    private var elapsed = 1000L
    private val seenStates = mutableSetOf<LocalMapConnectionState>()
    private val seenReasons = mutableSetOf<LocalMapTerminalReason>()

    @Test fun everyStateAndTerminalRejectsSessionInputProbesInUiAndExport() {
        val logger = LocalDiagnosticLogger()
        // Even a substituted reader returning malformed strings cannot transmit them to either surface.
        val sink = object : LocalDiagnosticSink by logger {
            override fun snapshotEntries() = logger.snapshotEntries().takeLast(1) + probes
        }
        val source = object : LocalTelemetryStreamSource {
            override val sourceKind = LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY
            override fun openStream() = events
            override fun close() = Unit
        }
        LocalMapRepository(source, TestDispatcherProvider(StandardTestDispatcher(scheduler)),
            MonotonicClock { elapsed }, sink).use { repo ->
            val inspector = DiagnosticInspectorViewModel(repo)
            val root = ApplicationProvider.getApplicationContext<Context>().dataDir
            fun sandboxFiles() = root.walkTopDown().filter { it.isFile }.associate { file ->
                file.relativeTo(root).path to MessageDigest.getInstance("SHA-256").digest(file.readBytes()).toList()
            }
            val before = sandboxFiles()
            val writes = mutableListOf<String>()
            val clipboard = object : ClipboardManager {
                override fun setText(annotatedString: AnnotatedString) { writes.add(annotatedString.text) }
                override fun getText(): AnnotatedString? = null
            }
            ui.setContent {
                CompositionLocalProvider(LocalClipboardManager provides clipboard) {
                    DiagnosticInspectorScreen(inspector) {}
                }
            }

            fun checkSurfaces() {
                val state = repo.state.value
                seenStates += state.connectionState
                seenReasons += state.terminalReason
                ui.onNodeWithTag("diagnostic_terminal_reason", useUnmergedTree = true)
                    .assertTextEquals(state.terminalReason.name)
                val history = inspector.historyFor(state.sessionGeneration)
                assertTrue(history.size <= 1)
                val rendered = StringBuilder()
                // Visit classification/counters, every retained history row, and the label input.
                for (index in 0..history.size + 1) {
                    ui.onNodeWithTag("diagnostic_history_list").performScrollToIndex(index)
                    for (node in ui.onAllNodes(SemanticsMatcher("all nodes") { true }, useUnmergedTree = true)
                        .fetchSemanticsNodes()) {
                        rendered.appendLine(node.config.getOrNull(SemanticsProperties.Text))
                        rendered.appendLine(node.config.getOrNull(SemanticsProperties.EditableText))
                        rendered.appendLine(node.config.getOrNull(SemanticsProperties.ContentDescription))
                    }
                }
                var copied: String? = null
                assertNull(inspector.copy(inspector.currentSummary(), true, null) { copied = it })
                assertTrue(checkNotNull(copied).contains("truncated=true"))
                for (probe in probes) {
                    assertFalse(probe in rendered)
                    assertFalse(probe in checkNotNull(copied))
                }
            }

            fun start() { repo.startSession(); scheduler.runCurrent() }
            fun event(e: LocalTelemetryEvent) { check(events.tryEmit(e)); scheduler.runCurrent() }
            fun connect() { start(); event(LocalTelemetryEvent.Connected()) }
            fun advance(ms: Long) { elapsed += ms; repo.refreshClock() }

            val pixels = probes.joinToString("|").encodeToByteArray()
            val map = LocalTelemetryEvent.BytesChunk(HoslamTestFixtures.buildMapFrameBytes(pixels.size.toLong(), 1, pixels))
            checkSurfaces()
            start(); checkSurfaces()
            event(LocalTelemetryEvent.Connected()); checkSurfaces()
            event(map); checkSurfaces()
            advance(10_001); checkSurfaces()
            event(LocalTelemetryEvent.EndOfStream); checkSurfaces()
            connect(); event(LocalTelemetryEvent.EndOfStream); checkSurfaces()
            connect(); event(map); advance(180_000); checkSurfaces()
            connect(); repo.onLifecycleBackground(); checkSurfaces()
            connect(); repo.onConfigurationChanged(); checkSurfaces()
            connect(); event(LocalTelemetryEvent.BytesChunk(pixels)); checkSurfaces()
            connect(); advance(30_000); checkSurfaces()
            connect(); event(LocalTelemetryEvent.BytesChunk(byteArrayOf(0x48))); advance(15_000); checkSurfaces()
            for (failure in LocalStreamFailureCode.entries) {
                connect(); event(LocalTelemetryEvent.StreamFailure(failure)); checkSurfaces()
            }
            connect(); repo.stopSession(); checkSurfaces()
            assertTrue(writes.isEmpty())
            for (tag in listOf("btn_diagnostic_copy_summary", "btn_diagnostic_export_details")) {
                ui.onNodeWithTag(tag).performClick()
                ui.waitForIdle()
                assertEquals(before, sandboxFiles())
            }
            assertEquals(2, writes.size)
            assertTrue(writes.all { it.startsWith("OBS001-EXPORT-V1\n") })
            for (probe in probes) assertTrue(writes.none { probe in it })
            assertEquals(LocalMapConnectionState.entries.toSet(), seenStates)
            assertEquals(LocalMapTerminalReason.entries.toSet(), seenReasons)
        }
    }
}
