package com.weback.robot.schedule

import java.time.Clock
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneOffset
import org.junit.Assert.*
import org.junit.Test

class SimulatorScheduleTest {
    private fun clock(iso: String) = Clock.fixed(Instant.parse(iso), ZoneOffset.UTC)
    private val friday = clock("2026-01-10T04:59:00Z")
    private val weekly = Weekly(DayOfWeek.SATURDAY, LocalTime.MIDNIGHT)

    @Test fun midnightAndWeekdayUseSyntheticZone() {
        assertEquals(Instant.parse("2026-01-10T05:00:00Z"), weekly.next(friday))
        assertEquals(Instant.parse("2026-01-17T05:00:00Z"), weekly.next(clock("2026-01-10T05:01:00Z")))
    }

    @Test fun gapAndOverlapAreInvalidAndCountdownUsesElapsedTime() {
        val spring = clock("2026-03-08T06:59:00Z")
        assertNull(Weekly(DayOfWeek.SUNDAY, LocalTime.of(2, 30)).next(spring))
        assertNull(Weekly(DayOfWeek.SUNDAY, LocalTime.of(1, 30)).next(clock("2026-11-01T04:00:00Z")))
        assertEquals(Instant.parse("2026-03-08T07:01:00Z"), Countdown(2).next(spring))
        assertNull(Countdown(0).next(spring))
    }

    @Test fun cancelReplayDuplicateAndStaleRow() {
        val s = SimulatorSchedules(friday)
        fun add() = s.review(Action.CREATE, timing = weekly)!!
        val cancelled = add()
        s.cancel(cancelled)
        s.confirm(cancelled)
        assertTrue(s.state.value.rows.isEmpty())
        val create = add()
        s.confirm(create)
        s.confirm(create)
        val original = s.state.value.rows.single()
        assertNull(s.review(Action.CREATE, timing = weekly))
        val edit = s.review(Action.EDIT, original, Countdown(15))!!
        s.confirm(edit)
        val edited = s.state.value.rows.single()
        assertEquals(original.id, edited.id)
        assertEquals(Countdown(15), edited.timing)
        assertNull(s.review(Action.DELETE, original))
        s.confirm(s.review(Action.TOGGLE, edited)!!)
        val disabled = s.state.value.rows.single()
        assertFalse(disabled.enabled)
        s.confirm(s.review(Action.DELETE, disabled)!!)
        assertTrue(s.state.value.rows.isEmpty())
    }

    @Test fun unsupportedActionCannotBeReviewed() {
        val s = SimulatorSchedules(friday, capabilities = emptySet())
        assertNull(s.review(Action.CREATE, timing = weekly))
        assertTrue(s.state.value.rows.isEmpty())
    }

    @Test fun delayedReadbackConflictAndDeleteFailure() {
        var result = FixtureReply.DELAY_READBACK
        val s = SimulatorSchedules(friday, reply = { result })
        val add = s.review(Action.CREATE, timing = weekly)!!
        s.confirm(add)
        assertEquals(Notice.AWAITING_READBACK, s.state.value.notice)
        assertTrue(s.state.value.rows.isEmpty())
        s.readback(add)
        val row = s.state.value.rows.single()
        result = FixtureReply.CONFLICT
        val edit = s.review(Action.EDIT, row, Countdown(8))!!
        s.confirm(edit)
        assertEquals(Notice.CONFLICT, s.state.value.notice)
        assertEquals(row, s.state.value.rows.single())
        result = FixtureReply.FAIL
        val delete = s.review(Action.DELETE, row)!!
        s.confirm(delete)
        s.readback(add)
        assertEquals(Notice.FAILED, s.state.value.notice)
        assertEquals(row, s.state.value.rows.single())
    }
}
