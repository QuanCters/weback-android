package com.weback.robot.maintenance

import com.weback.robot.core.MonotonicClock
import com.weback.robot.core.SystemMonotonicClock
import com.weback.robot.protocol.SimulatorCommandSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

internal enum class FilterResetPhase { Ready, Pending, Confirmed, Uncertain }

internal data class FilterCounter(
    val remaining: Int = 64,
    val phase: FilterResetPhase = FilterResetPhase.Ready,
    val requests: Int = 0,
    val closed: Boolean = false
)

/** In-process training counter. Only a matching post-write report changes the percentage. */
internal class TrainingFilterReset(
    private val scope: CoroutineScope,
    private val admission: SimulatorCommandSession,
    private val supported: Boolean,
    private val clock: MonotonicClock,
    private val write: (Long, (Long, Int) -> Unit) -> Unit
) {
    constructor(scope: CoroutineScope, admission: SimulatorCommandSession, supported: Boolean,
        write: (Long, (Long, Int) -> Unit) -> Unit) :
        this(scope, admission, supported, SystemMonotonicClock, write)

    internal class Review
    private val current = MutableStateFlow(FilterCounter())
    val state = current.asStateFlow()
    private var draft: Review? = null
    private var pending: Long? = null
    private var deadline: Job? = null
    private var startedMs = 0L

    init {
        scope.coroutineContext[Job]?.invokeOnCompletion { close() }
    }

    @Synchronized fun review(): Review? {
        if (!supported || current.value.closed || !scope.isActive || pending != null) return null
        return Review().also { draft = it }
    }

    @Synchronized fun cancel(review: Review) {
        if (draft === review) draft = null
    }

    @Synchronized fun confirm(review: Review) {
        if (draft !== review || current.value.closed || !scope.isActive) return
        draft = null
        val id = admission.reserve(this) ?: return
        if (current.value.closed || !scope.isActive) {
            admission.releaseReservation(this)
            return
        }
        pending = id
        startedMs = clock.elapsedMs()
        current.value = current.value.copy(phase = FilterResetPhase.Pending, requests = current.value.requests + 1)
        deadline = scope.launch {
            delay(TIMEOUT_MS)
            markUncertain(id)
        }
        try {
            write(id) { reportedId, value ->
                if (reportedId == id && value == 100) settle(id)
            }
        } catch (_: Exception) {
            markUncertain(id)
        }
    }

    @Synchronized private fun markUncertain(id: Long) {
        if (pending == id) current.value = current.value.copy(phase = FilterResetPhase.Uncertain)
    }

    @Synchronized private fun settle(id: Long) {
        if (current.value.closed || !scope.isActive || pending != id || current.value.phase != FilterResetPhase.Pending) return
        if (clock.elapsedMs() - startedMs >= TIMEOUT_MS) {
            markUncertain(id)
            return
        }
        pending = null
        deadline?.cancel()
        current.value = current.value.copy(remaining = 100, phase = FilterResetPhase.Confirmed)
        admission.releaseReservation(this)
    }

    @Synchronized fun close() {
        current.value = current.value.copy(closed = true)
        draft = null
        pending?.let { markUncertain(it) }
        pending = null
        deadline?.cancel()
        admission.releaseReservation(this)
    }

    private companion object {
        const val TIMEOUT_MS = 5_000L
    }
}
