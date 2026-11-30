package com.weback.robot.domain.history

import java.time.Duration
import java.time.Instant
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException

/** Local fixture schema. Its units and outcomes apply only to explicitly supplied fixture records. */
data class HistoryEntry(
    val device: String,
    val id: String,
    val start: String? = null,
    val end: String? = null,
    val seconds: Long? = null,
    val squareMetres: Double? = null,
    val outcome: HistoryOutcome? = null
) {
    internal fun record(): HistoryRecord {
        val from = start.instantOrNull()
        val until = end.instantOrNull()
        val reversed = from != null && until != null && until < from
        val span = if (from != null && until != null) Duration.between(from, until) else null
        return HistoryRecord(id, from, until.takeUnless { reversed },
            seconds?.takeIf { it >= 0 && (span == null || span == Duration.ofSeconds(it)) },
            squareMetres?.takeIf { it.isFinite() && it >= 0 }, outcome)
    }

    private fun String?.instantOrNull(): Instant? = try {
        this?.let { OffsetDateTime.parse(it).toInstant() }
    } catch (_: DateTimeParseException) {
        null
    }
}

enum class HistoryOutcome { Completed, Interrupted }

data class HistoryRecord(
    val id: String, val startUtc: Instant?, val endUtc: Instant?,
    val seconds: Long?, val squareMetres: Double?, val outcome: HistoryOutcome?
)

/** Stable page slots. Removing a key hides every occurrence without shifting any cursor. */
class HistoryFixture(pages: List<List<HistoryEntry>>) {
    init {
        require(pages.size <= 64 && pages.all { it.size <= 32 })
        require(pages.all { page -> page.all {
            it.device.isNotBlank() && it.device.length <= 128 && it.id.isNotBlank() && it.id.length <= 128 &&
                (it.start?.length ?: 0) <= 64 && (it.end?.length ?: 0) <= 64
        } })
    }

    private val slots = pages.map { it.toList() }
    private val removed = mutableSetOf<Pair<String, String>>()
    internal val pageCount = slots.size

    @Synchronized
    internal fun page(device: String, index: Int) =
        slots[index].filter { it.device == device && (device to it.id) !in removed }

    @Synchronized
    internal fun remove(device: String, id: String): Boolean =
        slots.any { page -> page.any { it.device == device && it.id == id } } && removed.add(device to id)
}

internal data class HistoryView(
    val rows: List<HistoryRecord> = emptyList(),
    val selected: HistoryRecord? = null,
    val hasMore: Boolean = false,
    val confirming: Boolean = false,
    val removalFailed: Boolean = false
)

/** Confined to the calling UI thread. Opening a different device creates a separate selection. */
internal class CleaningHistory(private val device: String, private val fixture: HistoryFixture? = null) {
    private var cursor = 0
    var state = HistoryView(hasMore = (fixture?.pageCount ?: 0) > 0)
        private set
    val available = fixture != null
    val rows get() = state.rows
    val selected get() = state.selected
    val hasMore get() = state.hasMore

    init { more() }

    fun more() {
        if (fixture == null || !hasMore) return
        val page = fixture.page(device, cursor++)
        state = state.copy(
            rows = (rows + page.map { it.record() }).distinctBy { it.id },
            hasMore = cursor < fixture.pageCount
        )
    }

    fun select(id: String?) {
        state = state.copy(selected = rows.find { it.id == id },
            confirming = false, removalFailed = false)
    }

    fun requestRemoval() {
        state = state.copy(confirming = selected != null, removalFailed = false)
    }

    fun cancelRemoval() {
        state = state.copy(confirming = false)
    }

    fun confirmRemoval(): Boolean {
        val record = selected ?: return false
        if (!state.confirming) return false
        val removed = fixture?.remove(device, record.id) == true
        state = if (removed) state.copy(
            rows = rows.filterNot { it.id == record.id }, selected = null, confirming = false
        ) else state.copy(confirming = false, removalFailed = true)
        return removed
    }
}
