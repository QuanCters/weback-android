package com.weback.robot.map.fixture

import kotlin.math.cos
import kotlin.math.sin

/** Explicit metadata from the Debug pose fixture. The position is an offset from the declared map origin. */
internal data class SyntheticPoseSample(
    val scope: SyntheticMapScope,
    val source: String,
    val coordinates: String,
    val headingUnits: String,
    val receivedMs: Long?,
    val x: Double,
    val y: Double,
    val heading: Double,
    val uncertaintyPixels: Double
) {
    fun project(current: SyntheticMapScope, nowMs: Long): ProjectedPose? {
        val receipt = receivedMs ?: return null
        if (source != "fixture-pose" || coordinates != "pixels-right-up" ||
            headingUnits != "degrees-clockwise-from-up" || current != scope || !scope.contains(scope.origin) ||
            receipt < 0L || nowMs < receipt || nowMs - receipt > FRESHNESS_MS ||
            !heading.isFinite() || !uncertaintyPixels.isFinite() || uncertaintyPixels < 0
        ) return null
        val pixel = RasterPoint(scope.origin.x + x, scope.origin.y - y)
        // Integer raster positions name pixel centers, half a cell from their leading edges.
        if (!scope.contains(pixel) || pixel.x + 0.5 >= scope.width || pixel.y + 0.5 >= scope.height) return null
        val degrees = ((heading % 360.0) + 360.0) % 360.0
        val radians = Math.toRadians(degrees)
        return ProjectedPose(pixel, RasterPoint(sin(radians), -cos(radians)), degrees, uncertaintyPixels)
    }

    private companion object {
        const val FRESHNESS_MS = 1000L
    }
}

internal data class ProjectedPose(
    val pixel: RasterPoint,
    val direction: RasterPoint,
    val headingDegrees: Double,
    val uncertaintyPixels: Double
)
