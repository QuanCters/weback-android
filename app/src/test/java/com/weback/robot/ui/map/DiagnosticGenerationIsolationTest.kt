package com.weback.robot.ui.map

import com.weback.robot.app.local.LocalMapRepositoryState
import com.weback.robot.app.local.ReplayClockFixture
import com.weback.robot.app.local.diagnostics.DiagnosticSummary
import com.weback.robot.protocol.local.LocalStreamFailureCode
import com.weback.robot.protocol.local.LocalTelemetryEvent
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import org.junit.Assert.*
import org.junit.Test

class DiagnosticGenerationIsolationTest {
    @Test fun generationIsCopiedFromTheSameObservationAsEveryCounter() {
        val old = LocalMapRepositoryState(sessionGeneration = 7, mapCount = 19)
        val next = old.copy(sessionGeneration = 8)
        assertEquals(7L, DiagnosticSummary.from(old).sessionGeneration)
        assertEquals(8L, DiagnosticSummary.from(next).sessionGeneration)
        assertEquals(DiagnosticSummary.from(old).copy(sessionGeneration = 8), DiagnosticSummary.from(next))
    }

    @Test fun synchronousDeliveryFinishesUnderTheGenerationItClaims() {
        ReplayClockFixture().use { fixture ->
            val vm = DiagnosticInspectorViewModel(fixture.repo)
            val displayed = vm.currentSummary()
            val starting = CountDownLatch(1)
            val deliveredAt = AtomicLong(-1)
            val transition = Thread {
                starting.countDown()
                fixture.repo.stopSession()
            }
            assertNull(vm.copy(displayed, false, null) {
                transition.start()
                assertTrue(starting.await(5, TimeUnit.SECONDS))
                // Wait for the attempted transition to finish or contend for the repository monitor.
                val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
                while (transition.isAlive && transition.state != Thread.State.BLOCKED && System.nanoTime() < deadline) {
                    Thread.yield()
                }
                assertTrue(!transition.isAlive || transition.state == Thread.State.BLOCKED)
                deliveredAt.set(fixture.repo.state.value.sessionGeneration)
            })
            transition.join(5000)
            assertFalse(transition.isAlive)
            assertEquals(displayed.sessionGeneration, deliveredAt.get())
            assertTrue(fixture.repo.state.value.sessionGeneration > deliveredAt.get())
        }
    }

    @Test fun previousGenerationCannotBeCopiedAndItsFailureIsOnlyHistorical() {
        ReplayClockFixture().use { fixture ->
            val vm = DiagnosticInspectorViewModel(fixture.repo)
            fixture.connected()
            fixture.event(LocalTelemetryEvent.StreamFailure(LocalStreamFailureCode.IO_FAILURE))
            val failed = vm.currentSummary()
            assertEquals(1L, failed.sessionGeneration)
            assertEquals("ERROR", failed.connectionState.name)
            fixture.repo.startSession()
            fixture.scheduler.runCurrent()
            fixture.mapped()
            val active = vm.currentSummary()
            assertEquals(2L, active.sessionGeneration)
            assertEquals("STREAMING", active.connectionState.name)
            assertEquals(DiagnosticExportRejection.STALE_GENERATION,
                vm.copy(failed, true, null) { fail("Wrote an obsolete summary") })
            var text = ""
            assertNull(vm.copy(active, true, null) { text = it })
            val lines = text.lines()
            assertEquals(listOf("terminal_reason=NONE"), lines.filter { it.startsWith("terminal_reason=") })
            val oldErrors = lines.filter { "STREAM_IO_ERROR" in it }
            assertTrue(oldErrors.isNotEmpty())
            assertTrue(oldErrors.all { it.startsWith("cat=") && " gen=1 " in it })
            assertTrue("map_count=1" in lines)
        }
    }
}
