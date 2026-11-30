package com.weback.robot.app.local.diagnostics

import com.weback.robot.app.local.LocalDiagnosticCategory
import com.weback.robot.app.local.LocalDiagnosticEvent
import com.weback.robot.app.local.LocalDiagnosticLogger
import com.weback.robot.app.local.LocalMapConnectionState
import com.weback.robot.app.local.LocalMapRepository
import com.weback.robot.protocol.local.SyntheticReplayTelemetrySource
import com.weback.robot.ui.map.DiagnosticInspectorViewModel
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
}
