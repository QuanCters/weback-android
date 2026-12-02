package com.weback.robot.map.fixture

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.weback.robot.R
import com.weback.robot.domain.model.ControlAvailability
import com.weback.robot.protocol.SimulatorCommandSession
import com.weback.robot.protocol.SimulatorRobotTransport
import java.util.WeakHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private fun trainingMap(calibrated: Boolean, generation: Long): RegionMap {
    val id = if (calibrated) "A" else "B"
    val scope = SyntheticMapScope("training", "v1", id, 8, 8, RasterPoint(0.0, 0.0), generation)
    if (!calibrated) return RegionMap("Training map B", scope, null, supportsSpot = true, supportsZone = true)
    val calibration = SyntheticCalibration.fit(scope, listOf(
        Landmark(RasterPoint(0.0, 0.0), CentimetrePoint(0.0, 7.0)),
        Landmark(RasterPoint(4.0, 0.0), CentimetrePoint(4.0, 7.0)),
        Landmark(RasterPoint(0.0, 4.0), CentimetrePoint(0.0, 3.0))
    ), Landmark(RasterPoint(3.0, 1.0), CentimetrePoint(3.0, 6.0)), 0.0)
    return RegionMap("Training map A", scope, calibration, supportsSpot = true, supportsZone = true)
}

private class TrainingRegionSession(private val admission: SimulatorCommandSession, lifetime: Job) {
    var map by mutableStateOf(trainingMap(calibrated = true, generation = 1))
        private set
    private val scope = CoroutineScope(lifetime + Dispatchers.Main.immediate)
    var writes by mutableIntStateOf(0)
        private set
    var readback by mutableStateOf<RegionRequest?>(null)
        private set
    val editor = SyntheticRegionEditor(map, admission, scope, ::submit)
    var rooms by mutableStateOf(trainingRoomEditor(admission, scope) { map })
        private set

    init {
        lifetime.invokeOnCompletion { rooms.retire() }
    }

    fun switchMap(from: RegionMap, calibrated: Boolean) {
        val outcome = editor.state.value.outcome
        if (map !== from || !scope.isActive || outcome == RegionOutcome.Pending || outcome == RegionOutcome.Uncertain) return
        val next = trainingMap(calibrated, from.scope.generation + 1)
        editor.bind(next)
        rooms.retire()
        readback = null
        map = next
        rooms = trainingRoomEditor(admission, scope) { map }
    }

    private fun submit(request: RegionRequest) {
        writes++
        scope.launch {
            delay(250)
            val pixels = when (val geometry = request.geometry) {
                is RegionDraft.Spot -> listOf(geometry.point)
                is RegionDraft.Rectangle -> listOf(geometry.first, geometry.last)
            }
            val coordinates = pixels.map { map.calibration?.project(map.scope, it) ?: return@launch }
            val report = RegionRequest(request.id, map.target, map.scope, request.geometry, coordinates)
            if (editor.report(report)) readback = report
        }
    }
}

private val sessions = WeakHashMap<SimulatorRobotTransport, TrainingRegionSession>()

@Composable
internal fun SimulatorMapContent(transport: SimulatorRobotTransport) {
    TrainingObservationMap(transport.simulatorLifetime)
    var open by remember(transport) { mutableStateOf(false) }
    TrainingDialogEntry(transport, R.string.fixture_regions, open) { open = true }
    val session = remember(transport) {
        synchronized(sessions) {
            sessions.getOrPut(transport) { TrainingRegionSession(transport.commandSession, transport.simulatorLifetime) }
        }
    }
    TrainingRoomsPanel(transport, session.map, session.rooms)
    if (open) key(transport) {
        val map = session.map
        key(map.scope) {
            RegionDialog(transport, session, map) { open = false }
        }
    }
    TrainingBoundaryPanel(transport, remember(transport) {
        val fixture = synchronized(sessions) {
            sessions.getOrPut(transport) { TrainingRegionSession(transport.commandSession, transport.simulatorLifetime) }
        }
        return@remember { fixture.map }
    })
}

@Composable
private fun RegionDialog(transport: SimulatorRobotTransport, fixture: TrainingRegionSession, map: RegionMap, close: () -> Unit) {
    val editor = fixture.editor
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val robot by transport.robotState.collectAsStateWithLifecycle()
    val session by transport.commandSession.state.collectAsStateWithLifecycle()
    val phase by lifecycle.currentStateFlow.collectAsState()
    val state by editor.state.collectAsStateWithLifecycle()
    var visible by remember { mutableStateOf(true) }
    fun currentView() = visible && fixture.map === map && transport.simulatorLifetime.isActive &&
        lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
    fun retireView() {
        visible = false
        if (fixture.map === map && editor.state.value.outcome == RegionOutcome.Editing) editor.cancel()
    }
    fun dismiss() {
        if (visible && fixture.map === map) {
            retireView()
            close()
        }
    }
    DisposableEffect(editor) { onDispose { retireView() } }
    var zone by remember { mutableStateOf(false) }
    var first by remember { mutableStateOf<RasterPoint?>(null) }
    val editing = state.outcome != RegionOutcome.Pending && state.outcome != RegionOutcome.Uncertain
    fun canEdit(): Boolean = currentView() && editor.state.value.outcome.let {
        it != RegionOutcome.Pending && it != RegionOutcome.Uncertain
    }
    fun clear() { first = null; editor.cancel() }
    fun choose(point: RasterPoint) {
        if (!canEdit()) return
        val corner = first
        if (!zone) editor.preview(RegionDraft.Spot(point))
        else if (corner == null) {
            editor.preview(null)
            first = point
        }
        else {
            editor.preview(RegionDraft.Rectangle(corner, point))
            first = null
        }
    }

    AlertDialog(
        onDismissRequest = ::dismiss,
        title = { Text(stringResource(R.string.fixture_regions)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.fixture_region_target, map.target))
                if (map.calibration == null) Text(stringResource(R.string.fixture_region_no_calibration))
                TextButton(enabled = editing, onClick = {
                    if (canEdit()) fixture.switchMap(map, calibrated = map.calibration == null)
                }) {
                    Text(stringResource(if (map.calibration == null) R.string.fixture_region_use_calibrated else R.string.fixture_region_use_uncalibrated))
                }
                Row {
                    TextButton(onClick = { if (canEdit()) { clear(); zone = false } }, enabled = editing) { Text(stringResource(R.string.fixture_region_spot)) }
                    TextButton(onClick = { if (canEdit()) { clear(); zone = true } }, enabled = editing) { Text(stringResource(R.string.fixture_region_rectangle)) }
                }
                val instruction = when {
                    !zone -> R.string.fixture_region_select_spot
                    first == null -> R.string.fixture_region_select_first
                    else -> R.string.fixture_region_select_opposite
                }
                Text(stringResource(instruction))
                RegionGrid(first, state.draft, ::choose)
                when (val shape = state.draft) {
                    is RegionDraft.Spot -> Text(stringResource(R.string.fixture_region_spot_preview, shape.point.label()))
                    is RegionDraft.Rectangle -> Text(stringResource(R.string.fixture_region_rectangle_preview, shape.first.label(), shape.last.label()))
                    null -> Unit
                }
                if (state.draft != null && editing && !state.valid) Text(stringResource(R.string.fixture_region_invalid))
                Text(stringResource(R.string.fixture_region_writes, fixture.writes))
                when (state.outcome) {
                    RegionOutcome.Pending -> Text(stringResource(R.string.fixture_region_pending))
                    RegionOutcome.Uncertain -> Text(stringResource(R.string.fixture_region_uncertain))
                    RegionOutcome.Confirmed -> fixture.readback?.let { request ->
                        val separator = stringResource(R.string.fixture_region_point_separator)
                        val coordinates = request.pointsCm.joinToString(separator) { "(${it.x}, ${it.y})" }
                        Text(stringResource(R.string.fixture_region_report, coordinates))
                    }
                    RegionOutcome.Editing -> Unit
                }
                Row {
                    TextButton(onClick = { if (canEdit()) { first = null; editor.undo() } }, enabled = editing) { Text(stringResource(R.string.fixture_region_undo)) }
                    TextButton(onClick = { if (canEdit()) clear() }, enabled = editing) { Text(stringResource(R.string.fixture_region_cancel)) }
                }
            }
        },
        confirmButton = {
            val preview = state
            key(preview, first) {
                Button(onClick = {
                    editor.confirm(preview) {
                        currentView() && first == null &&
                            ControlAvailability.from(transport.robotState.value, transport.commandSession.state.value.command).canClean
                    }
                }, enabled = first == null && preview.valid && !session.reserved &&
                    phase.isAtLeast(Lifecycle.State.RESUMED) && transport.simulatorLifetime.isActive &&
                    ControlAvailability.from(robot, session.command).canClean) { Text(stringResource(R.string.fixture_region_confirm)) }
            }
        },
        dismissButton = { TextButton(onClick = ::dismiss) { Text(stringResource(R.string.fixture_region_close)) } }
    )
}

private fun RasterPoint.label() = "(${x.toInt()}, ${y.toInt()})"

@Composable
private fun RegionGrid(first: RasterPoint?, shape: RegionDraft?, choose: (RasterPoint) -> Unit) {
    val select by rememberUpdatedState(choose)
    var cursor by remember { mutableStateOf(RasterPoint(0.0, 0.0)) }
    val ink = MaterialTheme.colorScheme.primary
    fun move(x: Int, y: Int): Boolean {
        cursor = RasterPoint((cursor.x + x).coerceIn(0.0, 7.0), (cursor.y + y).coerceIn(0.0, 7.0))
        return true
    }
    val description = stringResource(R.string.fixture_region_grid, cursor.label())
    val moveLeft = stringResource(R.string.fixture_region_left)
    val moveRight = stringResource(R.string.fixture_region_right)
    val moveUp = stringResource(R.string.fixture_region_up)
    val moveDown = stringResource(R.string.fixture_region_down)
    val selectCell = stringResource(R.string.fixture_region_select)
    Canvas(Modifier.fillMaxWidth().aspectRatio(1f).testTag("fixture_region_grid").semantics {
        contentDescription = description
        customActions = listOf(
            CustomAccessibilityAction(moveLeft) { move(-1, 0) }, CustomAccessibilityAction(moveRight) { move(1, 0) },
            CustomAccessibilityAction(moveUp) { move(0, -1) }, CustomAccessibilityAction(moveDown) { move(0, 1) },
            CustomAccessibilityAction(selectCell) { select(cursor); true }
        )
    }.pointerInput(Unit) {
        detectTapGestures { position ->
            val x = (position.x * 8 / size.width).toInt().coerceIn(0, 7)
            val y = (position.y * 8 / size.height).toInt().coerceIn(0, 7)
            cursor = RasterPoint(x.toDouble(), y.toDouble())
            select(cursor)
        }
    }) {
        val cell = size.width / 8
        for (i in 0..8) {
            drawLine(Color.Gray, Offset(i * cell, 0f), Offset(i * cell, size.height))
            drawLine(Color.Gray, Offset(0f, i * cell), Offset(size.width, i * cell))
        }
        val point = first ?: (shape as? RegionDraft.Spot)?.point
        if (point != null) drawCircle(ink, cell / 3, Offset((point.x.toFloat() + .5f) * cell, (point.y.toFloat() + .5f) * cell))
        else if (shape is RegionDraft.Rectangle && shape.last.x >= shape.first.x && shape.last.y >= shape.first.y) {
            drawRect(ink, Offset(shape.first.x.toFloat() * cell, shape.first.y.toFloat() * cell),
                Size((shape.last.x - shape.first.x + 1).toFloat() * cell, (shape.last.y - shape.first.y + 1).toFloat() * cell),
                style = Stroke(2.dp.toPx()))
        }
    }
}
