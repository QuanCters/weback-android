package com.weback.robot.app.local.diagnostics

import com.weback.robot.security.ObsSlice
import org.junit.Assert.assertEquals
import org.junit.Test

class DiagnosticInspectorNoRasterAccessTest {
    @Test fun screenProjectionAndExportCannotAccessPixels() {
        InspectorSources.exclude("copyPixels", "rasterSha256", "copyOpaqueMetadata", "Bitmap",
            "ImageBitmap", "asImageBitmap", "currentSnapshot")
    }

    @Test fun onlyTheApprovedDimensionGettersWereAddedToRepositoryState() {
        val path = "app/src/main/java/com/weback/robot/app/local/LocalMapModels.kt"
        val baseline = ObsSlice.blob(ObsSlice.start, path).decodeToString()
        val anchor = "    val isLive: Boolean"
        check(baseline.split(anchor).size == 2)
        val getters = """
            |    val lastFrameWidth: Int?
            |        get() = currentSnapshot?.width
            |
            |    val lastFrameHeight: Int?
            |        get() = currentSnapshot?.height
            |
            |
        """.trimMargin()
        assertEquals(baseline.replace(anchor, getters + anchor), ObsSlice.candidate(path).decodeToString())
    }
}
