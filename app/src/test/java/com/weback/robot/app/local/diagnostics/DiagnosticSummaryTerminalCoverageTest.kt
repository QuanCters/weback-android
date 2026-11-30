package com.weback.robot.app.local.diagnostics

import com.weback.robot.app.local.LocalMapConnectionState
import com.weback.robot.app.local.LocalMapRepositoryState
import com.weback.robot.app.local.LocalMapTerminalReason
import org.junit.Assert.assertEquals
import org.junit.Test

class DiagnosticSummaryTerminalCoverageTest {
    @Test fun eachOriginalTerminalReasonIsProjectedVerbatim() {
        val reasons = listOf("NONE", "USER_STOPPED", "EOF_BEFORE_FIRST_MAP", "REMOTE_EOF",
            "SESSION_LIMIT_REACHED", "BACKGROUNDED", "CONFIG_CHANGE_RECONNECT_REQUIRED", "CODEC_ERROR",
            "STREAM_IO_ERROR", "FIRST_MAP_TIMEOUT", "IN_FRAME_TIMEOUT", "ASSET_LOAD_FAILED",
            "TRUST_REJECTED", "CONNECT_TIMEOUT")
        assertEquals(reasons.toSet(), LocalMapTerminalReason.entries.map { it.name }.toSet())
        for (name in reasons) {
            val state = LocalMapRepositoryState(connectionState = LocalMapConnectionState.DISCONNECTED,
                terminalReason = LocalMapTerminalReason.valueOf(name))
            assertEquals(name, DiagnosticSummary.from(state).terminalReason.name)
        }
    }
}
