package com.weback.robot.app.local.diagnostics

import com.weback.robot.app.local.LocalDiagnosticCategory
import com.weback.robot.app.local.LocalDiagnosticEvent
import com.weback.robot.app.local.LocalDiagnosticLogger
import com.weback.robot.app.local.LocalMapConnectionState
import com.weback.robot.app.local.LocalMapRepository
import com.weback.robot.protocol.local.SyntheticReplayTelemetrySource
import com.weback.robot.ui.map.DiagnosticInspectorViewModel
import com.weback.robot.core.MonotonicClock
import com.weback.robot.protocol.local.LocalTelemetryEvent
import com.weback.robot.protocol.local.LocalTelemetrySourceKind
import com.weback.robot.protocol.local.LocalTelemetryStreamSource
import com.weback.robot.protocol.local.LocalStreamFailureCode
import com.weback.robot.protocol.local.codec.HoslamTestFixtures
import com.weback.robot.testutils.TestDispatcherProvider
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class DiagnosticMemoryBoundsTest {
    @Test fun repeatedRefreshAndCopyLeaveOnlyTheBoundedSessionHistory() {
        val logger = LocalDiagnosticLogger()
        val source = SyntheticReplayTelemetrySource(fixtureBytesProvider = { byteArrayOf() })
        LocalMapRepository(source, diagnosticLogger = logger).use { repo ->
            for (i in 1..260) logger.log(LocalDiagnosticEvent(LocalDiagnosticCategory.MAP_DECODED,
                LocalMapConnectionState.STREAMING, mapCount = i.toLong()))
            val baseline = logger.snapshotEntries()
            assertEquals(200, baseline.size)
            assertTrue(baseline.first().contains(" map=61 "))
            assertTrue(baseline.last().contains(" map=260 "))
            assertTrue(baseline.all { it.length <= 512 })
            repeat(500) {
                val vm = DiagnosticInspectorViewModel(repo)
                assertEquals(baseline, vm.historyFor(0))
                assertEquals(0L, vm.currentSummary().sessionGeneration)
            }
            val vm = DiagnosticInspectorViewModel(repo)
            var copies = 0
            assertNull(vm.copy(vm.currentSummary(), true, null) { text ->
                copies++
                assertEquals(baseline, text.lines().dropWhile { it != "history_begin" }
                    .drop(1).takeWhile { it != "history_end" })
            })
            assertEquals(1, copies)
            assertEquals(baseline, logger.snapshotEntries())
            InspectorSources.exclude("MutableList", "MutableSet", "MutableMap", "ArrayList", "HashMap", "ArrayDeque")
            val mutableField = Regex("""\bvar\s+\w+\s*:\s*(?:List|Map|Set|Collection)\s*<""")
            for (file in InspectorSources.files) assertFalse(file.name, mutableField.containsMatchIn(file.readText()))
            for (type in listOf(DiagnosticInspectorViewModel::class.java, DiagnosticSummary::class.java,
                    DiagnosticSummaryFormatter::class.java)) {
                assertTrue(type.name, type.declaredFields.none { Collection::class.java.isAssignableFrom(it.type) ||
                    Map::class.java.isAssignableFrom(it.type) })
            }
        }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test fun oldCallbackAfterRolloverCannotAppendHistoryOrChangeExport() = runTest {
        val collectors = mutableListOf<FlowCollector<LocalTelemetryEvent>>()
        val source = object : LocalTelemetryStreamSource {
            override val sourceKind = LocalTelemetrySourceKind.SYNTHETIC_REPLAY
            override fun openStream() = object : Flow<LocalTelemetryEvent> {
                override suspend fun collect(collector: FlowCollector<LocalTelemetryEvent>) {
                    collectors.add(collector)
                    awaitCancellation()
                }
            }
            override fun close() = Unit
        }
        val dispatchers = TestDispatcherProvider(StandardTestDispatcher(testScheduler))
        LocalMapRepository(source, dispatchers, MonotonicClock { 0L }).use { repo ->
            val vm = DiagnosticInspectorViewModel(repo)
            repo.startSession()
            testScheduler.runCurrent()
            val old = collectors.single()
            old.emit(LocalTelemetryEvent.Connected())
            old.emit(LocalTelemetryEvent.StreamFailure(LocalStreamFailureCode.IO_FAILURE))
            repo.restartReplay()
            testScheduler.runCurrent()
            val active = collectors.last()
            active.emit(LocalTelemetryEvent.Connected())
            assertTrue(vm.historyFor(2).any { " gen=1 " in it && " reason=STREAM_IO_ERROR" in it })
            val bytes = HoslamTestFixtures.buildMapFrameBytes(2, 2, byteArrayOf(1, 2, 3, 4))
            val frame = LocalTelemetryEvent.BytesChunk(bytes)
            repeat(260) { active.emit(frame) }
            val kept = vm.historyFor(2)
            assertEquals(200, kept.size)
            for ((index, row) in kept.withIndex()) {
                val count = 61 + index
                val offset = (count - 1) * bytes.size
                assertEquals("cat=MAP_DECODED state=STREAMING gen=2 t=0 map=$count aux=0 traj=0 kind=MAP off=$offset dim=2x2", row)
            }
            old.emit(LocalTelemetryEvent.StreamFailure(LocalStreamFailureCode.TRUST_REJECTED))
            assertEquals(kept, vm.historyFor(2))
            assertEquals(260L, vm.currentSummary().mapCount)
            var copies = 0
            assertNull(vm.copy(vm.currentSummary(), true, null) { text ->
                copies++
                assertEquals(kept, text.lines().dropWhile { it != "history_begin" }.drop(1).takeWhile { it != "history_end" })
                assertFalse("TRUST_REJECTED" in text)
            })
            assertEquals(1, copies)
        }
    }
}
