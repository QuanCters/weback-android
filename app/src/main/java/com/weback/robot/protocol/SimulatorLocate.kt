package com.weback.robot.protocol

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** A request to the in-process training fixture. No wire token or position is involved. */
internal fun interface SimulatorLocateWriter {
    fun send(requestId: Long, reply: (Boolean) -> Unit)
}

internal enum class LocateOutcome { Pending, Accepted, Rejected, UnknownOutcome, Cancelled }
internal data class LocateFeedback(val requestId: Long, val outcome: LocateOutcome)

internal class SimulatorLocate(
    private val admission: SimulatorCommandSession,
    private val lifetime: CoroutineScope,
    private val lock: Any,
    private val dispatchDelayMs: Long,
    private val writer: SimulatorLocateWriter
) {
    private val current = MutableStateFlow<LocateFeedback?>(null)
    val feedback = current.asStateFlow()
    private var closed = false
    private var writtenId: Long? = null
    private var deadline: Job? = null

    fun submit(): Long? = synchronized(lock) {
        if (closed || !lifetime.isActive) return null
        val id = admission.reserve(this) ?: return null
        if (closed || !lifetime.isActive) {
            admission.releaseReservation(this)
            return null
        }
        current.value = LocateFeedback(id, LocateOutcome.Pending)
        lifetime.launch {
            delay(dispatchDelayMs)
            synchronized(lock) {
                if (closed || current.value != LocateFeedback(id, LocateOutcome.Pending)) return@launch
                writtenId = id
                deadline = lifetime.launch {
                    delay(5_000L)
                    synchronized(lock) {
                        if (writtenId == id) current.value = LocateFeedback(id, LocateOutcome.UnknownOutcome)
                    }
                }
                try {
                    writer.send(id) { accepted -> settle(id, accepted) }
                } catch (_: Exception) {
                    if (writtenId == id) current.value = LocateFeedback(id, LocateOutcome.UnknownOutcome)
                }
            }
        }
        id
    }

    private fun settle(id: Long, accepted: Boolean) = synchronized(lock) {
        if (!closed && writtenId == id && current.value == LocateFeedback(id, LocateOutcome.Pending)) {
            writtenId = null
            deadline?.cancel()
            current.value = LocateFeedback(id, if (accepted) LocateOutcome.Accepted else LocateOutcome.Rejected)
            admission.releaseReservation(this)
        }
    }

    fun close() = synchronized(lock) {
        closed = true
        deadline?.cancel()
        current.value?.takeIf { it.outcome == LocateOutcome.Pending }?.let {
            current.value = it.copy(outcome = if (writtenId == it.requestId) LocateOutcome.UnknownOutcome else LocateOutcome.Cancelled)
        }
        writtenId = null
        admission.releaseReservation(this)
    }
}
