package com.weback.robot.map.fixture

import com.weback.robot.protocol.SimulatorCommandSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

internal enum class BoundaryShape { Wall, Zone }
internal enum class BoundaryChange { Add, Update, Remove }
internal data class BoundaryCell(val x: Int, val y: Int) {
    fun raster() = RasterPoint(x.toDouble(), y.toDouble())
}

internal data class TrainingBoundary(val shape: BoundaryShape, val first: BoundaryCell, val last: BoundaryCell) {
    private fun edges(): List<Pair<BoundaryCell, BoundaryCell>> {
        if (shape == BoundaryShape.Wall) return listOf(first to last)
        val topRight = BoundaryCell(last.x, first.y)
        val bottomLeft = BoundaryCell(first.x, last.y)
        return listOf(first to topRight, topRight to last, last to bottomLeft, bottomLeft to first)
    }

    private fun surrounds(cell: BoundaryCell) = shape == BoundaryShape.Zone &&
        cell.x in first.x..last.x && cell.y in first.y..last.y

    fun intersects(other: TrainingBoundary): Boolean {
        if (surrounds(other.first) || other.surrounds(first)) return true
        fun side(a: BoundaryCell, b: BoundaryCell, c: BoundaryCell) =
            (b.x - a.x) * (c.y - a.y) - (b.y - a.y) * (c.x - a.x)
        // Intersection includes contact at an endpoint or along a shared edge.
        return edges().any { (a, b) ->
            other.edges().any { (c, d) ->
                maxOf(minOf(a.x, b.x), minOf(c.x, d.x)) <= minOf(maxOf(a.x, b.x), maxOf(c.x, d.x)) &&
                    maxOf(minOf(a.y, b.y), minOf(c.y, d.y)) <= minOf(maxOf(a.y, b.y), maxOf(c.y, d.y)) &&
                    side(a, b, c) * side(a, b, d) <= 0 && side(c, d, a) * side(c, d, b) <= 0
            }
        }
    }
}

internal data class BoundaryDraft(val change: BoundaryChange, val slot: Int, val geometry: TrainingBoundary,
    val map: SyntheticMapScope, val revision: Long, val units: String = "cell")
// Equal geometry can be reviewed twice. Each review owns its own confirmation.
internal class BoundaryReview(val draft: BoundaryDraft)
internal data class BoundaryRequest(val id: Long, val draft: BoundaryDraft, val target: String,
    val firstCm: CentimetrePoint, val lastCm: CentimetrePoint)
internal enum class BoundaryResult { Editing, Pending, Confirmed, Rejected, Uncertain }

internal data class BoundaryEditorState(
    val confirmed: Map<Int, TrainingBoundary>,
    val revision: Long = 0,
    val draft: BoundaryDraft? = null,
    val review: BoundaryReview? = null,
    val result: BoundaryResult = BoundaryResult.Editing,
    val writes: Int = 0,
    val actionEpoch: Long = 0
)

/** Four fixture slots on the calibrated 8 x 8 training raster. No device transport. */
internal class TrainingBoundaryEditor(
    private val map: RegionMap,
    private val admission: SimulatorCommandSession,
    private val scope: CoroutineScope,
    private val currentMap: () -> RegionMap,
    private val write: (BoundaryRequest) -> Unit
) {
    private val supported = map.scope.model == "training" && map.scope.firmware == "v1" &&
        map.scope.mapId == "A" && map.scope.width == 8 && map.scope.height == 8 && map.calibration != null
    private val current = MutableStateFlow(BoundaryEditorState(
        confirmed = if (supported) mapOf(1 to TrainingBoundary(BoundaryShape.Wall,
            BoundaryCell(0, 0), BoundaryCell(2, 0))) else emptyMap()
    ))
    val state = current.asStateFlow()
    val confirmed get() = current.value.confirmed
    val result get() = current.value.result
    private var pending: BoundaryRequest? = null
    private var timer: Job? = null
    private var closed = false

    private val lifetimeRegistration = scope.coroutineContext[Job]?.invokeOnCompletion { close() }

    // Each published state owns the actions displayed for it, even when the
    // user has returned to exactly the same geometry or review status.
    private fun publish(next: BoundaryEditorState) {
        current.value = next.copy(actionEpoch = current.value.actionEpoch + 1)
    }

    @Synchronized fun edit(value: BoundaryDraft, shown: BoundaryEditorState = current.value) {
        if (current.value === shown && !closed && scope.isActive && pending == null && value.revision == current.value.revision &&
            value.map == map.scope && currentMap() == map) {
            publish(current.value.copy(draft = value, review = BoundaryReview(value), result = BoundaryResult.Editing))
        }
    }

    @Synchronized fun reviewDraft(shown: BoundaryEditorState) {
        val draft = shown.draft ?: return
        if (!closed && scope.isActive && pending == null && current.value === shown && shown.review == null && currentMap() == map) {
            publish(current.value.copy(review = BoundaryReview(draft)))
        }
    }

    @Synchronized fun cancelReview(shown: BoundaryReview?) {
        if (shown != null && current.value.review === shown) publish(current.value.copy(review = null))
    }

    fun valid(value: BoundaryDraft): Boolean {
        val snapshot = current.value
        if (!supported || value.units != "cell" || currentMap() != map || value.map != map.scope ||
            value.revision != snapshot.revision || value.slot !in 1..4) return false
        val prior = snapshot.confirmed[value.slot]
        if (value.change == BoundaryChange.Remove) return value.geometry == prior
        if ((value.change == BoundaryChange.Add) != (prior == null)) return false
        val geometry = value.geometry
        val first = geometry.first
        val last = geometry.last
        if (first == last || !map.scope.contains(first.raster()) || !map.scope.contains(last.raster())) return false
        if (geometry.shape == BoundaryShape.Zone && (first.x >= last.x || first.y >= last.y)) return false
        return snapshot.confirmed.none { (id, boundary) -> id != value.slot && geometry.intersects(boundary) }
    }

    @Synchronized fun confirm(shown: BoundaryDraft, eligible: () -> Boolean) {
        fun canSubmit() = eligible() && !closed && scope.isActive && current.value.review?.draft === shown &&
            pending == null && valid(shown)
        if (!canSubmit()) return
        val transform = map.calibration ?: return
        val first = transform.project(shown.map, shown.geometry.first.raster()) ?: return
        val last = transform.project(shown.map, shown.geometry.last.raster()) ?: return
        val id = admission.reserve(this) ?: return
        if (!canSubmit()) {
            admission.releaseReservation(this)
            return
        }
        val request = BoundaryRequest(id, shown, map.target, first, last)
        pending = request
        publish(current.value.copy(review = null, writes = current.value.writes + 1, result = BoundaryResult.Pending))
        timer = scope.launch {
            delay(5000)
            synchronized(this@TrainingBoundaryEditor) {
                if (pending === request) publish(current.value.copy(result = BoundaryResult.Uncertain))
            }
        }
        write(request)
    }

    @Synchronized fun report(request: BoundaryRequest, reportedRevision: Long, reported: Map<Int, TrainingBoundary>?) {
        if (closed || !scope.isActive || pending != request || currentMap() != map ||
            reportedRevision != current.value.revision + 1) return
        if (reported != null) {
            val change = request.draft
            val expected = if (change.change == BoundaryChange.Remove) confirmed - change.slot
                else confirmed + (change.slot to change.geometry)
            if (reported != expected) return
            publish(current.value.copy(confirmed = reported.toMap(), revision = reportedRevision,
                draft = null, result = BoundaryResult.Confirmed))
        } else {
            publish(current.value.copy(result = BoundaryResult.Rejected))
        }
        finish()
    }

    @Synchronized fun close() {
        if (closed) return
        closed = true
        lifetimeRegistration?.dispose()
        publish(current.value.copy(review = null, result = if (pending != null) BoundaryResult.Uncertain else result))
        finish()
    }

    private fun finish() {
        pending = null
        timer?.cancel()
        admission.releaseReservation(this)
    }
}
