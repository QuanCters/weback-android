package com.weback.robot.domain.history

import org.junit.Assert.*
import org.junit.Test

class CleaningHistoryTest {
    private val first = HistoryEntry("A", "one", start = "2026-01-01T01:00:00+01:00",
        end = "2026-01-01T00:01:00Z", seconds = 60, squareMetres = 0.0)
    private val second = HistoryEntry("A", "two")
    private val other = HistoryEntry("B", "one")

    @Test fun unavailableAndEmptyAreDistinct() {
        val unavailable = CleaningHistory("A")
        val empty = CleaningHistory("A", HistoryFixture(emptyList()))
        assertFalse(unavailable.available)
        assertTrue(empty.available)
        for (history in listOf(unavailable, empty)) {
            assertTrue(history.rows.isEmpty())
            assertFalse(history.hasMore)
        }
    }

    @Test fun pagesAdvanceAcrossEmptyAndForeignPagesAndKeepFirstIdentity() {
        val pages = mutableListOf(emptyList(), listOf(other), listOf(first),
            listOf(first.copy(seconds = 900), second))
        val h = CleaningHistory("A", HistoryFixture(pages))
        pages.clear()
        assertTrue(h.rows.isEmpty())
        h.more()
        assertTrue(h.rows.isEmpty())
        h.more()
        h.select("one")
        h.more()
        assertEquals(listOf("one", "two"), h.rows.map { it.id })
        assertEquals(60L, h.selected?.seconds)
        assertFalse(h.hasMore)
        h.more()
        assertEquals(2, h.rows.size)
    }

    @Test fun fixtureSizeIsBounded() {
        assertThrows(IllegalArgumentException::class.java) { HistoryFixture(List(65) { emptyList() }) }
        assertThrows(IllegalArgumentException::class.java) { HistoryFixture(listOf(List(33) { first })) }
    }

    @Test fun partialMetricsKeepUnitsUtcAndUnknownOutcome() {
        val run = first.record()
        assertEquals("2026-01-01T00:00:00Z", run.startUtc.toString())
        assertEquals("2026-01-01T00:01:00Z", run.endUtc.toString())
        assertEquals(60L, run.seconds)
        assertEquals(0.0, run.squareMetres)
        assertNull(run.outcome)
        assertNull(first.copy(seconds = 90).record().seconds)
        val reversed = first.copy(end = "2025-12-31T23:59:00Z").record()
        assertNull(reversed.endUtc)
        assertNull(reversed.seconds)
        for (stamp in listOf("broken", "2026-01-01T01:00:00")) {
            assertNull(first.copy(start = stamp).record().startUtc)
        }
        assertNull(second.record().endUtc)
        assertNull(second.record().squareMetres)
        assertNull(first.copy(seconds = -1).record().seconds)
        for (area in listOf(-1.0, Double.NaN, Double.POSITIVE_INFINITY))
            assertNull(first.copy(squareMetres = area).record().squareMetres)
    }

    @Test fun cancellationFailureAndSuccessAreScopedToSelectedRow() {
        val source = HistoryFixture(listOf(listOf(first, other, second), listOf(first)))
        val h = CleaningHistory("A", source)
        h.select("one")
        h.requestRemoval()
        h.cancelRemoval()
        assertFalse(h.confirmRemoval())
        assertEquals("one", h.selected?.id)
        assertEquals(2, CleaningHistory("A", source).rows.size)
        h.requestRemoval()
        h.select("two")
        assertFalse(h.confirmRemoval())
        h.select("one")
        h.requestRemoval()
        val concurrent = CleaningHistory("A", source)
        concurrent.select("one")
        concurrent.requestRemoval()
        assertTrue(concurrent.confirmRemoval())
        assertFalse(h.confirmRemoval())
        assertEquals("one", h.selected?.id)
        concurrent.more()
        assertEquals(listOf("two"), concurrent.rows.map { it.id })
        assertNull(concurrent.selected)
        assertEquals(listOf("one"), CleaningHistory("B", source).rows.map { it.id })
        assertTrue(CleaningHistory("A", HistoryFixture(emptyList())).rows.isEmpty())
    }
}
