package com.weback.robot.app.local.diagnostics

import com.weback.robot.security.ObsSlice
import org.junit.Assert.assertFalse
import org.junit.Test

internal object InspectorSources {
    private val root = ObsSlice.root.resolve("app/src/main/java/com/weback/robot")
    val files get() = root.resolve("app/local/diagnostics").walkTopDown()
        .filter { it.isFile && it.extension == "kt" }.toList() + listOf(
            root.resolve("ui/map/DiagnosticInspectorViewModel.kt"),
            root.resolve("ui/map/DiagnosticInspectorScreen.kt")
        )

    fun exclude(vararg tokens: String) {
        for (file in files) {
            val source = file.readText()
            for (token in tokens) assertFalse("${file.name} contains $token", token in source)
        }
    }
}

class DiagnosticInspectorReadOnlyScanTest {
    @Test fun rejectsSessionAndSinkMutations() {
        InspectorSources.exclude("startSession", "startLiveSession", "stopSession", "onScreenExit",
            "updateTargetHost", "startReplay", "playOrResumeReplay", "pauseReplay", "restartReplay",
            "refreshClock", ".clear()", ".close()")
    }
}
