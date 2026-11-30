package com.weback.robot.app.local.diagnostics

import com.weback.robot.app.local.LocalMapConnectionState
import com.weback.robot.app.local.LocalMapRepositoryState
import com.weback.robot.app.local.LocalMapTerminalReason
import com.weback.robot.protocol.local.LocalTelemetrySourceKind
import org.junit.Assert.*
import org.junit.Test

class DiagnosticExportFormatTest {
    private val summary = DiagnosticSummary.from(LocalMapRepositoryState(
        sourceKind = LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY, connectionState = LocalMapConnectionState.DISCONNECTED,
        terminalReason = LocalMapTerminalReason.REMOTE_EOF, mapCount = 2, auxCount = 3, trajectoryCount = 4,
        sessionGeneration = 8, sessionClockElapsedMs = 913
    ))
    private fun event(t: Int) = "cat=SESSION_START state=CONNECTING gen=8 t=$t map=0 aux=0 traj=0"

    @Test fun completeDeterministicExportHasOnlyTheSignedMetrics() {
        val expected = """
            OBS001-EXPORT-V1
            source_kind=LIVE_LAN_READ_ONLY
            connection_state=DISCONNECTED
            terminal_reason=REMOTE_EOF
            codec_error_code=NONE
            stream_error_code=NULL
            session_generation=8
            map_count=2
            aux_count=3
            traj_count=4
            last_frame_width=NULL
            last_frame_height=NULL
            session_elapsed_ms=913
            history_begin
            cat=SESSION_START state=CONNECTING gen=8 t=0 map=0 aux=0 traj=0
            history_end
            truncated=false
        """.trimIndent()
        repeat(100) {
            assertEquals(expected, DiagnosticSummaryFormatter().format(summary, listOf(event(0))))
        }
    }

    @Test fun scalarFieldsAndHistoryEnvelopeFollowTheirRespectiveGrammars() {
        val scalar = Regex("""[a-z][a-z0-9_]*=(-?[0-9]+|[A-Z][A-Z0-9_]*|NULL)""")
        val keys = listOf("source_kind", "connection_state", "terminal_reason", "codec_error_code",
            "stream_error_code", "session_generation", "map_count", "aux_count", "traj_count",
            "last_frame_width", "last_frame_height", "session_elapsed_ms")
        val historyLine = "cat=SESSION_START state=CONNECTING gen=8 t=0 map=0 aux=0 traj=0"
        val lines = DiagnosticSummaryFormatter("Desk 7").format(summary, listOf(historyLine, "invalid")).lines()
        assertEquals("OBS001-EXPORT-V1", lines.first())
        val fields = lines.drop(1).take(12)
        assertEquals(keys, fields.map { it.substringBefore('=') })
        for (field in fields) assertTrue(field, scalar.matches(field))
        assertEquals(listOf("operator_label=Desk 7", "history_begin", historyLine, "history_end",
            "truncated=true", "truncated_reason=HISTORY_LIMIT_OR_INVALID_ENTRY"), lines.drop(13))
    }

    @Test fun newestBoundedWholeHistoryLinesSurviveAndInvalidEntriesAreExcluded() {
        val history = (1..260).map(::event)
        val text = DiagnosticSummaryFormatter().format(summary, history)
        val lines = text.substringAfter("history_begin\n").substringBefore("\nhistory_end").lines()
        assertEquals((61..260).map(::event), lines)
        assertTrue(lines.all { it.length <= 512 })
        assertTrue(text.length <= 131_072)
        assertTrue(text.contains("truncated=true"))
        assertTrue(text.contains("truncated_reason="))
        val bad = listOf("10.0.0.42", "x".repeat(513), event(1) + "\nssid=PRIVATE",
            event(2) + " reason=PRIVATE", event(3) + " dim=192.168.1.100")
        val rejected = DiagnosticSummaryFormatter().format(summary, bad)
        assertTrue(bad.none { it in rejected })
        assertTrue(rejected.contains("history_begin\nhistory_end\ntruncated=true"))
    }

    @Test fun optionalLabelCannotChangeLineStructureOrPublishAnAddress() {
        fun line(label: String) = DiagnosticSummaryFormatter(label).format(summary, emptyList()).lines()
            .singleOrNull { it.startsWith("operator_label=") }
        assertEquals("operator_label=Desk 7", line("Desk 7"))
        assertEquals("operator_label=_script_", line("<script>"))
        assertEquals("operator_label=a_b", line("a\nb"))
        assertNull(line("robot 192.168.10.20"))
        assertEquals("operator_label=" + "z".repeat(64), line("z".repeat(200)))
    }
}
