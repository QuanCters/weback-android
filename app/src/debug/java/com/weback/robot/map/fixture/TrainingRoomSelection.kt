package com.weback.robot.map.fixture

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.weback.robot.R
import com.weback.robot.domain.model.ControlAvailability
import com.weback.robot.protocol.SimulatorCommandSession
import com.weback.robot.protocol.SimulatorRobotTransport
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** The packaged 8 × 8 fixture has two vertical regions, each four cells wide. */
internal data class TrainingRoomMap(val map: RegionMap, val ids: List<String>?) {
    fun accepts(rooms: List<String>): Boolean {
        val known = ids ?: return false
        return map.target.isNotBlank() && map.calibration?.project(map.scope, map.scope.origin) != null &&
            known.size == known.distinct().size && rooms.isNotEmpty() && rooms.size == rooms.distinct().size &&
            rooms.all { it in known }
    }
}

internal fun trainingRooms(map: RegionMap): TrainingRoomMap {
    val scope = map.scope
    val known = scope.model == "training" && scope.firmware == "v1" && scope.mapId == "A" &&
        scope.width == 8 && scope.height == 8
    return TrainingRoomMap(map, if (known) listOf("a", "b") else null)
}

internal class RoomPreview(val source: TrainingRoomMap, val rooms: List<String>)
internal data class TrainingRoomRequest(val id: Long, val target: String, val scope: SyntheticMapScope, val rooms: List<String>)

internal data class TrainingRoomState(
    val preview: RoomPreview? = null,
    val outcome: RegionOutcome = RegionOutcome.Editing,
    val writes: Int = 0
)

internal class TrainingRoomSelection(
    private val admission: SimulatorCommandSession,
    private val scope: CoroutineScope,
    private val source: () -> TrainingRoomMap,
    private val write: (TrainingRoomRequest, (TrainingRoomRequest) -> Unit) -> Unit
) {
    private val current = MutableStateFlow(TrainingRoomState())
    val state = current.asStateFlow()
    val preview get() = current.value.preview
    val outcome get() = current.value.outcome
    private var pending: TrainingRoomRequest? = null
    private var timer: Job? = null

    private var retired = false

    @Synchronized fun select(map: TrainingRoomMap, rooms: List<String>) {
        if (retired || !scope.isActive || pending != null || map != source()) return
        val selection = if (map.accepts(rooms)) RoomPreview(map, rooms.toList()) else null
        current.value = current.value.copy(preview = selection, outcome = RegionOutcome.Editing)
    }

    @Synchronized fun cancel() { current.value = current.value.copy(preview = null) }

    @Synchronized fun confirm(shown: RoomPreview, eligible: () -> Boolean) {
        fun current() = eligible() && !retired && scope.isActive && preview === shown && pending == null &&
            source().let { it == shown.source && it.accepts(shown.rooms) }
        if (!current()) return
        val id = admission.reserve(this) ?: return
        if (!current()) {
            admission.releaseReservation(this)
            return
        }
        val map = shown.source.map
        val request = TrainingRoomRequest(id, map.target, map.scope, shown.rooms)
        pending = request
        current.value = TrainingRoomState(outcome = RegionOutcome.Pending, writes = current.value.writes + 1)
        timer = scope.launch {
            delay(5_000)
            synchronized(this@TrainingRoomSelection) {
                if (pending === request) current.value = current.value.copy(outcome = RegionOutcome.Uncertain)
            }
        }
        write(request, ::report)
    }

    @Synchronized private fun report(report: TrainingRoomRequest) {
        val map = source()
        if (!scope.isActive || pending != report || report.scope != map.map.scope ||
            report.target != map.map.target || !map.accepts(report.rooms)) return
        pending = null
        timer?.cancel()
        admission.releaseReservation(this)
        current.value = current.value.copy(outcome = RegionOutcome.Confirmed)
    }

    @Synchronized fun retire() {
        retired = true
        current.value = current.value.copy(preview = null, outcome = if (pending != null) RegionOutcome.Uncertain else outcome)
        pending = null
        timer?.cancel()
        admission.releaseReservation(this)
    }
}

internal fun trainingRoomEditor(
    admission: SimulatorCommandSession,
    scope: CoroutineScope,
    currentMap: () -> RegionMap
): TrainingRoomSelection {
    fun source() = trainingRooms(currentMap())
    return TrainingRoomSelection(admission, scope, ::source) { request, report ->
        scope.launch {
            delay(250)
            val current = source()
            if (current.map.scope == request.scope && current.accepts(request.rooms)) report(request)
        }
    }
}

@Composable
internal fun TrainingRoomsPanel(transport: SimulatorRobotTransport, map: RegionMap, editor: TrainingRoomSelection) {
    var open by remember(editor) { mutableStateOf(false) }
    TrainingDialogEntry(editor, R.string.training_rooms, open) { open = true }
    if (open) TrainingRoomsDialog(transport, trainingRooms(map), editor) { open = false }
}

@Composable
private fun TrainingRoomsDialog(
    transport: SimulatorRobotTransport,
    map: TrainingRoomMap,
    editor: TrainingRoomSelection,
    dismiss: () -> Unit
) {
    var visible by remember { mutableStateOf(true) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val phase by lifecycle.currentStateFlow.collectAsState()
    val robot by transport.robotState.collectAsStateWithLifecycle()
    val admission by transport.commandSession.state.collectAsStateWithLifecycle()
    fun active() = visible && transport.simulatorLifetime.isActive && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
    fun close() {
        if (visible) { visible = false; editor.cancel(); dismiss() }
    }
    DisposableEffect(editor) { onDispose { visible = false; editor.cancel() } }
    val labels = mapOf("a" to stringResource(R.string.training_room_a), "b" to stringResource(R.string.training_room_b))
    val state by editor.state.collectAsStateWithLifecycle()
    val draft = state.preview
    val direction = LocalLayoutDirection.current
    val roomCoordinates = remember(map, direction) { mutableMapOf<String, LayoutCoordinates>() }
    fun select(id: String, toggle: Boolean) {
        if (!active()) return
        val selected = editor.preview?.rooms.orEmpty()
        val next = when {
            id !in selected -> selected + id
            toggle -> selected - id
            else -> return
        }
        editor.select(map, next)
    }
    AlertDialog(onDismissRequest = ::close, title = { Text(stringResource(R.string.training_rooms)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.training_room_target, map.map.target, map.map.scope.generation))
                if (map.ids == null || !map.accepts(map.ids)) Text(stringResource(R.string.training_room_unavailable))
                else Row(Modifier.fillMaxWidth().testTag("training_room_regions").pointerInput(map, direction) {
                    fun selectAt(position: Offset) {
                        val room = roomCoordinates.entries.firstOrNull { (_, button) ->
                            if (!button.isAttached) return@firstOrNull false
                            val row = button.parentLayoutCoordinates ?: return@firstOrNull false
                            row.localToWindow(position) in button.boundsInWindow()
                        } ?: return
                        select(room.key, toggle = false)
                    }
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var verticalSwipe = false
                        val start = awaitTouchSlopOrCancellation(down.id) { change, _ ->
                            val displacement = change.position - down.position
                            if (abs(displacement.y) >= abs(displacement.x)) verticalSwipe = true
                            if (!verticalSwipe) change.consume()
                        } ?: return@awaitEachGesture
                        selectAt(down.position)
                        selectAt(start.position)
                        drag(start.id) { change ->
                            selectAt(change.position)
                            change.consume()
                        }
                    }
                }) {
                    for (id in map.ids) {
                        OutlinedButton(
                            onClick = { select(id, toggle = true) },
                            modifier = Modifier.weight(1f).onGloballyPositioned { roomCoordinates[id] = it }
                        ) { Text(labels.getValue(id)) }
                    }
                }
                Text(stringResource(R.string.training_room_writes, state.writes))
                val status = when (state.outcome) {
                    RegionOutcome.Editing -> null
                    RegionOutcome.Pending -> R.string.training_room_pending
                    RegionOutcome.Uncertain -> R.string.training_room_uncertain
                    RegionOutcome.Confirmed -> R.string.training_room_confirmed
                }
                if (status != null) Text(stringResource(status))
                if (draft != null) key(draft) {
                    TextButton(onClick = { if (active() && editor.preview === draft) editor.cancel() }) {
                        Text(stringResource(R.string.training_room_cancel))
                    }
                }
            }
        },
        confirmButton = {
            if (draft != null) key(draft) {
                Button(
                    enabled = phase.isAtLeast(Lifecycle.State.RESUMED) && !admission.reserved &&
                        robot.hasCurrentStatus && ControlAvailability.from(robot, admission.command).canClean,
                    onClick = {
                        editor.confirm(draft) {
                            val current = transport.robotState.value
                            val command = transport.commandSession.state.value.command
                            active() && current.hasCurrentStatus && ControlAvailability.from(current, command).canClean
                        }
                    }
                ) {
                    Text(stringResource(R.string.training_room_confirm, draft.rooms.joinToString { labels.getValue(it) }, map.map.target))
                }
            }
        },
        dismissButton = { TextButton(onClick = ::close) { Text(stringResource(R.string.training_room_close)) } })
}
