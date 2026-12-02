package com.weback.robot.app.local.diagnostics

import com.weback.robot.app.local.LocalCodecErrorCode
import com.weback.robot.app.local.LocalDiagnosticCategory
import com.weback.robot.app.local.LocalMapConnectionState
import com.weback.robot.app.local.LocalMapTerminalReason
import com.weback.robot.domain.map.HoslamFrameKind
import com.weback.robot.protocol.local.LocalStreamFailureCode

/** Accept only the logger's closed event grammar, even when the sink is substituted. */
internal object DiagnosticHistory {
    private inline fun <reified T : Enum<T>> names() = enumValues<T>().joinToString("|") { it.name }
    private const val number = "[0-9]{1,19}"
    private val entry = Regex(
        "cat=(?:${names<LocalDiagnosticCategory>()}) state=(?:${names<LocalMapConnectionState>()})" +
            " gen=$number t=$number map=$number aux=$number traj=$number" +
            "(?: kind=(?:${names<HoslamFrameKind>()}))?(?: off=$number)?(?: dim=${number}x$number)?" +
            "(?: codec=(?:${names<LocalCodecErrorCode>()}))?(?: stream=(?:${names<LocalStreamFailureCode>()}))?" +
            "(?: reason=(?:${names<LocalMapTerminalReason>()}))?"
    )

    fun bounded(entries: List<String>): List<String> =
        entries.takeLast(200).filter { it.length <= 512 && entry.matches(it) }
}

class DiagnosticSummaryFormatter(operatorLabel: String? = null) {
    private val label = operatorLabel?.take(64)?.takeIf { it.isNotBlank() && !address.containsMatchIn(it) }
        ?.replace(unsafeCharacter, "_")

    fun format(summary: DiagnosticSummary, entries: List<String>): String = buildString {
        appendLine("OBS001-EXPORT-V1")
        with(summary) {
            appendLine("source_kind=${sourceKind.name}")
            appendLine("connection_state=${connectionState.name}")
            appendLine("terminal_reason=${terminalReason.name}")
            appendLine("codec_error_code=${codecErrorCode.name}")
            appendLine("stream_error_code=${streamErrorCode?.name ?: "NULL"}")
            appendLine("session_generation=$sessionGeneration")
            appendLine("map_count=$mapCount")
            appendLine("aux_count=$auxCount")
            appendLine("traj_count=$trajCount")
            appendLine("last_frame_width=${lastFrameWidth ?: "NULL"}")
            appendLine("last_frame_height=${lastFrameHeight ?: "NULL"}")
            appendLine("session_elapsed_ms=$sessionElapsedMs")
        }
        label?.let { appendLine("operator_label=$it") }
        appendLine("history_begin")
        val safe = DiagnosticHistory.bounded(entries)
        safe.forEach { appendLine(it) }
        appendLine("history_end")
        val truncated = safe.size != entries.size
        append("truncated=$truncated")
        if (truncated) append("\ntruncated_reason=HISTORY_LIMIT_OR_INVALID_ENTRY")
    }

    private companion object {
        val unsafeCharacter = Regex("[^A-Za-z0-9 _.\\-]")
        val address = Regex("""(?:[0-9]{1,3}\.){3}[0-9]{1,3}""")
    }
}
