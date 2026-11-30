package com.weback.robot.schedule

import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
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
        val s = SimulatorSchedules(clock)
        val review = s.review(Action.CREATE, timing = Countdown(1))!!
        now = Instant.ofEpochSecond(60)
        s.confirm(review)
        assertEquals(Notice.EXPIRED, s.state.value.notice)
        assertTrue(s.state.value.rows.isEmpty())
        val fresh = s.review(Action.CREATE, timing = Countdown(1))!!
        now = Instant.ofEpochSecond(65)
        s.confirm(fresh)
        assertEquals(Instant.ofEpochSecond(120), s.state.value.rows.single().occurrence)
    }
}
