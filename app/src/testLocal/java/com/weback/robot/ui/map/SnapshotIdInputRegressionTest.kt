package com.weback.robot.ui.map

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.text.TextRange
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.app.local.LocalMapConnectionState
import com.weback.robot.app.local.LocalMapRepository
import com.weback.robot.app.local.SyntheticReplayPlaybackState
import com.weback.robot.core.MonotonicClock
import com.weback.robot.protocol.local.LocalTelemetryEvent
import com.weback.robot.protocol.local.LocalTelemetrySourceKind
import com.weback.robot.protocol.local.LocalTelemetryStreamSource
import com.weback.robot.testutils.TestDispatcherProvider
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardOpenOption

/**
 * One host-only differential oracle. A/ A-middle use the actual production MapScreen with
 * synchronous test-owned String feedback. B/ B-middle use the actual MapViewModel and uiState.
 * Every next edit starts settled; B holds its injected collector for just the current edit,
 * records pre-drain lag, and then drains it explicitly. Pre-drain lag is not semantic RED.
 * A host result does not establish the cause or repair of the retained phone/ADB mismatch.
 */
@OptIn(ExperimentalCoroutinesApi::class, ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class SnapshotIdInputRegressionTest {
    @get:Rule
    val compose = createComposeRule()

    private data class EditorObservation(val text: String?, val selection: TextRange?)

    private class NoopSource : LocalTelemetryStreamSource {
        var opens = 0
            private set
        override val sourceKind = LocalTelemetrySourceKind.SYNTHETIC_REPLAY
        override fun openStream(): Flow<LocalTelemetryEvent> {
            opens++ // Count invocation, even if a returned flow is never collected.
            return flow { awaitCancellation() }
        }
        override fun close() = Unit
    }

    private class ViewModelFixture {
        val scheduler = TestCoroutineScheduler()
        private val dispatcher = StandardTestDispatcher(scheduler)
        private val dispatchers = TestDispatcherProvider(dispatcher)
        val source = NoopSource()
        val job = SupervisorJob()
        val asynchronousFailures = mutableListOf<Throwable>()
        private val scope = CoroutineScope(job + dispatcher + CoroutineExceptionHandler { _, error ->
            asynchronousFailures += error
        })
        val repository = LocalMapRepository(source, dispatchers, MonotonicClock { scheduler.currentTime })
        lateinit var viewModel: MapViewModel

        fun start() {
            viewModel = MapViewModel(repository, dispatchers, scope)
            scheduler.runCurrent() // Subscribe the real combine collector before any edit.
            rethrowAsynchronousFailure()
        }

        fun drain() {
            scheduler.runCurrent()
            rethrowAsynchronousFailure()
        }

        fun rethrowAsynchronousFailure() {
            asynchronousFailures.firstOrNull()?.let { throw it }
        }
    }

    private class Scenario(val name: String, val fixture: ViewModelFixture? = null) {
        val directValue = mutableStateOf("")
        val callbacks = mutableListOf<String>()
        val forbiddenActions = linkedMapOf(
            "save" to 0, "load" to 0, "delete" to 0, "list" to 0, "clear" to 0,
            "play" to 0, "pause" to 0, "restart" to 0, "navigate" to 0, "consent" to 0
        )
        var pendingInput: String? = null
        fun mappedValue(): String = fixture?.viewModel?.uiState?.value?.saveSnapshotIdInput ?: directValue.value
        fun forbidden(action: String) {
            forbiddenActions[action] = requireNotNull(forbiddenActions[action]) + 1
        }
    }

    @Test
    fun preservesSequentialSnapshotIdEditsAcrossStateEchoAndViewModelMapping() {
        val trace = DiagnosticTrace()
        val active = mutableStateOf<Scenario?>(null)
        val scenarios = mutableListOf<Scenario>()
        val fixtures = mutableListOf<ViewModelFixture>()
        var originalFailure: Throwable? = null

        // Cleanup attempts cannot replace an earlier assertion/API/setup failure. Every failure
        // remains observable; if no primary failure exists, the first cleanup failure is primary.
        fun secondary(label: String, operation: () -> Unit) {
            try {
                operation()
            } catch (error: Throwable) {
                val previous = originalFailure
                if (previous == null) originalFailure = error
                else if (error !== previous) previous.addSuppressed(error)
                try {
                    trace.add("phase" to "secondary-failure", "operation" to label,
                        "type" to error.javaClass.name, "message" to error.message)
                } catch (traceError: Throwable) {
                    if (traceError !== error) originalFailure?.addSuppressed(traceError)
                }
            }
        }

        try {
            // Exactly one root for this Compose rule. A fresh key disposes editor/collector
            // state between legitimate fresh scenarios; it never injects an old mapped value.
            compose.setContent {
                active.value?.let { scenario ->
                    key(scenario.name) { ScenarioScreen(scenario, trace) }
                }
            }
            for (name in listOf("A", "A-middle", "B", "B-middle")) {
                val fixture = if (name.startsWith("B")) ViewModelFixture().also {
                    fixtures += it // Register cleanup before starting the ViewModel collector.
                    it.start()
                } else null
                val scenario = Scenario(name, fixture)
                scenarios += scenario
                compose.runOnIdle { active.value = scenario }
                compose.waitForIdle()
                val editor = compose.onNodeWithTag("input_saved_snapshot_id").performScrollTo()
                editor.performClick()
                val beforeInitialSelection = observe(editor)
                record(trace, scenario, "initial-before-selection", "SET_SELECTION(0,0)", beforeInitialSelection)
                editor.performTextInputSelection(TextRange(0, 0))
                val initial = observe(editor)
                record(trace, scenario, "initial-after-selection", "SET_SELECTION(0,0)", initial)
                assertEditor("", 0, initial)
                assertEquals("Initial mapped value", "", scenario.mappedValue())

                edit(scenario, editor, "D", "", 0, "D", 1, trace)
                edit(scenario, editor, "I", "D", 1, "DI", 2, trace)
                if (name.endsWith("middle")) {
                    val beforeMiddle = observe(editor)
                    record(trace, scenario, "before-middle-selection", "SET_SELECTION(1,1)", beforeMiddle)
                    assertEditor("DI", 2, beforeMiddle)
                    editor.performTextInputSelection(TextRange(1, 1))
                    val middle = observe(editor)
                    record(trace, scenario, "after-middle-selection", "SET_SELECTION(1,1)", middle)
                    assertEditor("DI", 1, middle)
                    // Deliberate middle insertion is a positive control, not a failure.
                    edit(scenario, editor, "R", "DI", 1, "DRI", 2, trace)
                } else {
                    edit(scenario, editor, "R", "DI", 2, "DIR", 3, trace)
                }
                assertZeroSideEffects(scenario, trace)
                compose.runOnIdle { active.value = null }
                compose.waitForIdle() // Dispose this editor and its Compose state collector.
            }
        } catch (error: Throwable) {
            originalFailure = error
            secondary("record-original-failure") {
                trace.add("phase" to "original-failure", "type" to error.javaClass.name,
                    "message" to error.message)
            }
        } finally {
            secondary("dispose-root-scenario") {
                compose.runOnIdle { active.value = null }
                compose.waitForIdle()
            }
            for (scenario in scenarios) {
                secondary("zero-side-effects-${scenario.name}") { assertZeroSideEffects(scenario, trace) }
            }
            for ((index, fixture) in fixtures.withIndex()) {
                secondary("cancel-viewmodel-$index") { fixture.job.cancel() }
                secondary("close-repository-$index") { fixture.repository.close() }
                secondary("drain-cancellation-$index") { fixture.drain() }
                secondary("verify-cleanup-$index") {
                    trace.add("phase" to "cleanup", "fixture" to index.toString(),
                        "opens" to fixture.source.opens.toString(), "jobCancelled" to fixture.job.isCancelled.toString())
                    assertEquals("No transport open, including cleanup", 0, fixture.source.opens)
                    assertTrue("Injected ViewModel scope cancelled", fixture.job.isCancelled)
                    assertTrue("No active child collector", fixture.job.children.none { it.isActive })
                    fixture.rethrowAsynchronousFailure()
                }
            }
            // Always replace the diagnostic file with this invocation's rows, including the
            // first failed observation. Any secondary I/O failure is suppressed on the original.
            secondary("write-fresh-diagnostic-trace") { trace.writeFresh() }
        }
        originalFailure?.let { throw it }
    }

    @Test
    fun preservesPendingSnapshotEditsAndReconcilesAcknowledgedExternalResets() {
        val parentValue = mutableStateOf("A")
        val callbacks = mutableListOf<String>()
        compose.setContent {
            MapScreen(
                uiState = directUiState(parentValue.value),
                onPlayOrResume = {},
                onPauseReplay = {},
                onRestartReplay = {},
                onNavigateBack = {},
                onSaveSnapshotIdChanged = { callbacks += it },
                onToggleSaveConsent = {},
                onSaveCurrentSnapshot = {},
                onLoadSavedSnapshot = {},
                onDeleteSavedSnapshot = {},
                onRefreshSavedSnapshots = {},
                onClearImportedSnapshot = {}
            )
        }

        val editor = compose.onNodeWithTag("input_saved_snapshot_id").performScrollTo()
        editor.performClick()
        editor.performTextInputSelection(TextRange(1, 1))
        val editCallbackStart = callbacks.size
        editor.performTextInput("D")
        assertEditor("AD", 2, observe(editor))
        assertEquals(listOf("AD"), callbacks.drop(editCallbackStart))

        val callbacksBeforeStaleReset = callbacks.size
        compose.runOnIdle { parentValue.value = "" }
        compose.waitForIdle()
        assertEditor("AD", 2, observe(editor))
        assertEquals(callbacksBeforeStaleReset, callbacks.size)

        val callbacksBeforeAcknowledgedEcho = callbacks.size
        compose.runOnIdle { parentValue.value = "AD" }
        compose.waitForIdle()
        assertEditor("AD", 2, observe(editor))
        assertEquals(callbacksBeforeAcknowledgedEcho, callbacks.size)

        val selectionCallbackStart = callbacks.size
        editor.performTextInputSelection(TextRange(1, 1))
        assertEditor("AD", 1, observe(editor))
        assertEquals(listOf("AD"), callbacks.drop(selectionCallbackStart))

        val callbacksBeforeExternalReset = callbacks.size
        compose.runOnIdle { parentValue.value = "" }
        compose.waitForIdle()
        assertEditor("", 0, observe(editor))
        assertEquals(callbacksBeforeExternalReset, callbacks.size)
    }

    @Composable
    private fun ScenarioScreen(scenario: Scenario, trace: DiagnosticTrace) {
        val fixture = scenario.fixture
        val state = if (fixture == null) {
            directUiState(scenario.directValue.value)
        } else {
            val mapped by fixture.viewModel.uiState.collectAsState()
            mapped
        }
        MapScreen(
            uiState = state,
            onPlayOrResume = { scenario.forbidden("play") },
            onPauseReplay = { scenario.forbidden("pause") },
            onRestartReplay = { scenario.forbidden("restart") },
            onNavigateBack = { scenario.forbidden("navigate") },
            onSaveSnapshotIdChanged = { value ->
                trace.add("arm" to scenario.name, "phase" to "callback-before-forward",
                    "input" to scenario.pendingInput, "callback" to value, "mapped" to scenario.mappedValue())
                scenario.callbacks += value
                if (fixture == null) scenario.directValue.value = value
                else fixture.viewModel.onSaveSnapshotIdChanged(value) // The original String, unchanged.
                trace.add("arm" to scenario.name, "phase" to "callback-after-forward",
                    "input" to scenario.pendingInput, "callback" to value, "mapped" to scenario.mappedValue())
            },
            onToggleSaveConsent = { scenario.forbidden("consent") },
            onSaveCurrentSnapshot = { scenario.forbidden("save") },
            onLoadSavedSnapshot = { scenario.forbidden("load") },
            onDeleteSavedSnapshot = { scenario.forbidden("delete") },
            onRefreshSavedSnapshots = { scenario.forbidden("list") },
            onClearImportedSnapshot = { scenario.forbidden("clear") }
        )
    }

    private fun edit(
        scenario: Scenario,
        editor: SemanticsNodeInteraction,
        input: String,
        expectedBefore: String,
        expectedBeforeCaret: Int,
        expectedAfter: String,
        expectedAfterCaret: Int,
        trace: DiagnosticTrace
    ) {
        val before = observe(editor)
        record(trace, scenario, "before-edit", input, before)
        assertEditor(expectedBefore, expectedBeforeCaret, before)
        assertEquals("Each next edit starts with settled mapping", expectedBefore, scenario.mappedValue())
        val callbackStart = scenario.callbacks.size
        scenario.pendingInput = input
        editor.performTextInput(input)
        val preDrain = observe(editor)
        record(trace, scenario, "pre-drain", input, preDrain)
        // In B the real collector is held only for the one edit just delivered. This old state
        // is recorded without asserting text or caret until the defined drain has completed.
        scenario.fixture?.drain()
        compose.waitForIdle()
        val afterDrain = observe(editor)
        record(trace, scenario, "post-drain", input, afterDrain)
        val callbacks = scenario.callbacks.drop(callbackStart)
        trace.add("arm" to scenario.name, "phase" to "callback-window",
            "input" to input, "count" to callbacks.size.toString(),
            "callbacks" to callbacks.joinToString(" | "))
        assertTrue("An actual editor callback must be observed", callbacks.isNotEmpty())
        for (callback in callbacks) assertEquals("Literal callback content", expectedAfter, callback)
        assertEquals("Actual mapped state after drain", expectedAfter, scenario.mappedValue())
        assertEditor(expectedAfter, expectedAfterCaret, afterDrain)
        scenario.pendingInput = null
    }

    private fun observe(editor: SemanticsNodeInteraction): EditorObservation {
        val configuration = editor.fetchSemanticsNode().config
        // No generic Text fallback: that property may describe the field's label, not its value.
        return EditorObservation(
            configuration.getOrNull(SemanticsProperties.EditableText)?.text,
            configuration.getOrNull(SemanticsProperties.TextSelectionRange)
        )
    }

    private fun assertEditor(expectedText: String, expectedCaret: Int, actual: EditorObservation) {
        checkNotNull(actual.text) { "EditableText missing: unsupported test observation, not semantic RED" }
        checkNotNull(actual.selection) { "TextSelectionRange missing: unsupported caret observation, not semantic RED" }
        assertEquals("Rendered EditableText", expectedText, actual.text)
        assertEquals("Independently observed caret", TextRange(expectedCaret, expectedCaret), actual.selection)
    }

    private fun record(
        trace: DiagnosticTrace,
        scenario: Scenario,
        phase: String,
        input: String,
        observed: EditorObservation
    ) {
        trace.add("arm" to scenario.name, "phase" to phase, "input" to input,
            "text" to observed.text, "selectionStart" to observed.selection?.start?.toString(),
            "selectionEnd" to observed.selection?.end?.toString(), "mapped" to scenario.mappedValue())
    }

    private fun assertZeroSideEffects(scenario: Scenario, trace: DiagnosticTrace) {
        for ((action, count) in scenario.forbiddenActions) {
            trace.add("arm" to scenario.name, "phase" to "side-effects", "action" to action, "count" to count.toString())
            assertEquals("No $action action in input-only test", 0, count)
        }
        scenario.fixture?.let { fixture ->
            trace.add("arm" to scenario.name, "phase" to "source-opens", "opens" to fixture.source.opens.toString())
            assertEquals("No transport opens in ${scenario.name}", 0, fixture.source.opens)
            assertEquals("Repository stays memory-only and idle", LocalMapConnectionState.IDLE,
                fixture.repository.state.value.connectionState)
            assertEquals("No raster admitted or persisted", null, fixture.repository.state.value.currentSnapshot)
            fixture.rethrowAsynchronousFailure()
        }
    }

    private fun directUiState(value: String): LocalMapUiState = LocalMapUiState(
        sourceKind = LocalTelemetrySourceKind.SYNTHETIC_REPLAY,
        sourceBadgeLabel = LocalTelemetrySourceKind.SYNTHETIC_REPLAY.displayLabel,
        connectionState = LocalMapConnectionState.IDLE,
        connectionStateLabel = "IDLE",
        replayState = SyntheticReplayPlaybackState.COMPLETED,
        acceptanceStatusLabel = "Synthetic replay",
        countersLabel = "Maps: 0 | Auxiliary: 0 | Trajectory: 0",
        ageLabel = "Age unavailable",
        errorDetailCode = "NONE",
        accessibilitySummary = "Synthetic replay",
        currentSnapshot = null,
        mapCount = 0L,
        auxCount = 0L,
        trajectoryCount = 0L,
        mapAgeMs = 0L,
        canPlayOrResume = false,
        canPauseReplay = false,
        canRestartReplay = false,
        saveSnapshotIdInput = value,
        saveConsentChecked = false,
        savedSnapshots = emptyList(),
        corruptSavedIds = emptyList(),
        storageStatusMessage = "",
        safUnavailableNotice = "",
        canSaveCurrentSnapshot = false,
        canLoadOrDeleteSaved = false,
        canClearImportedSnapshot = false
    )

    private class DiagnosticTrace {
        private val rows = mutableListOf<String>()

        fun add(vararg fields: Pair<String, String?>) {
            check(rows.size < 192) { "Diagnostic row limit exceeded (infrastructure NONPASS)" }
            val row = fields.joinToString(",", prefix = "{", postfix = "}") { (name, value) ->
                quote(name) + ":" + (value?.let { quote(it) } ?: "null")
            }
            rows += row
            println("WB023_SNAPSHOT_TRACE $row")
        }

        fun writeFresh() {
            val target = traceTarget() ?: return
            val content = rows.joinToString("\n", postfix = "\n")
            val bytes = content.toByteArray(Charsets.UTF_8)
            check(bytes.size <= 131_072) { "Diagnostic byte limit exceeded" }
            Files.newOutputStream(
                target.toPath(),
                StandardOpenOption.WRITE,
                StandardOpenOption.CREATE_NEW
            ).use { output -> output.write(bytes) }
        }

        private fun traceTarget(): File? {
            val rawTrace = System.getenv("WB023_SNAPSHOT_TRACE_PATH") ?: return null
            check(rawTrace.isNotBlank()) { "Blank snapshot diagnostic path" }
            val rawRoot = System.getenv("ALPHA_EVIDENCE_ROOT")
            check(!rawRoot.isNullOrBlank()) { "Missing approved evidence root" }
            fun hasTraversal(path: String): Boolean = path.replace('\\', '/').split('/').any { it == ".." }

            check(!hasTraversal(rawRoot)) { "Traversal in approved evidence root" }
            check(!hasTraversal(rawTrace)) { "Traversal in snapshot diagnostic path" }
            val sessionsRoot = File("/home/quan/workspace/project/weback-android/sessions")
                .toPath().toAbsolutePath().normalize()
            val sessionsRootResolved = sessionsRoot.toRealPath()
            val rootPath = File(rawRoot).toPath()
            check(rootPath.isAbsolute) { "Relative approved evidence root" }
            val normalizedRoot = rootPath.toAbsolutePath().normalize()
            check(normalizedRoot.startsWith(sessionsRoot)) { "Approved evidence root outside sessions root" }
            check(normalizedRoot.toFile().isDirectory) { "Approved evidence root is not an existing directory" }
            val resolvedRoot = normalizedRoot.toRealPath()
            check(resolvedRoot.startsWith(sessionsRootResolved)) { "Resolved evidence root outside sessions root" }

            val tracePath = File(rawTrace).toPath()
            check(tracePath.isAbsolute) { "Relative snapshot diagnostic path" }
            val normalizedTrace = tracePath.toAbsolutePath().normalize()
            check(normalizedTrace.fileName?.toString() == "snapshot-input-trace.jsonl") {
                "Wrong snapshot diagnostic filename"
            }
            val traceParent = requireNotNull(normalizedTrace.parent) { "Snapshot diagnostic path has no parent" }
            check(traceParent.toRealPath() == resolvedRoot) { "Snapshot diagnostic path is outside current evidence root" }
            return normalizedTrace.toFile()
        }

        private fun quote(value: String): String = buildString {
            append('"')
            val limited = value.take(2048)
            for (character in limited) {
                when (character) {
                    '"' -> append("\\\"")
                    '\\' -> append("\\\\")
                    '\b' -> append("\\b")
                    '\u000C' -> append("\\f")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    else -> if (character < ' ') {
                        append("\\u")
                        append(character.code.toString(16).padStart(4, '0'))
                    } else append(character)
                }
            }
            if (value.length > limited.length) append("<TRUNCATED length=${value.length}>")
            append('"')
        }
    }

}
