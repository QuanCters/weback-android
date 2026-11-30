package com.weback.robot.app.local.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Test

class DiagnosticExportContractTest {
    @Test fun formatterTakesOnlyAProjectionAndHistoryAndReturnsText() {
        val method = DiagnosticSummaryFormatter::class.java.declaredMethods.single { it.name == "format" }
        assertEquals(listOf(DiagnosticSummary::class.java, List::class.java), method.parameterTypes.toList())
        assertEquals(String::class.java, method.returnType)
    }

    @Test fun copyingCannotBeScheduledByCompositionOrLifecycle() {
        InspectorSources.exclude("LaunchedEffect", "DisposableEffect", "rememberCoroutineScope",
            "init {", "override fun onCreate", "override fun onStart", "override fun onResume")
    }
}
