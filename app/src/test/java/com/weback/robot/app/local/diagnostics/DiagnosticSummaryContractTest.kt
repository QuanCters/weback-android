package com.weback.robot.app.local.diagnostics

import com.weback.robot.app.local.LocalCodecErrorCode
import com.weback.robot.app.local.LocalMapConnectionState
import com.weback.robot.app.local.LocalMapRepositoryState
import com.weback.robot.app.local.LocalMapTerminalReason
import com.weback.robot.domain.map.RasterSnapshot
import com.weback.robot.protocol.local.LocalStreamFailureCode
import com.weback.robot.protocol.local.LocalTelemetrySourceKind
import java.lang.reflect.Modifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class DiagnosticSummaryContractTest {
    @Test fun projectionContainsExactlyTheTwelveSignedFields() {
        val fields = DiagnosticSummary::class.java.declaredFields.filterNot { Modifier.isStatic(it.modifiers) }
        assertEquals(setOf("sourceKind", "connectionState", "terminalReason", "codecErrorCode",
            "streamErrorCode", "sessionGeneration", "mapCount", "auxCount", "trajCount",
            "lastFrameWidth", "lastFrameHeight", "sessionElapsedMs"), fields.map { it.name }.toSet())
        val names = LocalMapRepositoryState::class.java.declaredFields.map { it.name }
        assertFalse("Dimension getters must have no storage", names.any { it in setOf("lastFrameWidth", "lastFrameHeight") })
    }

    @Test fun immutableProjectionUsesOneObservationAndItsSessionClock() {
        val state = LocalMapRepositoryState(
            sourceKind = LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY,
            connectionState = LocalMapConnectionState.ERROR, terminalReason = LocalMapTerminalReason.STREAM_IO_ERROR,
            codecErrorCode = LocalCodecErrorCode.NONE, streamErrorCode = LocalStreamFailureCode.IO_FAILURE,
            currentSnapshot = RasterSnapshot(3, 2, byteArrayOf(4, 8, 15, 16, 23, 42)),
            sessionGeneration = 9, mapCount = 11, auxCount = 17, trajectoryCount = 3,
            mapAgeMs = 560, lastValidMapElapsedMs = 12875, sessionClockElapsedMs = 978
        )
        val originalHash = state.hashCode()
        val expected = DiagnosticSummary(LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY, LocalMapConnectionState.ERROR,
            LocalMapTerminalReason.STREAM_IO_ERROR, LocalCodecErrorCode.NONE, LocalStreamFailureCode.IO_FAILURE,
            9, 11, 17, 3, 3, 2, 978)
        repeat(1000) { assertEquals(expected, DiagnosticSummary.from(state)) }
        assertEquals(originalHash, state.hashCode())
        val empty = DiagnosticSummary.from(state.copy(currentSnapshot = null))
        assertNull(empty.lastFrameWidth)
        assertNull(empty.lastFrameHeight)
        assertEquals(19L, DiagnosticSummary.from(state, sessionAnchorMs = 101, nowMs = 120).sessionElapsedMs)
        assertEquals(0L, DiagnosticSummary.from(state, sessionAnchorMs = 101, nowMs = 100).sessionElapsedMs)
    }
}
