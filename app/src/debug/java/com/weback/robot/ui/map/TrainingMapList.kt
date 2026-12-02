package com.weback.robot.ui.map

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.weback.robot.R

internal data class TrainingMapRevision(val id: String, val revision: Long)

/** Owns only synthetic identity metadata for the lifetime of this viewer. */
internal class TrainingMapCatalog(initial: List<TrainingMapRevision>?) {
    class Removal internal constructor(val row: TrainingMapRevision)

    var rows by mutableStateOf<List<TrainingMapRevision>?>(null)
        private set
    var selected by mutableStateOf<TrainingMapRevision?>(null)
        private set
    var removal by mutableStateOf<Removal?>(null)
        private set

    init { replace(initial) }

    fun replace(incoming: List<TrainingMapRevision>?) {
        clearSelection()
        rows = incoming?.toList()?.takeIf { list ->
            list.all { it.id.isNotBlank() && it.revision >= 0 } && list.distinctBy { it.id }.size == list.size
        }
    }

    fun select(row: TrainingMapRevision) {
        if (rows?.contains(row) == true) {
            selected = row
            removal = null
        }
    }

    fun requestRemoval(row: TrainingMapRevision) {
        if (selected == row && rows?.contains(row) == true) removal = Removal(row)
    }

    fun finishRemoval(request: Removal, confirmed: Boolean) {
        if (request !== removal) return
        removal = null
        if (confirmed && selected == request.row) replace(rows?.minus(request.row))
    }

    fun clearSelection() {
        removal = null
        selected = null
    }
}

@Composable
internal fun TrainingMapList() {
    val catalog = remember { TrainingMapCatalog(listOf(TrainingMapRevision("M", 8))) }
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }) { Text(stringResource(R.string.training_maps_browse)) }
    if (open) {
        val request = catalog.removal
        fun dismiss() {
            if (request != null) catalog.finishRemoval(request, false)
            else {
                catalog.clearSelection()
                open = false
            }
        }
        AlertDialog(
            onDismissRequest = ::dismiss,
            title = { Text(stringResource(R.string.training_maps_title)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (request != null) {
                        Text(stringResource(R.string.training_maps_confirm, request.row.id, request.row.revision))
                    } else {
                        val rows = catalog.rows
                        when {
                            rows == null -> Text(stringResource(R.string.training_maps_unavailable))
                            rows.isEmpty() -> Text(stringResource(R.string.training_maps_empty))
                            else -> rows.forEach { row ->
                                TextButton(onClick = { catalog.select(row) }) {
                                    Text(stringResource(R.string.training_maps_row, row.id, row.revision))
                                }
                            }
                        }
                        catalog.selected?.let { row ->
                            OutlinedButton(onClick = { catalog.requestRemoval(row) }) {
                                Text(stringResource(R.string.training_maps_remove))
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (request != null) TextButton(onClick = { catalog.finishRemoval(request, true) }) {
                    Text(stringResource(R.string.training_maps_remove_action))
                }
            },
            dismissButton = {
                TextButton(onClick = ::dismiss) {
                    Text(stringResource(if (request == null) R.string.training_maps_close else R.string.training_maps_cancel))
                }
            }
        )
    }
}
