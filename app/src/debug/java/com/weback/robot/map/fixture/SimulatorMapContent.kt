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

private class TrainingRegionSession(admission: SimulatorCommandSession, lifetime: Job) {
    var map by mutableStateOf(trainingMap(calibrated = true, generation = 1))
        private set
    private val scope = CoroutineScope(lifetime + Dispatchers.Main.immediate)
    var writes by mutableIntStateOf(0)
        private set
    var readback by mutableStateOf<RegionRequest?>(null)
        private set
    val editor = SyntheticRegionEditor(map, admission, scope, ::submit)

    fun switchMap() {
        val outcome = editor.state.value.outcome
        if (!scope.isActive || outcome == RegionOutcome.Pending || outcome == RegionOutcome.Uncertain) return
        val next = trainingMap(map.calibration == null, map.scope.generation + 1)
        editor.bind(next)
        readback = null
        map = next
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
    var open by remember(transport) { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }) { Text(stringResource(R.string.fixture_regions)) }
    if (open) key(transport) {
        val session = remember(transport) {
            synchronized(sessions) {
                sessions.getOrPut(transport) { TrainingRegionSession(transport.commandSession, transport.simulatorLifetime) }
            }
        }
        RegionDialog(transport, session) { open = false }
    }
}

@Composable
private fun RegionDialog(transport: SimulatorRobotTransport, fixture: TrainingRegionSession, close: () -> Unit) {
    val editor = fixture.editor
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val robot by transport.robotState.collectAsStateWithLifecycle()
    val session by transport.commandSession.state.collectAsStateWithLifecycle()
    val phase by lifecycle.currentStateFlow.collectAsState()
    val state by editor.state.collectAsStateWithLifecycle()
    var visible by remember { mutableStateOf(true) }
    fun retireView() {
        visible = false
        if (editor.state.value.outcome == RegionOutcome.Editing) editor.cancel()
    }
    fun dismiss() { retireView(); close() }
    DisposableEffect(editor) { onDispose { retireView() } }
    var zone by remember { mutableStateOf(false) }
    var first by remember { mutableStateOf<RasterPoint?>(null) }
    val editing = state.outcome != RegionOutcome.Pending && state.outcome != RegionOutcome.Uncertain
    fun clear() { first = null; editor.cancel() }
    fun choose(point: RasterPoint) {
        if (!editing) return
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
                Text("Target: ${fixture.map.target}")
                if (fixture.map.calibration == null) Text("Calibration unavailable")
                TextButton(enabled = editing, onClick = {
                    if (visible && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                        first = null
                        fixture.switchMap()
                    }
                }) {
                    Text(if (fixture.map.calibration == null) "Use calibrated training map" else "Use uncalibrated training map")
                }
                Row {
                    TextButton(onClick = { clear(); zone = false }, enabled = editing) { Text("Spot") }
                    TextButton(onClick = { clear(); zone = true }, enabled = editing) { Text("Rectangle") }
                }
                Text(if (!zone) "Select a spot" else if (first == null) "Select the first corner" else "Select the opposite corner")
                RegionGrid(first, state.draft, ::choose)
                when (val shape = state.draft) {
                    is RegionDraft.Spot -> Text("Spot: ${shape.point.label()} px")
                    is RegionDraft.Rectangle -> Text("Rectangle: ${shape.first.label()} to ${shape.last.label()} px")
                    null -> Unit
                }
                if (state.draft != null && editing && !state.valid) Text("Invalid region")
                Text("Simulator writes: ${fixture.writes}")
                when (state.outcome) {
                    RegionOutcome.Pending -> Text("Waiting for fixture report")
                    RegionOutcome.Uncertain -> Text("Outcome uncertain")
                    RegionOutcome.Confirmed -> fixture.readback?.let { request ->
                        Text("Fixture report: " + request.pointsCm.joinToString(" to ") { "(${it.x}, ${it.y})" } + " cm")
                    }
                    RegionOutcome.Editing -> Unit
                }
                Row {
                    TextButton(onClick = { first = null; editor.undo() }, enabled = editing) { Text("Undo") }
                    TextButton(onClick = ::clear, enabled = editing) { Text("Cancel draft") }
                }
            }
        },
        confirmButton = {
            val preview = state
            key(preview, first) {
                Button(onClick = {
                    editor.confirm(preview) {
                        visible && first == null && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
                            ControlAvailability.from(transport.robotState.value, transport.commandSession.state.value.command).canClean
                    }
                }, enabled = first == null && preview.valid && !session.reserved &&
                    phase.isAtLeast(Lifecycle.State.RESUMED) && transport.simulatorLifetime.isActive &&
                    ControlAvailability.from(robot, session.command).canClean) { Text("Confirm region") }
            }
        },
        dismissButton = { TextButton(onClick = ::dismiss) { Text("Close") } }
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
    Canvas(Modifier.fillMaxWidth().aspectRatio(1f).testTag("fixture_region_grid").semantics {
        contentDescription = "Training grid, 8 by 8, cursor ${cursor.label()}"
        customActions = listOf(
            CustomAccessibilityAction("Move left") { move(-1, 0) }, CustomAccessibilityAction("Move right") { move(1, 0) },
            CustomAccessibilityAction("Move up") { move(0, -1) }, CustomAccessibilityAction("Move down") { move(0, 1) },
            CustomAccessibilityAction("Select cell") { select(cursor); true }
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
