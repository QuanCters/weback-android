package com.weback.robot.ui.history

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.weback.robot.R
import com.weback.robot.domain.history.CleaningHistory
import com.weback.robot.domain.history.HistoryEntry
import com.weback.robot.domain.history.HistoryFixture
import com.weback.robot.domain.history.HistoryOutcome
import com.weback.robot.domain.history.HistoryRecord

/** Place in the scrolling dashboard. Pass its stable selection key, never the editable robot name. */
@Composable
fun CleaningHistoryPanel(selectedDeviceId: String?, modifier: Modifier = Modifier, handleBack: Boolean = true) {
    key(selectedDeviceId) {
        var sample by remember { mutableStateOf(false) }
        val fixture = remember { sampleHistory() }
        Column(modifier.testTag("cleaning_history").padding(12.dp)) {
            Text(stringResource(R.string.history_title), style = MaterialTheme.typography.titleMedium)
            if (!sample) {
                Text(stringResource(if (selectedDeviceId == null) R.string.history_no_device else R.string.history_unavailable))
                TextButton(onClick = { sample = true }) { Text(stringResource(R.string.history_open_sample)) }
            } else {
                Text(stringResource(R.string.history_source))
                val history = remember(fixture) { CleaningHistory("sample", fixture) }
                var state by remember(history) { mutableStateOf(history.state) }
                fun update(action: CleaningHistory.() -> Unit) {
                    history.action()
                    state = history.state
                }
                val detail = state.selected
                BackHandler(enabled = handleBack) {
                    when {
                        state.confirming -> update { cancelRemoval() }
                        detail != null -> update { select(null) }
                        else -> sample = false
                    }
                }
                if (detail == null) {
                    if (state.rows.isEmpty()) Text(stringResource(R.string.history_empty))
                    for (record in state.rows) {
                        TextButton(onClick = { update { select(record.id) } }) {
                            val start = record.startUtc?.toString() ?: stringResource(R.string.history_no_start)
                            Text(stringResource(R.string.history_run_row, record.id, start))
                        }
                    }
                    if (state.hasMore) TextButton(onClick = { update { more() } }) { Text(stringResource(R.string.history_load_more)) }
                } else {
                    HistoryDetails(detail)
                    TextButton(onClick = { update { requestRemoval() } }) { Text(stringResource(R.string.history_request_removal)) }
                    if (state.removalFailed) Text(stringResource(R.string.history_removal_failed))
                    TextButton(onClick = { update { select(null) } }) { Text(stringResource(R.string.history_back_to_runs)) }
                    if (state.confirming) AlertDialog(
                        onDismissRequest = { update { cancelRemoval() } },
                        title = { Text(stringResource(R.string.history_confirm_removal, detail.id)) },
                        confirmButton = { TextButton(onClick = { update { confirmRemoval() } }) { Text(stringResource(R.string.history_remove)) } },
                        dismissButton = { TextButton(onClick = { update { cancelRemoval() } }) { Text(stringResource(R.string.history_cancel)) } }
                    )
                }
                TextButton(onClick = { sample = false }) { Text(stringResource(R.string.history_close_sample)) }
            }
        }
    }
}

@Composable
private fun HistoryDetails(record: HistoryRecord) {
    val unavailable = stringResource(R.string.history_missing)
    val duration = record.seconds?.let { stringResource(R.string.history_seconds, it) } ?: unavailable
    val area = record.squareMetres?.let { stringResource(R.string.history_square_metres, it.toString()) } ?: unavailable
    val outcome = when (record.outcome) {
        HistoryOutcome.Completed -> R.string.history_completed
        HistoryOutcome.Interrupted -> R.string.history_interrupted
        null -> R.string.history_unknown
    }
    Text(stringResource(R.string.history_run, record.id), style = MaterialTheme.typography.titleSmall)
    Text(stringResource(R.string.history_start, record.startUtc?.toString() ?: unavailable))
    Text(stringResource(R.string.history_end, record.endUtc?.toString() ?: unavailable))
    Text(stringResource(R.string.history_duration, duration))
    Text(stringResource(R.string.history_area, area))
    Text(stringResource(R.string.history_outcome, stringResource(outcome)))
}

private fun sampleHistory() = HistoryFixture(listOf(
    listOf(HistoryEntry("sample", "A", start = "2026-01-01T10:00:00Z",
        end = "2026-01-01T10:12:00Z", seconds = 720, squareMetres = 14.5)),
    listOf(HistoryEntry("sample", "B", start = "2025-12-31T11:00:00Z"))
))
