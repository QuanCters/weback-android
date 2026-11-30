package com.weback.robot.ui.map

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.weback.robot.app.local.LocalMapRepository
import com.weback.robot.app.local.diagnostics.DiagnosticHistory
import com.weback.robot.app.local.diagnostics.DiagnosticSummary
import com.weback.robot.app.local.diagnostics.DiagnosticSummaryFormatter
import kotlinx.coroutines.flow.map

enum class DiagnosticExportRejection { STALE_GENERATION }

class DiagnosticInspectorViewModel(private val repository: LocalMapRepository) : ViewModel() {
    val summaries = repository.state.map { DiagnosticSummary.from(it) }

    fun currentSummary() = DiagnosticSummary.from(repository.state.value)

    fun historyFor(generation: Long): List<String> {
        val entries = repository.diagnosticSink.snapshotEntries()
        return if (repository.state.value.sessionGeneration == generation) {
            DiagnosticHistory.bounded(entries)
        } else emptyList()
    }

    fun copy(
        displayed: DiagnosticSummary,
        includeHistory: Boolean,
        operatorLabel: String?,
        writeText: (String) -> Unit
    ): DiagnosticExportRejection? {
        val generation = displayed.sessionGeneration
        if (repository.state.value.sessionGeneration != generation) return DiagnosticExportRejection.STALE_GENERATION
        val entries = if (includeHistory) repository.diagnosticSink.snapshotEntries() else emptyList()
        val text = DiagnosticSummaryFormatter(operatorLabel).format(displayed, entries)
        val delivered = repository.withDiagnosticGeneration(generation) { writeText(text) }
        return if (delivered) null else DiagnosticExportRejection.STALE_GENERATION
    }

    class Factory(private val repository: LocalMapRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass == DiagnosticInspectorViewModel::class.java)
            return DiagnosticInspectorViewModel(repository) as T
        }
    }
}
