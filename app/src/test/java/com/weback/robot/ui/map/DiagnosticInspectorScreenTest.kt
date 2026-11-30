package com.weback.robot.ui.map

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.activity.ComponentActivity
import androidx.compose.ui.text.AnnotatedString
import com.weback.robot.protocol.local.SyntheticReplayTelemetrySource
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.lifecycle.Lifecycle
import com.weback.robot.protocol.local.LocalTelemetryEvent
import com.weback.robot.protocol.local.LocalTelemetrySourceKind
import com.weback.robot.protocol.local.LocalTelemetryStreamSource
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flow
import com.weback.robot.MainActivity
import com.weback.robot.WeBackApplication
import com.weback.robot.app.local.*
import com.weback.robot.app.local.diagnostics.DiagnosticSummary
import com.weback.robot.core.OfflineAppContainer
import com.weback.robot.protocol.local.LocalStreamFailureCode
import com.weback.robot.ui.theme.WeBackTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DiagnosticInspectorScreenTest {
    @get:Rule val ui = createComposeRule()

    @Test fun pinnedActionsAndDisclosuresStayReachableInBothTerminalStates() {
        var state by mutableStateOf(LocalMapRepositoryState(connectionState = LocalMapConnectionState.DISCONNECTED,
            terminalReason = LocalMapTerminalReason.REMOTE_EOF))
        val copies = mutableListOf<Boolean>()
        ui.setContent {
            WeBackTheme(dynamicColor = false) {
                DiagnosticInspectorScreen(DiagnosticSummary.from(state), emptyList(), {}) { _, details, _ ->
                    copies.add(details)
                    if (details) DiagnosticExportRejection.STALE_GENERATION else null
                }
            }
        }
        for (connection in listOf(LocalMapConnectionState.DISCONNECTED, LocalMapConnectionState.ERROR)) {
            ui.runOnIdle {
                state = if (connection == LocalMapConnectionState.ERROR) state.copy(connectionState = connection,
                    terminalReason = LocalMapTerminalReason.STREAM_IO_ERROR, streamErrorCode = LocalStreamFailureCode.IO_FAILURE)
                    else state
            }
            val copy = ui.onNodeWithTag("btn_diagnostic_export_details")
            copy.assertIsDisplayed().assert(!hasAnyAncestor(hasScrollAction()))
            ui.onNodeWithTag("diagnostic_state_label", useUnmergedTree = true).assertTextEquals(connection.name)
            val disclosure = ui.onNodeWithTag("diagnostic_disclosure")
            for (text in listOf("Memory-only.", "erased when the app's process ends.",
                    "Nothing is uploaded and no telemetry is collected.", "Nothing is written to disk.",
                    "Raw frames, map images, IP addresses, Wi-Fi names, and error messages are never captured.")) {
                disclosure.assertTextContains(text, substring = true)
            }
        }
        ui.onNodeWithTag("diagnostic_io_failure_notice").assertTextContains("IO_FAILURE does not identify a cause.", substring = true)
        ui.onNodeWithTag("diagnostic_counters_row_aux_count").assertTextContains("opaque counts only", substring = true)
        ui.onNodeWithTag("diagnostic_counters_row_traj_count").assertTextContains("opaque counts only", substring = true)
        ui.onNodeWithText("Frame counts (session-scoped)").assertExists()
        for (index in 0..1) {
            ui.onNodeWithTag("diagnostic_history_list").performScrollToIndex(index)
            for (word in listOf("pose", "heading", "freshness")) {
                val claim = hasText(word, substring = true, ignoreCase = true) or
                    hasContentDescription(word, substring = true, ignoreCase = true)
                ui.onAllNodes(claim, useUnmergedTree = true).assertCountEquals(0)
            }
        }
        assertTrue(copies.isEmpty())
        ui.onNodeWithTag("btn_diagnostic_copy_summary").performClick()
        ui.onNodeWithTag("btn_diagnostic_export_details").performClick()
        assertEquals(listOf(false, true), copies)
        ui.onNodeWithTag("diagnostic_stale_generation_notice").assertIsDisplayed()
        ui.onNodeWithTag("btn_diagnostic_copy_summary").assertIsNotEnabled()
    }
}

@RunWith(AndroidJUnit4::class)
class DiagnosticInspectorNavigationTest {
    @get:Rule val ui = createEmptyComposeRule()

    @Test fun backgroundOnInspectorRevokesIdleConsentAndNavigationPreservesAnActiveSession() {
        val app = ApplicationProvider.getApplicationContext<WeBackApplication>()
        val source = object : LocalTelemetryStreamSource {
            override val sourceKind = LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY
            override fun openStream() = flow {
                emit(LocalTelemetryEvent.Connected())
                awaitCancellation()
            }
            override fun close() = Unit
        }
        val offline = OfflineAppContainer(context = app, localStreamSourceOverride = source)
        app.replaceContainerForTesting(offline)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { activity ->
                ui.onNodeWithTag("btn_open_local_map").performScrollTo().performClick()
                ui.onNodeWithTag("input_live_target_ip").performScrollTo().performTextInput("10.0.0.42")
                val confirm = ui.onNodeWithTag("checkbox_live_confirm")
                val connect = ui.onNodeWithTag("btn_live_connect")
                confirm.performScrollTo().performClick()
                connect.assertIsEnabled()
                val diagnostics = ui.onNodeWithTag("btn_open_diagnostic_inspector")
                diagnostics.performClick()
                ui.onNodeWithTag("diagnostic_inspector_screen").assertIsDisplayed()
                confirm.assertDoesNotExist()
                activity.onActivity {
                    val model = androidx.lifecycle.ViewModelProvider(it)[MapViewModel::class.java]
                    assertTrue(model.uiState.value.isTargetConfirmed)
                }
                activity.moveToState(Lifecycle.State.CREATED)
                activity.moveToState(Lifecycle.State.RESUMED)
                ui.onNodeWithText("Back to Map").performClick()
                connect.assertIsNotEnabled()
                confirm.performScrollTo().performClick()
                // Drive a real repository generation with the injected, in-process stream.
                offline.localMapRepository.startSession()
                ui.waitUntil(5000) { offline.localMapRepository.state.value.connectionState ==
                    LocalMapConnectionState.WAITING_FOR_MAP }
                val before = offline.localMapRepository.state.value
                diagnostics.performClick()
                ui.onNodeWithTag("diagnostic_terminal_reason", useUnmergedTree = true).assertTextEquals("NONE")
                ui.onNodeWithText("Back to Map").performClick()
                val after = offline.localMapRepository.state.value
                assertEquals(before.sessionGeneration, after.sessionGeneration)
                assertEquals(LocalMapConnectionState.WAITING_FOR_MAP, after.connectionState)
                assertEquals(LocalMapTerminalReason.NONE, after.terminalReason)
            }
        } finally {
            app.replaceContainerForTesting(com.weback.robot.core.VariantAppContainerFactory.create(app))
        }
    }

    @Test fun mapEntrySurvivesRecreationAndBackReturnsToTheSameSession() {
        val app = ApplicationProvider.getApplicationContext<WeBackApplication>()
        val offline = OfflineAppContainer(context = app)
        app.replaceContainerForTesting(offline)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { activity ->
                ui.onNodeWithTag("btn_open_local_map").performScrollTo().performClick()
                val before = offline.localMapRepository.state.value
                ui.onNodeWithTag("btn_open_diagnostic_inspector").assertIsDisplayed().performClick()
                ui.onNodeWithTag("diagnostic_inspector_screen").assertIsDisplayed()
                activity.recreate()
                ui.onNodeWithTag("btn_diagnostic_copy_summary").assertIsDisplayed()
                activity.onActivity { it.onBackPressedDispatcher.onBackPressed() }
                ui.onNodeWithTag("btn_open_diagnostic_inspector").assertIsDisplayed()
                assertEquals(before, offline.localMapRepository.state.value)
            }
        } finally {
            app.replaceContainerForTesting(com.weback.robot.core.VariantAppContainerFactory.create(app))
        }
    }
}

@RunWith(AndroidJUnit4::class)
class DiagnosticClipboardDeliveryTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()

    @Test fun onlyTheTwoExplicitActionsWriteTheirExactPayloadToTheClipboard() {
        val writes = mutableListOf<String>()
        val clipboard = object : ClipboardManager {
            override fun setText(annotatedString: AnnotatedString) {
                writes.add(annotatedString.text)
            }
            override fun getText(): AnnotatedString? = null
        }
        val logger = LocalDiagnosticLogger()
        val source = SyntheticReplayTelemetrySource(fixtureBytesProvider = { byteArrayOf() })
        LocalMapRepository(source, diagnosticLogger = logger).use { repo ->
            for (i in 1..260) logger.log(LocalDiagnosticEvent(LocalDiagnosticCategory.MAP_DECODED,
                LocalMapConnectionState.STREAMING, generationId = 0, mapCount = i.toLong()))
            val vm = DiagnosticInspectorViewModel(repo)
            ui.setContent {
                CompositionLocalProvider(LocalClipboardManager provides clipboard) {
                    DiagnosticInspectorScreen(vm) {}
                }
            }
            ui.onNodeWithTag("btn_diagnostic_copy_summary").assertIsDisplayed()
            ui.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
            ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
            ui.onNodeWithText("A copy on the system clipboard can outlive the app and may be readable by other apps.")
                .assertIsDisplayed()
            assertTrue(writes.isEmpty())
            val header = """
                OBS001-EXPORT-V1
                source_kind=SYNTHETIC_REPLAY
                connection_state=IDLE
                terminal_reason=NONE
                codec_error_code=NONE
                stream_error_code=NULL
                session_generation=0
                map_count=0
                aux_count=0
                traj_count=0
                last_frame_width=NULL
                last_frame_height=NULL
                session_elapsed_ms=0
                history_begin
            """.trimIndent()
            val footer = "history_end\ntruncated=false"
            ui.onNodeWithTag("btn_diagnostic_copy_summary").performClick()
            assertEquals(listOf("$header\n$footer"), writes)
            val rows = (61..260).joinToString("\n") { "cat=MAP_DECODED state=STREAMING gen=0 t=0 map=$it aux=0 traj=0" }
            ui.onNodeWithTag("btn_diagnostic_export_details").performClick()
            assertEquals(listOf("$header\n$footer", "$header\n$rows\n$footer"), writes)
        }
    }
}
