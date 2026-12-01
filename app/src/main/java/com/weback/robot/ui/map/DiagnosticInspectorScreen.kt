package com.weback.robot.ui.map

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.weback.robot.R
import com.weback.robot.app.local.LocalMapConnectionState
import com.weback.robot.app.local.diagnostics.DiagnosticSummary
import com.weback.robot.protocol.local.LocalStreamFailureCode

@Composable
fun DiagnosticInspectorScreen(viewModel: DiagnosticInspectorViewModel, onBack: () -> Unit) {
    val summary by viewModel.summaries.collectAsStateWithLifecycle(initialValue = viewModel.currentSummary())
    val clipboard = LocalClipboardManager.current
    DiagnosticInspectorScreen(summary, viewModel.historyFor(summary.sessionGeneration), onBack) { shown, details, label ->
        viewModel.copy(shown, details, label) { text -> clipboard.setText(AnnotatedString(text)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DiagnosticInspectorScreen(
    summary: DiagnosticSummary,
    history: List<String>,
    onBack: () -> Unit,
    copy: (DiagnosticSummary, Boolean, String?) -> DiagnosticExportRejection?
) {
    BackHandler(onBack = onBack)
    var label by remember(summary.sessionGeneration) { mutableStateOf("") }
    var rejected by remember { mutableStateOf(false) }
    val source = summary.sourceKind.displayLabel
    val connection = summary.connectionState.name
    val reason = summary.terminalReason.name

    val listState = rememberLazyListState()
    fun requestExport(details: Boolean) {
        if (copy(summary, details, label) != null) {
            rejected = true
            listState.requestScrollToItem(0)
        }
    }
    Surface(modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 12.dp)
            .testTag("diagnostic_inspector_screen")) {
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val clipboardNotice = stringResource(R.string.diagnostic_clipboard_notice)
                val disclosure = stringResource(R.string.diagnostic_disclosure_text)
                val style = MaterialTheme.typography.bodySmall
                val measurer = rememberTextMeasurer()
                val width = Constraints(maxWidth = constraints.maxWidth)
                val useActionColumn = maxWidth > maxHeight && measurer.measure(reason,
                    MaterialTheme.typography.headlineSmall, constraints = width).lineCount > 1
                val noticeHeight = measurer.measure(clipboardNotice, style, constraints = width).size.height +
                    measurer.measure(disclosure, style, constraints = width).size.height
                val minimumBody = with(LocalDensity.current) { 48.dp.roundToPx() }
                var controlsHeight by remember { mutableIntStateOf(-1) }
                val pinNotices = controlsHeight >= 0 &&
                    controlsHeight + noticeHeight + minimumBody <= constraints.maxHeight
                val notices: @Composable () -> Unit = {
                    Text(clipboardNotice, style = style)
                    Text(disclosure, Modifier.testTag("diagnostic_disclosure"), style = style)
                }
                Column(Modifier.fillMaxSize()) {
                    Column(Modifier.fillMaxWidth().testTag("diagnostic_header")) {
                        Column(Modifier.fillMaxWidth().onSizeChanged { controlsHeight = it.height }) {
                            val back: @Composable () -> Unit = { TextButton(onClick = onBack) { Text(stringResource(R.string.diagnostic_back)) } }
                            val title: @Composable () -> Unit = { Text(stringResource(R.string.diagnostic_title), style = MaterialTheme.typography.titleLarge) }
                            val facts: @Composable () -> Unit = {
                                val description = stringResource(
                                    R.string.diagnostic_spoken_summary, source, connection, reason,
                                    summary.mapCount, summary.sessionGeneration
                                )
                                FlowRow(Modifier.fillMaxWidth().semantics {
                                    contentDescription = description
                                }, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(source, Modifier.testTag("diagnostic_source_badge"))
                                    Text(connection, Modifier.testTag("diagnostic_state_label"))
                                }
                                Text(stringResource(R.string.diagnostic_terminal_heading), style = MaterialTheme.typography.labelMedium)
                                Text(reason, Modifier.testTag("diagnostic_terminal_reason"), style = MaterialTheme.typography.headlineSmall)
                            }
                            val copySummary: @Composable () -> Unit = {
                                Button(enabled = !rejected, onClick = { requestExport(false) },
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("btn_diagnostic_copy_summary")) {
                                    Text(stringResource(R.string.diagnostic_copy_summary))
                                }
                            }
                            val exportDetails: @Composable () -> Unit = {
                                OutlinedButton(enabled = !rejected, onClick = { requestExport(true) },
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("btn_diagnostic_export_details")) {
                                    Text(stringResource(R.string.diagnostic_export_details))
                                }
                            }
                            if (useActionColumn) {
                                // Give a long terminal code its own column so it can wrap alongside the actions.
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Column(Modifier.weight(1f)) { facts() }
                                    Column(Modifier.width(IntrinsicSize.Max)) {
                                        title()
                                        back()
                                        copySummary()
                                        exportDetails()
                                    }
                                }
                            } else {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                    back()
                                    title()
                                }
                                facts()
                                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    copySummary()
                                    exportDetails()
                                }
                            }
                        }
                        if (pinNotices) notices()
                    }
                    LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("diagnostic_history_list"), state = listState) {
                        if (rejected) item(key = "stale-generation") {
                            Text(stringResource(R.string.diagnostic_stale_notice),
                                Modifier.testTag("diagnostic_stale_generation_notice"))
                        }
                        if (!pinNotices) item(key = "notices") { notices() }
                        item(key = "fields") {
                            Text(stringResource(R.string.diagnostic_classification), style = MaterialTheme.typography.titleMedium)
                            DiagnosticField("classification", "connection_state", connection)
                            DiagnosticField("classification", "terminal_reason", reason)
                            DiagnosticField("classification", "codec_error_code", summary.codecErrorCode.name)
                            DiagnosticField("classification", "stream_error_code", summary.streamErrorCode?.name ?: "NULL")
                            if (summary.streamErrorCode == LocalStreamFailureCode.IO_FAILURE) {
                                Text(stringResource(R.string.diagnostic_io_notice), Modifier.testTag("diagnostic_io_failure_notice"))
                            }
                            Text(stringResource(R.string.diagnostic_session), style = MaterialTheme.typography.titleMedium)
                            DiagnosticField("session", "session_generation", summary.sessionGeneration.toString())
                            DiagnosticField("session", "session_elapsed_ms", summary.sessionElapsedMs.toString())
                            Text(stringResource(R.string.diagnostic_frame_counts), style = MaterialTheme.typography.titleMedium)
                            DiagnosticField("counters", "map_count", summary.mapCount.toString())
                            DiagnosticField("counters", "aux_count", stringResource(R.string.diagnostic_opaque_count, summary.auxCount))
                            DiagnosticField("counters", "traj_count", stringResource(R.string.diagnostic_opaque_count, summary.trajCount))
                            DiagnosticField("counters", "last_frame_width", summary.lastFrameWidth?.toString() ?: "NULL")
                            DiagnosticField("counters", "last_frame_height", summary.lastFrameHeight?.toString() ?: "NULL")
                            if (summary.connectionState == LocalMapConnectionState.IDLE) {
                                Text(stringResource(R.string.diagnostic_reset_notice), Modifier.testTag("diagnostic_counter_reset_notice"))
                            }
                            Text(stringResource(R.string.diagnostic_history), style = MaterialTheme.typography.titleMedium)
                        }
                        items(history) { Text(it, style = MaterialTheme.typography.bodySmall) }
                        item {
                            OutlinedTextField(value = label, onValueChange = { label = it.take(64) },
                                singleLine = true, label = { Text(stringResource(R.string.diagnostic_operator_label)) },
                                modifier = Modifier.fillMaxWidth().testTag("diagnostic_operator_label_input"))
                        }
                    }
                }
            }
            Text(stringResource(R.string.diagnostic_footer_text), Modifier.testTag("diagnostic_non_capability_footer"),
                style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun DiagnosticField(section: String, field: String, value: String) {
    Text("$field  $value", Modifier.testTag("diagnostic_${section}_row_$field")
        .semantics { contentDescription = "$field $value" })
}
