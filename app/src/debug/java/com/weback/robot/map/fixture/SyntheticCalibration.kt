package com.weback.robot.map.fixture

import kotlin.math.abs
import kotlin.math.hypot

internal data class RasterPoint(val x: Double, val y: Double)
internal data class CentimetrePoint(val x: Double, val y: Double)
internal data class Landmark(val pixel: RasterPoint, val world: CentimetrePoint)
internal data class SyntheticMapScope(
    val model: String,
    val firmware: String,
    val mapId: String,
    val width: Int,
    val height: Int,
    val origin: RasterPoint,
    val generation: Long
) {
    fun contains(pixel: RasterPoint): Boolean =
        pixel.x >= 0 && pixel.x < width && pixel.y >= 0 && pixel.y < height
}

/** Affine calibration for a declared Debug fixture. Pixels use the raster's top-left origin. */
internal class SyntheticCalibration private constructor(
    private val scope: SyntheticMapScope,
    private val anchor: Landmark,
    private val xPerPixelX: Double,
    private val xPerPixelY: Double,
    private val yPerPixelX: Double,
    private val yPerPixelY: Double,
    val toleranceCm: Double,
    heldOut: Landmark
) {
    val heldOutErrorCm: Double = project(scope, heldOut.pixel)?.let {
        hypot(it.x - heldOut.world.x, it.y - heldOut.world.y)
    } ?: Double.POSITIVE_INFINITY

    fun project(current: SyntheticMapScope, pixel: RasterPoint): CentimetrePoint? {
        if (current != scope || !scope.contains(pixel)) return null
        val x = pixel.x - anchor.pixel.x
        val y = pixel.y - anchor.pixel.y
        val point = CentimetrePoint(
            anchor.world.x + xPerPixelX * x + xPerPixelY * y,
            anchor.world.y + yPerPixelX * x + yPerPixelY * y
        )
        return point.takeIf { it.x.isFinite() && it.y.isFinite() }
    }

    companion object {
        fun fit(
            scope: SyntheticMapScope,
            anchors: List<Landmark>,
            heldOut: Landmark,
            toleranceCm: Double
        ): SyntheticCalibration? {
            if (anchors.size != 3 || !toleranceCm.isFinite() || toleranceCm < 0 ||
                !scope.origin.x.isFinite() || !scope.origin.y.isFinite() ||
                anchors.any {
                    !scope.contains(it.pixel) ||
                        (it.pixel.x == heldOut.pixel.x && it.pixel.y == heldOut.pixel.y) ||
                        (it.world.x == heldOut.world.x && it.world.y == heldOut.world.y)
                }
            ) return null

            val (origin, first, second) = anchors.sortedWith(compareBy({ it.pixel.x }, { it.pixel.y }))
            val pixelX1 = first.pixel.x - origin.pixel.x
            val pixelY1 = first.pixel.y - origin.pixel.y
            val pixelX2 = second.pixel.x - origin.pixel.x
            val pixelY2 = second.pixel.y - origin.pixel.y
            val worldX1 = first.world.x - origin.world.x
            val worldY1 = first.world.y - origin.world.y
            val worldX2 = second.world.x - origin.world.x
            val worldY2 = second.world.y - origin.world.y
            val pixelDet = determinant(pixelX1, pixelY1, pixelX2, pixelY2) ?: return null
            determinant(worldX1, worldY1, worldX2, worldY2) ?: return null

            val fit = SyntheticCalibration(
                scope, origin,
                (worldX1 * pixelY2 - worldX2 * pixelY1) / pixelDet,
                (pixelX1 * worldX2 - pixelX2 * worldX1) / pixelDet,
                (worldY1 * pixelY2 - worldY2 * pixelY1) / pixelDet,
                (pixelX1 * worldY2 - pixelX2 * worldY1) / pixelDet,
                toleranceCm, heldOut
            )
            return fit.takeIf { it.heldOutErrorCm <= toleranceCm }
        }

        private fun determinant(x1: Double, y1: Double, x2: Double, y2: Double): Double? {
            val det = x1 * y2 - x2 * y1
            // Normalize double area by the longest side squared, independent of the chosen vertex.
            val longestSide = maxOf(hypot(x1, y1), hypot(x2, y2), hypot(x1 - x2, y1 - y2))
            return det.takeIf { det.isFinite() && abs(det) / longestSide / longestSide > 1e-12 }
        }
    }
}

internal enum class OccupancyLabel { FREE, OBSTACLE, UNKNOWN }

internal class SyntheticOccupancy(labels: Map<Int, OccupancyLabel>) {
    private val labels = labels.toMap()

    fun label(pixel: Byte): OccupancyLabel = labels[pixel.toInt() and 0xff] ?: OccupancyLabel.UNKNOWN
}
