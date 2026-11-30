package com.weback.robot.schedule

import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.junit.Assert.*
import org.junit.Test

class ScheduleOwnershipTest {
    @Test fun onlyTheAcceptingSessionAndTokenCanPublish() {
        val clock = Clock.fixed(Instant.EPOCH, ZoneOffset.UTC)
        fun session() = SimulatorSchedules(clock, reply = { FixtureReply.DELAY_READBACK })
        val a = session()
        val b = session()
        val first = a.review(Action.CREATE, timing = Countdown(1))!!
        val other = b.review(Action.CREATE, timing = Countdown(1))!!
        a.confirm(first)
        b.confirm(other)
        a.readback(other)
        assertTrue(a.state.value.rows.isEmpty())
        assertNull(a.review(Action.CREATE, timing = Countdown(2)))
        a.readback(first)
        assertEquals(Instant.parse("1970-01-01T00:01:00Z"), a.state.value.rows.single().occurrence)
        assertTrue(b.state.value.rows.isEmpty())
    }

    @Test fun reviewPinsElapsedDeadlineAndExpiredConfirmationCannotSave() {
        var now = Instant.EPOCH
        val clock = object : Clock() {
            override fun getZone() = ZoneOffset.UTC
            override fun withZone(zone: java.time.ZoneId): Clock = Clock.fixed(now, zone)
            override fun instant() = now
        }
        var requests = 0
        val s = SimulatorSchedules(clock, reply = { requests++; FixtureReply.READBACK })
        val review = s.review(Action.CREATE, timing = Countdown(1))!!
        now = Instant.ofEpochSecond(60)
        s.confirm(review)
        assertEquals(0, requests)
        assertEquals(Notice.EXPIRED, s.state.value.notice)
        assertTrue(s.state.value.rows.isEmpty())
        val fresh = s.review(Action.CREATE, timing = Countdown(1))!!
        now = Instant.ofEpochSecond(65)
        s.confirm(fresh)
        assertEquals(Instant.ofEpochSecond(120), s.state.value.rows.single().occurrence)
    }

    @Test fun closingInvalidatesRetainedReviewAndReplacementStartsEmpty() {
        val lifetime = Job()
        val clock = Clock.fixed(Instant.EPOCH, ZoneOffset.UTC)
        var requests = 0
        val schedules = SimulatorSchedules(clock, lifetime = lifetime, reply = { requests++; FixtureReply.READBACK })
        val review = schedules.review(Action.CREATE, timing = Countdown(12))!!
        lifetime.cancel()
        schedules.confirm(review)
        assertEquals(0, requests)
        assertFalse(schedules.state.value.available)
        assertNull(schedules.review(Action.CREATE, timing = Countdown(7)))
        assertTrue(schedules.state.value.rows.isEmpty())

        val replacement = SimulatorSchedules(clock, lifetime = Job())
        assertTrue(replacement.state.value.rows.isEmpty())
        replacement.confirm(review)
        assertTrue(replacement.state.value.rows.isEmpty())
        replacement.confirm(replacement.review(Action.CREATE, timing = Countdown(7))!!)
        assertEquals(Countdown(7), replacement.state.value.rows.single().timing)
    }

    @Test fun closeAfterAcceptanceDiscardsLateObservation() {
        val lifetime = Job()
        val schedules = SimulatorSchedules(Clock.fixed(Instant.EPOCH, ZoneOffset.UTC),
            lifetime = lifetime, reply = { FixtureReply.DELAY_READBACK })
        val review = schedules.review(Action.CREATE, timing = Countdown(12))!!
        schedules.confirm(review)
        assertEquals(Notice.AWAITING_READBACK, schedules.state.value.notice)
        lifetime.cancel()
        schedules.readback(review)
        assertFalse(schedules.state.value.available)
        assertNull(schedules.state.value.notice)
        assertTrue(schedules.state.value.rows.isEmpty())
    }

    @Test fun panelClosesWhileTransportChildFinishesCleanup() {
        val lifetime = Job()
        val cleanup = CompletableDeferred<Unit>()
        CoroutineScope(lifetime + Dispatchers.Unconfined).launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                withContext(NonCancellable) { cleanup.await() }
            }
        }
        try {
            val schedules = SimulatorSchedules(lifetime = lifetime)
            lifetime.cancel()
            assertFalse(lifetime.isCompleted)
            assertFalse(schedules.state.value.available)
        } finally {
            cleanup.complete(Unit)
        }
    }
}
