package com.weback.robot.app.local.diagnostics

import com.weback.robot.app.local.LocalCodecErrorCode
import com.weback.robot.app.local.LocalMapConnectionState
import com.weback.robot.app.local.LocalMapRepositoryState
import com.weback.robot.app.local.LocalMapTerminalReason
import com.weback.robot.protocol.local.LocalStreamFailureCode
import com.weback.robot.protocol.local.LocalTelemetrySourceKind

data class DiagnosticSummary(
    val sourceKind: LocalTelemetrySourceKind,
    val connectionState: LocalMapConnectionState,
    val terminalReason: LocalMapTerminalReason,
    val codecErrorCode: LocalCodecErrorCode,
    val streamErrorCode: LocalStreamFailureCode?,
    val sessionGeneration: Long,
    val mapCount: Long,
    val auxCount: Long,
    val trajCount: Long,
    val lastFrameWidth: Int?,
    val lastFrameHeight: Int?,
    val sessionElapsedMs: Long
) {
    companion object {
        /** The repository already publishes session-relative time from its generation's clock. */
        fun from(
            state: LocalMapRepositoryState,
            sessionAnchorMs: Long = 0L,
            nowMs: Long = state.sessionClockElapsedMs
        ) = DiagnosticSummary(
            sourceKind = state.sourceKind,
            connectionState = state.connectionState,
            terminalReason = state.terminalReason,
            codecErrorCode = state.codecErrorCode,
            streamErrorCode = state.streamErrorCode,
            sessionGeneration = state.sessionGeneration,
            mapCount = state.mapCount,
            auxCount = state.auxCount,
            trajCount = state.trajectoryCount,
            lastFrameWidth = state.lastFrameWidth,
            lastFrameHeight = state.lastFrameHeight,
            sessionElapsedMs = (nowMs - sessionAnchorMs).coerceAtLeast(0L)
        )
    }
}
