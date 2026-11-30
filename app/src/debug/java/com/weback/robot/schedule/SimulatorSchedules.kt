package com.weback.robot.schedule

import java.time.Clock
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal val scheduleZone = ZoneId.of("America/New_York")

internal sealed interface Timing {
    fun next(clock: Clock): Instant?
}

internal data class Countdown(val minutes: Int) : Timing {
    override fun next(clock: Clock): Instant? =
        if (minutes > 0) clock.instant().plusSeconds(minutes * 60L) else null
}

internal data class Weekly(val day: DayOfWeek, val time: LocalTime) : Timing {
    override fun next(clock: Clock): Instant? {
        if (time.second != 0 || time.nano != 0) return null
        val now = clock.instant().atZone(scheduleZone)
        var candidate = now.toLocalDate().with(TemporalAdjusters.nextOrSame(day)).atTime(time)
        val offsets = scheduleZone.rules.getValidOffsets(candidate)
        if (offsets.isEmpty()) {
            if (candidate > now.toLocalDateTime()) return null
        } else if (offsets.any { candidate.toInstant(it) > now.toInstant() }) {
            return offsets.singleOrNull()?.let { candidate.toInstant(it) }
        }
        candidate = candidate.plusWeeks(1)
        val offset = scheduleZone.rules.getValidOffsets(candidate).singleOrNull() ?: return null
        return candidate.toInstant(offset)
    }
}

internal enum class Action { CREATE, EDIT, TOGGLE, DELETE }
internal enum class FixtureReply { READBACK, DELAY_READBACK, CONFLICT, FAIL }
internal enum class Notice { VERIFIED, AWAITING_READBACK, CONFLICT, FAILED, EXPIRED }
internal data class ScheduleRow(
    val id: Long, val revision: Long, val timing: Timing, val enabled: Boolean, val occurrence: Instant
)
internal class Review(val action: Action, val row: ScheduleRow)
internal data class ScheduleState(
    val rows: List<ScheduleRow> = emptyList(), val notice: Notice? = null, val available: Boolean = true
)

internal class SimulatorSchedules(
    private val clock: Clock = Clock.systemUTC(),
    private val capabilities: Set<Action> = Action.entries.toSet(),
    private val lifetime: Job? = null,
    private val reply: () -> FixtureReply = { FixtureReply.READBACK }
) {
    private val fixture = mutableMapOf<Long, ScheduleRow>()
    private val changes = MutableStateFlow(ScheduleState())
    val state = changes.asStateFlow()
    private var nextId = 1L
    private var pending: Review? = null
    private var accepted: Review? = null

    init {
        // A child with no work completes on cancellation even while transport workers wind down.
        lifetime?.let { Job(it) }?.invokeOnCompletion {
            synchronized(this) {
                pending = null
                accepted = null
                fixture.clear()
                changes.value = ScheduleState(available = false)
            }
        }
    }

    @Synchronized
    fun review(action: Action, row: ScheduleRow? = null, timing: Timing? = null): Review? {
        if (lifetime?.isActive == false || action !in capabilities || accepted != null) return null
        if ((action == Action.CREATE) != (row == null)) return null
        if (row != null && state.value.rows.none { it === row }) return null
        if (row != null && fixture[row.id] != row) {
            changes.value = state.value.copy(notice = Notice.CONFLICT)
            return null
        }
        val proposed = when (action) {
            Action.CREATE, Action.EDIT -> {
                val occurrence = timing?.next(clock) ?: return null
                if (fixture.values.any { it.id != row?.id && it.timing == timing }) return null
                ScheduleRow(row?.id ?: nextId++, (row?.revision ?: 0) + 1,
                    timing, row?.enabled ?: true, occurrence)
            }
            Action.TOGGLE -> {
                val original = requireNotNull(row)
                val occurrence = if (original.enabled) original.occurrence else original.timing.next(clock) ?: return null
                original.copy(enabled = !original.enabled, revision = original.revision + 1, occurrence = occurrence)
            }
            Action.DELETE -> requireNotNull(row)
        }
        return Review(action, proposed).also { pending = it }
    }

    @Synchronized
    fun cancel(review: Review) {
        if (pending === review) pending = null
    }

    @Synchronized
    fun refresh() {
        if (lifetime?.isActive == false || accepted != null) return
        pending = null
        changes.value = ScheduleState(fixture.values.toList(), Notice.VERIFIED)
    }

    @Synchronized
    fun confirm(review: Review) {
        if (lifetime?.isActive == false || pending !== review) return
        pending = null
        val row = review.row
        if (review.action != Action.DELETE && row.enabled && row.occurrence <= clock.instant()) {
            changes.value = state.value.copy(notice = Notice.EXPIRED)
            return
        }
        val answer = reply()
        if (lifetime?.isActive == false) return
        when (answer) {
            FixtureReply.CONFLICT -> changes.value = state.value.copy(notice = Notice.CONFLICT)
            FixtureReply.FAIL -> changes.value = state.value.copy(notice = Notice.FAILED)
            FixtureReply.READBACK, FixtureReply.DELAY_READBACK -> {
                if (review.action == Action.DELETE) fixture.remove(row.id) else fixture[row.id] = row
                accepted = review
                changes.value = state.value.copy(notice = Notice.AWAITING_READBACK)
                if (answer == FixtureReply.READBACK) readback(review)
            }
        }
    }

    @Synchronized
    fun readback(review: Review) = readback(review, fixture[review.row.id])

    @Synchronized
    fun readback(review: Review, observed: ScheduleRow?) {
        if (lifetime?.isActive == false || accepted !== review) return
        accepted = null
        val expected = review.row.takeUnless { review.action == Action.DELETE }
        if (observed != null && observed.id != review.row.id) {
            changes.value = state.value.copy(notice = Notice.CONFLICT)
            return
        }
        if (observed == null) fixture.remove(review.row.id) else fixture[observed.id] = observed
        if (observed != expected) {
            changes.value = state.value.copy(notice = Notice.CONFLICT)
            return
        }
        val rows = state.value.rows.associateByTo(linkedMapOf()) { it.id }
        if (observed == null) rows.remove(review.row.id) else rows[observed.id] = observed
        changes.value = ScheduleState(rows.values.toList(), Notice.VERIFIED)
    }
}
