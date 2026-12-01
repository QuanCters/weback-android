package com.weback.robot.maintenance

import com.weback.robot.domain.model.RobotState
import com.weback.robot.protocol.SimulatorCommandSession
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TrainingFilterResetTest {
    private val admission = SimulatorCommandSession(RobotState())
    private val writes = mutableListOf<Long>()
    private val replies = mutableListOf<(Long, Int) -> Unit>()
    private fun write(id: Long, receive: (Long, Int) -> Unit) {
        writes += id
        replies += receive
    }

    @Test fun unsupportedAndCancelledReviewsSendNothingAndOnlyMatchingReadbackConfirms() = runTest {
        val unsupported = TrainingFilterReset(backgroundScope, admission, false, ::write)
        assertNull(unsupported.review())
        val filter = TrainingFilterReset(backgroundScope, admission, true, ::write)
        val cancelled = requireNotNull(filter.review())
        filter.cancel(cancelled)
        filter.confirm(cancelled)
        assertTrue(writes.isEmpty())
        assertEquals(64, filter.state.value.remaining)
        val review = requireNotNull(filter.review())
        filter.confirm(review)
        filter.confirm(review)
        val id = writes.single()
        val reply = replies.single()
        reply(id + 1, 100)
        reply(id, 64)
        assertEquals(64, filter.state.value.remaining)
        assertEquals(FilterResetPhase.Pending, filter.state.value.phase)
        reply(id, 100)
        assertEquals(100, filter.state.value.remaining)
        assertEquals(FilterResetPhase.Confirmed, filter.state.value.phase)
        assertFalse(admission.state.value.reserved)
    }

    @Test fun timeoutAndAnOldGenerationCannotReplaceTheLastConfirmedCounter() = runTest {
        val old = TrainingFilterReset(backgroundScope, admission, true, ::write)
        old.confirm(requireNotNull(old.review()))
        advanceTimeBy(5_000)
        runCurrent()
        val first = writes.single()
        replies.first()(first, 100)
        assertEquals(64, old.state.value.remaining)
        assertEquals(FilterResetPhase.Uncertain, old.state.value.phase)
        assertNull(old.review())
        assertTrue(admission.state.value.reserved)
        old.close()
        val next = TrainingFilterReset(backgroundScope, admission, true, ::write)
        next.confirm(requireNotNull(next.review()))
        val second = writes.last()
        assertNotEquals(first, second)
        replies.first()(first, 100)
        replies.last()(first, 100)
        assertEquals(FilterResetPhase.Pending, next.state.value.phase)
        assertEquals(64, next.state.value.remaining)
        replies.last()(second, 100)
        assertEquals(100, next.state.value.remaining)
        assertEquals(listOf(first,second), writes)
        assertFalse(admission.state.value.reserved)
    }

    @Test fun aMatchingReplyAfterTheDeadlineIsUncertainEvenBeforeTheTimerRuns() = runTest {
        var now = 120L
        val filter = TrainingFilterReset(backgroundScope, admission, true, { now }, ::write)
        filter.confirm(requireNotNull(filter.review()))
        val id = writes.single()
        now += 5_001L
        replies.single()(id, 100)
        assertEquals(FilterResetPhase.Uncertain, filter.state.value.phase)
        assertEquals(64, filter.state.value.remaining)
        assertTrue(admission.state.value.reserved)
        filter.close()
    }
}
