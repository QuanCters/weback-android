package com.weback.robot.map.fixture

import com.weback.robot.protocol.SimulatorCommandSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.isActive

internal data class RegionMap(
    val target: String,
    val scope: SyntheticMapScope,
    val calibration: SyntheticCalibration?,
    val supportsSpot: Boolean,
    val supportsZone: Boolean
)

internal sealed interface RegionDraft {
    data class Spot(val point: RasterPoint) : RegionDraft
    data class Rectangle(val first: RasterPoint, val last: RasterPoint) : RegionDraft
}

internal data class RegionRequest(
    val id: Long,
    val target: String,
    val map: SyntheticMapScope,
    val geometry: RegionDraft,
    val pointsCm: List<CentimetrePoint>
)

internal enum class RegionOutcome { Editing, Pending, Uncertain, Confirmed }
internal data class RegionEditorState(
    val draft: RegionDraft? = null,
    val valid: Boolean = false,
    val outcome: RegionOutcome = RegionOutcome.Editing,
    val editRevision: Long = 0
)

/** One Debug fixture editor owns its reservation until readback or retirement. */
internal class SyntheticRegionEditor(
    initial: RegionMap,
    private val admission: SimulatorCommandSession,
    private val scope: CoroutineScope,
    private val write: (RegionRequest) -> Unit,
    private val eligible: () -> Boolean = { true }
) {
    private var map = initial
    private var closed = false
    private var editRevision = 0L
    private val previous = ArrayDeque<RegionDraft>()
    private val current = MutableStateFlow(RegionEditorState())
    val state = current.asStateFlow()
    private var reservation: Any? = null
    private var pending: RegionRequest? = null
    private var dispatched = false
    private var timeout: Job? = null

    init {
        scope.coroutineContext[Job]?.invokeOnCompletion { close() }
    }

    @Synchronized fun bind(next: RegionMap) {
        if (closed || next == map) return
        map = next
        retire()
    }

    @Synchronized fun preview(draft: RegionDraft?) {
        if (closed || reservation != null || draft == current.value.draft) return
        current.value.draft?.let {
            if (previous.size == 32) previous.removeFirst()
            previous.addLast(it)
        }
        show(draft)
    }

    @Synchronized fun undo() {
        if (!closed && reservation == null) show(previous.removeLastOrNull())
    }

    @Synchronized fun cancel() {
        if (closed || reservation != null) return
        previous.clear()
        show(null)
    }

    private fun show(draft: RegionDraft?) {
        // Undo can restore identical corners while invalidating the previous confirmation.
        current.value = RegionEditorState(draft, draft != null && coordinates(draft) != null,
            editRevision = ++editRevision)
    }

    private fun coordinates(shape: RegionDraft): List<CentimetrePoint>? {
        val calibration = map.calibration ?: return null
        if (map.target.isBlank()) return null
        val pixels = when (shape) {
            is RegionDraft.Spot -> if (map.supportsSpot) listOf(shape.point) else return null
            is RegionDraft.Rectangle -> {
                if (!map.supportsZone || shape.first.x >= shape.last.x || shape.first.y >= shape.last.y) return null
                listOf(shape.first, shape.last)
            }
        }
        return pixels.map { calibration.project(map.scope, it) ?: return null }
    }

    @Synchronized fun confirm(
        preview: RegionEditorState = current.value,
        activeView: () -> Boolean = { true }
    ): RegionRequest? {
        val draft = preview.draft ?: return null
        if (!preview.valid || !eligible() || !activeView() || !scope.isActive ||
            closed || reservation != null || current.value !== preview) return null
        val points = coordinates(draft) ?: return null
        val owner = Any()
        reservation = owner
        val id = admission.reserve(owner)
        if (id == null || reservation !== owner || current.value !== preview) {
            if (reservation === owner) reservation = null
            if (id != null) admission.releaseReservation(owner)
            return null
        }
        val request = RegionRequest(id, map.target, map.scope, draft, points)
        pending = request
        previous.clear()
        current.value = RegionEditorState(draft, false, RegionOutcome.Pending)
        if (!eligible() || !activeView() || !scope.isActive || reservation !== owner) {
            if (reservation === owner) retire()
            return null
        }
        dispatched = true
        timeout = scope.launch {
            delay(5000)
            synchronized(this@SyntheticRegionEditor) {
                if (pending === request) current.value = current.value.copy(outcome = RegionOutcome.Uncertain)
            }
        }
        write(request)
        return request
    }

    @Synchronized fun report(request: RegionRequest): Boolean {
        if (!scope.isActive) {
            close()
            return false
        }
        if (!dispatched || pending != request) return false
        finish(RegionEditorState(outcome = RegionOutcome.Confirmed))
        return true
    }

    @Synchronized fun close() {
        if (closed) return
        closed = true
        previous.clear()
        val outcome = when {
            dispatched -> RegionOutcome.Uncertain
            current.value.outcome == RegionOutcome.Confirmed -> RegionOutcome.Confirmed
            else -> RegionOutcome.Editing
        }
        finish(RegionEditorState(outcome = outcome))
    }

    private fun retire() {
        previous.clear()
        finish(RegionEditorState())
    }

    private fun finish(next: RegionEditorState) {
        val owner = reservation
        timeout?.cancel()
        timeout = null
        pending = null
        dispatched = false
        reservation = null
        current.value = next
        if (owner != null) admission.releaseReservation(owner)
    }
}
