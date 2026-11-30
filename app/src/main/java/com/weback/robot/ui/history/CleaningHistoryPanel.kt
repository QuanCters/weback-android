package com.weback.robot.ui.history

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
import androidx.compose.ui.unit.dp
import com.weback.robot.domain.history.CleaningHistory
import com.weback.robot.domain.history.HistoryEntry
import com.weback.robot.domain.history.HistoryFixture
import com.weback.robot.domain.history.HistoryRecord

/** Place in the scrolling dashboard. Pass its stable selection key, never the editable robot name. */
@Composable
fun CleaningHistoryPanel(selectedDeviceId: String?, modifier: Modifier = Modifier) {
    key(selectedDeviceId) {
        var sample by remember { mutableStateOf(false) }
        val fixture = remember { sampleHistory() }
        Column(modifier.testTag("cleaning_history").padding(12.dp)) {
            Text("Cleaning history", style = MaterialTheme.typography.titleMedium)
            if (!sample) {
                Text(if (selectedDeviceId == null) "Select a device to view its history."
                    else "Cleaning history is not available for this device.")
                TextButton(onClick = { sample = true }) { Text("View sample history") }
            } else {
                Text("Source: in-memory fixture · Sample robot")
                val history = remember(fixture) { CleaningHistory("sample", fixture) }
                var state by remember(history) { mutableStateOf(history.state) }
                fun update(action: CleaningHistory.() -> Unit) {
                    history.action()
                    state = history.state
                }
                val detail = state.selected
                if (detail == null) {
                    if (state.rows.isEmpty()) Text("No cleaning runs on this page.")
                    for (record in state.rows) {
                        TextButton(onClick = { update { select(record.id) } }) {
                            Text("Run ${record.id} · ${record.startUtc?.toString() ?: "Start not available"}")
                        }
                    }
                    if (state.hasMore) TextButton(onClick = { update { more() } }) { Text("Load more runs") }
                } else {
                    HistoryDetails(detail)
                    TextButton(onClick = { update { requestRemoval() } }) { Text("Remove sample run") }
                    if (state.removalFailed) Text("Removal failed. The run is still displayed.")
                    TextButton(onClick = { update { select(null) } }) { Text("Back to runs") }
                    if (state.confirming) AlertDialog(
                        onDismissRequest = { update { cancelRemoval() } },
                        title = { Text("Remove sample run ${detail.id}?") },
                        confirmButton = { TextButton(onClick = { update { confirmRemoval() } }) { Text("Remove") } },
                        dismissButton = { TextButton(onClick = { update { cancelRemoval() } }) { Text("Cancel") } }
                    )
                }
                TextButton(onClick = { sample = false }) { Text("Close sample history") }
            }
        }
    }
}

@Composable
private fun HistoryDetails(record: HistoryRecord) {
    Text("Run ${record.id}", style = MaterialTheme.typography.titleSmall)
    Text("Start (UTC): ${record.startUtc ?: "Not available"}")
    Text("End (UTC): ${record.endUtc ?: "Not available"}")
    Text("Duration: ${record.seconds?.let { "$it s" } ?: "Not available"}")
    Text("Area: ${record.squareMetres?.let { "$it m²" } ?: "Not available"}")
    Text("Outcome: ${record.outcome?.name ?: "Unknown"}")
}

private fun sampleHistory() = HistoryFixture(listOf(
    listOf(HistoryEntry("sample", "A", start = "2026-01-01T10:00:00Z",
        end = "2026-01-01T10:12:00Z", seconds = 720, squareMetres = 14.5)),
    listOf(HistoryEntry("sample", "B", start = "2025-12-31T11:00:00Z"))
))
