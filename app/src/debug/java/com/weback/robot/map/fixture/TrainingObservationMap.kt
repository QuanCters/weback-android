package com.weback.robot.map.fixture

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.weback.robot.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** A read-only in-process source. No robot transport is exposed to its input controls. */
@Composable
internal fun TrainingObservationMap(lifetime: Job) = key(lifetime) {
    var active by remember { mutableStateOf(lifetime.isActive) }
    DisposableEffect(lifetime) {
        // A child with no pending work observes cancellation even while sibling jobs unwind.
        val viewer = Job(lifetime)
        viewer.invokeOnCompletion { active = false }
        onDispose { viewer.cancel() }
    }
    var open by remember { mutableStateOf(false) }
    OutlinedButton(enabled = active, onClick = { if (lifetime.isActive) open = !open }) {
        Text(stringResource(if (open) R.string.close_training_observations else R.string.training_observations))
    }
    if (open && active) {
        var generation by remember { mutableLongStateOf(1) }
        val map = remember(generation) {
            val id = if (generation % 2 == 1L) "A" else "B"
            SyntheticMapScope("training", "v1", id, 8, 8, RasterPoint(3.0, 4.0), generation)
        }
        key(map) {
            val trajectory = remember { SyntheticTrajectory() }
            val receive = remember { trajectory.bind(map) }
            DisposableEffect(trajectory) { onDispose { trajectory.clear() } }
            val route by trajectory.points.collectAsState()
            var sample by remember { mutableStateOf<SyntheticPoseSample?>(null) }
            LaunchedEffect(sample) {
                val observed = sample ?: return@LaunchedEffect
                val receipt = observed.receivedMs ?: return@LaunchedEffect
                withContext(Dispatchers.Main.immediate) {
                    delay((receipt + 1_001L - SystemClock.elapsedRealtime()).coerceAtLeast(0L))
                    if (sample === observed) sample = null
                }
            }
            Column {
                Text(stringResource(R.string.training_map_identity, map.mapId))
                Box(Modifier.size(176.dp).testTag("training_observation_raster")) {
                    Canvas(Modifier.matchParentSize()) {
                        val cell = size.width / map.width
                        for (y in 0 until map.height) for (x in 0 until map.width) {
                            val shade = 56 + 2 * x + 18 * y
                            drawRect(Color(shade, shade, shade), Offset(x * cell, y * cell), Size(cell, cell))
                        }
                        route.zipWithNext().forEach { (from, to) ->
                            fun center(point: RasterPoint) = Offset((point.x.toFloat() + .5f) * cell,
                                (point.y.toFloat() + .5f) * cell)
                            drawLine(Color.Blue, center(from), center(to), strokeWidth = cell * .25f,
                                cap = androidx.compose.ui.graphics.StrokeCap.Round)
                        }
                    }
                    SyntheticPoseMarker(map, sample, SystemClock.elapsedRealtime(), Modifier.matchParentSize())
                }
                Text(stringResource(R.string.training_route_points, route.size))
                if (sample == null) Text(stringResource(R.string.training_pose_unavailable))
                OutlinedButton(onClick = {
                    if (lifetime.isActive) receive("-2,3\n2,-1".toByteArray(Charsets.US_ASCII))
                }) { Text(stringResource(R.string.training_receive_trajectory)) }
                OutlinedButton(onClick = {
                    if (lifetime.isActive) sample = SyntheticPoseSample(map, "fixture-pose", "pixels-right-up",
                        "degrees-clockwise-from-up", SystemClock.elapsedRealtime(), -1.0, 1.0, 90.0, 0.5)
                }) { Text(stringResource(R.string.training_receive_pose)) }
                OutlinedButton(onClick = {
                    if (lifetime.isActive && generation == map.generation) generation++
                }) { Text(stringResource(R.string.training_switch_observation_map)) }
            }
        }
    }
}
