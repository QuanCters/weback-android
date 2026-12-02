package com.weback.robot.map.fixture

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.weback.robot.R
import com.weback.robot.domain.model.ControlAvailability
import com.weback.robot.protocol.SimulatorRobotTransport
import java.util.WeakHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private data class BoundarySession(val map: RegionMap, val editor: TrainingBoundaryEditor)
private val sessions = WeakHashMap<SimulatorRobotTransport, BoundarySession>()

private fun session(transport: SimulatorRobotTransport, map: RegionMap, currentMap: () -> RegionMap): BoundarySession =
    synchronized(sessions) {
        val old = sessions[transport]
        if (old != null && old.map == map) return@synchronized old
        old?.editor?.close()
        val scope = CoroutineScope(transport.simulatorLifetime + Dispatchers.Main.immediate)
        val stored = mutableMapOf(1 to TrainingBoundary(BoundaryShape.Wall, BoundaryCell(0, 0), BoundaryCell(2, 0)))
        var revision = 0L
        lateinit var editor: TrainingBoundaryEditor
        editor = TrainingBoundaryEditor(map, transport.commandSession, scope, currentMap) { request ->
            scope.launch {
                delay(250)
                val draft = request.draft
                if (currentMap() == map && draft.revision == revision) {
                    val changed = when (draft.change) {
                        BoundaryChange.Add -> stored.putIfAbsent(draft.slot, draft.geometry) == null
                        BoundaryChange.Update -> stored.replace(draft.slot, draft.geometry) != null
                        BoundaryChange.Remove -> stored.remove(draft.slot, draft.geometry)
                    }
                    if (changed) {
                        revision++
                        editor.report(request, revision, stored.toMap())
                    } else editor.report(request, revision + 1, null)
                }
            }
        }
        BoundarySession(map, editor).also { sessions[transport] = it }
    }

@Composable
internal fun TrainingBoundaryPanel(transport: SimulatorRobotTransport, currentMap: () -> RegionMap) {
    val map = currentMap()
    val editor = remember(transport, map) { session(transport, map, currentMap).editor }
    var open by rememberSaveable(map.scope.generation) { mutableStateOf(false) }
    TrainingDialogEntry(editor, R.string.training_boundaries, open) { open = true }
    if (open) BoundaryDialog(transport, editor, map) { open = false }
}

@Composable
private fun BoundaryDialog(transport: SimulatorRobotTransport, editor: TrainingBoundaryEditor, map: RegionMap, close: () -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val phase by lifecycle.currentStateFlow.collectAsState()
    val robot by transport.robotState.collectAsStateWithLifecycle()
    val admission by transport.commandSession.state.collectAsStateWithLifecycle()
    var mounted by remember { mutableStateOf(true) }
    DisposableEffect(Unit) { onDispose { mounted = false } }
    val state = editor.state.collectAsStateWithLifecycle().value
    val review = state.review
    val draft = state.draft
    val confirmed = state.confirmed
    val shownRevision = state.revision
    val ready = state.result != BoundaryResult.Pending && state.result != BoundaryResult.Uncertain
    fun edit(change: BoundaryChange, slot: Int, geometry: TrainingBoundary) {
        if (!mounted || !ready) return
        editor.edit(BoundaryDraft(change, slot, geometry, map.scope, shownRevision), state)
    }
    fun dismiss() {
        if (!mounted) return
        mounted = false
        editor.cancelReview(editor.state.value.review)
        close()
    }
    AlertDialog(onDismissRequest = ::dismiss, title = { Text(stringResource(R.string.training_boundaries)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.training_boundary_scope))
                Text(stringResource(R.string.training_boundary_count, confirmed.size))
                for ((slot, shape) in confirmed) {
                    Text(stringResource(R.string.training_boundary_confirmed, slot, stringResource(shape.shape.labelResource()),
                        shape.first.x, shape.first.y, shape.last.x, shape.last.y))
                    if (ready) key(editor, state.actionEpoch, slot) {
                        TextButton(onClick = { edit(BoundaryChange.Update, slot, shape) }) {
                            Text(stringResource(R.string.training_boundary_edit, slot))
                        }
                        TextButton(onClick = { edit(BoundaryChange.Remove, slot, shape) }) {
                            Text(stringResource(R.string.training_boundary_remove, slot))
                        }
                    }
                }
                val free = (1..4).firstOrNull { it !in confirmed }
                for (shape in BoundaryShape.entries) key(editor, state.actionEpoch, free, shape) {
                    OutlinedButton(enabled = map.calibration != null && ready && free != null, onClick = {
                        if (free != null) edit(BoundaryChange.Add, free, TrainingBoundary(shape, BoundaryCell(1, 2), BoundaryCell(4, 4)))
                    }) { Text(stringResource(if (shape == BoundaryShape.Wall) R.string.training_boundary_wall else R.string.training_boundary_zone)) }
                }
                if (draft != null) {
                    Text(stringResource(R.string.training_boundary_draft, draft.slot, map.target, draft.map.generation))
                    Text(stringResource(if (draft.geometry.shape == BoundaryShape.Wall)
                        R.string.training_boundary_draft_wall else R.string.training_boundary_draft_zone))
                    if (draft.change != BoundaryChange.Remove && ready) key(editor, state.actionEpoch) {
                        for (first in listOf(true, false)) {
                            val point = if (first) draft.geometry.first else draft.geometry.last
                            Text(stringResource(if (first) R.string.training_boundary_first else R.string.training_boundary_last,
                                point.x, point.y))
                            Row {
                                for ((label, step) in listOf("X−" to (-1 to 0), "X+" to (1 to 0), "Y−" to (0 to -1), "Y+" to (0 to 1))) {
                                    TextButton(onClick = {
                                        if (editor.state.value.draft === draft) {
                                            val next = BoundaryCell((point.x + step.first).coerceIn(0, map.scope.width - 1),
                                                (point.y + step.second).coerceIn(0, map.scope.height - 1))
                                            edit(draft.change, draft.slot, if (first) draft.geometry.copy(first = next) else draft.geometry.copy(last = next))
                                        }
                                    }) { Text(label) }
                                }
                            }
                        }
                    }
                    if (!editor.valid(draft)) Text(stringResource(R.string.training_boundary_invalid))
                    if (ready) key(editor, state.actionEpoch) {
                        TextButton(onClick = {
                            if (mounted) {
                                if (review == null) editor.reviewDraft(state) else editor.cancelReview(review)
                            }
                        }) {
                            Text(stringResource(if (review != null) R.string.training_boundary_cancel else R.string.training_boundary_review))
                        }
                    }
                }
                Text(stringResource(R.string.training_boundary_writes, state.writes))
                Text(stringResource(R.string.training_boundary_outcome, stringResource(state.result.labelResource())))
            }
        }, confirmButton = {
            if (review != null) key(review) {
                val shown = review.draft
                Button(enabled = ready && mounted && editor.valid(shown) && !admission.reserved &&
                    phase.isAtLeast(Lifecycle.State.RESUMED) && robot.hasCurrentStatus && ControlAvailability.from(robot, admission.command).canClean,
                    onClick = {
                        editor.confirm(shown) {
                            val current = transport.robotState.value
                            mounted && editor.state.value.review === review && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
                                current.hasCurrentStatus && ControlAvailability.from(current, transport.commandSession.state.value.command).canClean
                        }
                    }) { Text(stringResource(R.string.training_boundary_confirm, stringResource(shown.change.labelResource()), map.target)) }
            }
        }, dismissButton = { TextButton(onClick = ::dismiss) { Text(stringResource(R.string.training_boundary_close)) } })
}

private fun BoundaryShape.labelResource() = when (this) {
    BoundaryShape.Wall -> R.string.training_boundary_shape_wall
    BoundaryShape.Zone -> R.string.training_boundary_shape_zone
}

private fun BoundaryResult.labelResource() = when (this) {
    BoundaryResult.Editing -> R.string.training_boundary_editing
    BoundaryResult.Pending -> R.string.training_boundary_pending
    BoundaryResult.Confirmed -> R.string.training_boundary_confirmed_state
    BoundaryResult.Rejected -> R.string.training_boundary_rejected
    BoundaryResult.Uncertain -> R.string.training_boundary_uncertain
}

private fun BoundaryChange.labelResource() = when (this) {
    BoundaryChange.Add -> R.string.training_boundary_add
    BoundaryChange.Update -> R.string.training_boundary_update
    BoundaryChange.Remove -> R.string.training_boundary_remove_action
}
