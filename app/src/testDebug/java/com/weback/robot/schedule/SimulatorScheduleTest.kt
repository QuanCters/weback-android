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

    @Test fun overlapStillRequiresRejectionBetweenOccurrences() {
        val sunday = Weekly(DayOfWeek.SUNDAY, LocalTime.of(1, 30))
        val schedules = SimulatorSchedules(clock("2026-11-01T05:45:00Z"))
        assertNull(schedules.review(Action.CREATE, timing = sunday))
        assertEquals(Instant.parse("2026-11-08T06:30:00Z"), sunday.next(clock("2026-11-01T06:31:00Z")))
    }

    @Test fun cancelReplayDuplicateAndStaleRow() {
        var requests = 0
        val s = SimulatorSchedules(friday, reply = { requests++; FixtureReply.READBACK })
        fun add() = s.review(Action.CREATE, timing = weekly)!!
        val cancelled = add()
        s.cancel(cancelled)
        s.confirm(cancelled)
        assertEquals(0, requests)
        assertTrue(s.state.value.rows.isEmpty())
        val create = add()
        s.confirm(create)
        s.confirm(create)
        assertEquals(1, requests)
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
        var requests = 0
        val s = SimulatorSchedules(friday, capabilities = emptySet(), reply = {
            requests++
            FixtureReply.READBACK
        })
        assertNull(s.review(Action.CREATE, timing = weekly))
        assertTrue(s.state.value.rows.isEmpty())
        assertEquals(0, requests)
    }

    @Test fun confirmingReactivationTwiceSendsOneRequestForTheExistingRow() {
        var requests = 0
        val schedules = SimulatorSchedules(friday, reply = {
            requests++
            FixtureReply.READBACK
        })
        schedules.confirm(requireNotNull(schedules.review(Action.CREATE, timing = weekly)))
        schedules.confirm(requireNotNull(schedules.review(Action.TOGGLE, schedules.state.value.rows.single())))
        val disabled = schedules.state.value.rows.single()
        assertFalse(disabled.enabled)
        assertEquals(2, requests)
        val enable = requireNotNull(schedules.review(Action.TOGGLE, disabled))
        assertEquals(2, requests)
        schedules.confirm(enable)
        schedules.confirm(enable)
        assertEquals(3, requests)
        val enabled = schedules.state.value.rows.single()
        assertEquals(disabled.id, enabled.id)
        assertEquals(weekly, enabled.timing)
        assertTrue(enabled.enabled)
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

    @Test fun staleToggleCannotOverwriteCompetingTimingOrRevision() {
        var requests = 0
        val schedules = SimulatorSchedules(Clock.fixed(Instant.EPOCH, ZoneOffset.UTC)) {
            requests++
            FixtureReply.DELAY_READBACK
        }
        val create = schedules.review(Action.CREATE, timing = Countdown(12))!!
        schedules.confirm(create)
        schedules.readback(create)
        val shown = schedules.state.value.rows.single()
        val edit = schedules.review(Action.EDIT, shown, Countdown(7))!!
        schedules.confirm(edit)
        schedules.readback(edit, ScheduleRow(shown.id, 3, Countdown(9), true, Instant.ofEpochSecond(540)))

        schedules.review(Action.TOGGLE, shown)?.let { toggle ->
            schedules.confirm(toggle)
            schedules.readback(toggle)
        }
        assertEquals("A stale revision must issue zero additional requests", 2, requests)
        assertEquals(Notice.CONFLICT, schedules.state.value.notice)
        assertEquals(listOf(shown), schedules.state.value.rows)

        schedules.refresh()
        val refreshed = schedules.state.value.rows.single()
        assertEquals(Countdown(9), refreshed.timing)
        assertEquals(3L, refreshed.revision)
        assertNull(schedules.review(Action.DELETE, shown))
        val toggle = schedules.review(Action.TOGGLE, refreshed)!!
        schedules.confirm(toggle)
        schedules.readback(toggle)
        assertEquals(refreshed.copy(enabled = false, revision = 4), schedules.state.value.rows.single())
        assertEquals(3, requests)
    }

    @Test fun competingEditAndStillPresentDeletionPreserveVerifiedRows() {
        for (action in listOf(Action.EDIT, Action.DELETE)) {
            val s = SimulatorSchedules(Clock.fixed(Instant.EPOCH, ZoneOffset.UTC)) { FixtureReply.DELAY_READBACK }
            val create = s.review(Action.CREATE, timing = Countdown(12))!!
            s.confirm(create)
            s.readback(create)
            val original = s.state.value.rows.single()
            val competing = ScheduleRow(original.id, 3, Countdown(9), true, Instant.ofEpochSecond(540))

            val review = s.review(action, original, Countdown(7))!!
            s.confirm(review)
            assertEquals(Notice.AWAITING_READBACK, s.state.value.notice)
            s.readback(review, competing)
            assertEquals(Notice.CONFLICT, s.state.value.notice)
            assertEquals(listOf(original), s.state.value.rows)

            val unrelated = s.review(Action.CREATE, timing = Countdown(2))!!
            s.confirm(unrelated)
            s.readback(unrelated)
            assertEquals(listOf(Countdown(12), Countdown(2)), s.state.value.rows.map { it.timing })
        }
    }
}
