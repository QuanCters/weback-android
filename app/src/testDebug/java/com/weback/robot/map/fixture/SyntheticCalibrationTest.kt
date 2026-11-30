package com.weback.robot.map.fixture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SyntheticCalibrationTest {
    private val scope = SyntheticMapScope("sample laser", "fixture v1", "map A", 4, 3, RasterPoint(0.0, 0.0), 7)
    private val anchors = listOf(
        Landmark(RasterPoint(0.0, 0.0), CentimetrePoint(10.0, 20.0)),
        Landmark(RasterPoint(2.0, 0.0), CentimetrePoint(14.0, 20.0)),
        Landmark(RasterPoint(0.0, 2.0), CentimetrePoint(10.0, 16.0))
    )
    private val heldOut = Landmark(RasterPoint(3.0, 1.0), CentimetrePoint(16.0, 18.0))

    @Test fun onlyAnIndependentLandmarkWithinToleranceQualifiesTheFit() {
        val calibration = requireNotNull(SyntheticCalibration.fit(scope, anchors, heldOut, 0.25))
        assertEquals(CentimetrePoint(16.0, 18.0), calibration.project(scope, RasterPoint(3.0, 1.0)))
        assertEquals(CentimetrePoint(12.0, 16.0), calibration.project(scope, RasterPoint(1.0, 2.0)))
        assertNotNull(SyntheticCalibration.fit(scope, anchors, heldOut.copy(world = CentimetrePoint(16.25, 18.0)), 0.25))
        assertNull(SyntheticCalibration.fit(scope, anchors, heldOut.copy(world = CentimetrePoint(16.5, 18.0)), 0.25))
        assertNull(SyntheticCalibration.fit(scope, anchors, anchors.first(), 0.25))
    }

    @Test fun degenerateAndNonfiniteModelsProduceNoCalibration() {
        val collinearPixels = anchors.dropLast(1) + anchors.last().copy(pixel = RasterPoint(1.0, 0.0))
        val collinearWorld = anchors.dropLast(1) + anchors.last().copy(world = CentimetrePoint(12.0, 20.0))
        assertNull(SyntheticCalibration.fit(scope, collinearPixels, heldOut, 0.25))
        assertNull(SyntheticCalibration.fit(scope, collinearWorld, heldOut, 0.25))
        assertNull(SyntheticCalibration.fit(scope, anchors, heldOut.copy(world = CentimetrePoint(Double.NaN, 18.0)), 0.25))
        assertNull(SyntheticCalibration.fit(scope, anchors, heldOut, Double.POSITIVE_INFINITY))
    }

    @Test fun shiftedPixelCannotReuseATrainingWorldLandmarkWithinTolerance() {
        val near = RasterPoint(0.0625, 0.0)
        assertNull(SyntheticCalibration.fit(scope, anchors, Landmark(near, CentimetrePoint(10.0, 20.0)), 0.25))
        val translated = anchors.map { it.copy(world = CentimetrePoint(it.world.x - 10.0, it.world.y - 20.0)) }
        assertNull(SyntheticCalibration.fit(scope, translated, Landmark(near, CentimetrePoint(-0.0, 0.0)), 0.25))
        assertNotNull(SyntheticCalibration.fit(scope, translated, Landmark(near, CentimetrePoint(0.125, 0.0)), 0.25))
    }

    @Test fun signedZeroDoesNotMakeATrainingPixelIndependent() {
        for (pixel in listOf(RasterPoint(-0.0, 0.0), RasterPoint(0.0, -0.0))) {
            assertNull(SyntheticCalibration.fit(scope, anchors, anchors.first().copy(pixel = pixel), 0.25))
        }
    }

    @Test fun thinWorldOrRasterTrianglesAreRejectedInEveryAnchorOrder() {
        val origin = Landmark(RasterPoint(0.0, 0.0), CentimetrePoint(0.0, 0.0))
        val alongX = Landmark(RasterPoint(1.0, 0.0), CentimetrePoint(1.0, 0.0))
        for ((pixelY, worldY) in listOf(1.0 to 1e-13, 1e-13 to 1.0)) {
            val alongY = Landmark(RasterPoint(0.0, pixelY), CentimetrePoint(0.0, worldY))
            val fourth = Landmark(RasterPoint(1.0, pixelY), CentimetrePoint(1.0, worldY))
            for (ordered in listOf(
                listOf(origin, alongX, alongY), listOf(origin, alongY, alongX),
                listOf(alongX, origin, alongY), listOf(alongX, alongY, origin),
                listOf(alongY, origin, alongX), listOf(alongY, alongX, origin)
            )) {
                assertNull(SyntheticCalibration.fit(scope, ordered, fourth, 0.0))
            }
        }
    }

    @Test fun acceptedFitRecordsToleranceAndMeasuredErrorInCentimetres() {
        val observed = heldOut.copy(world = CentimetrePoint(16.1875, 18.25))
        val calibration = requireNotNull(SyntheticCalibration.fit(scope, anchors, observed, 0.5))
        // The two residuals form a 3-4-5 triangle in sixteenths of a centimetre.
        assertEquals(0.5, calibration.toleranceCm, 0.0)
        assertEquals(0.3125, calibration.heldOutErrorCm, 0.0)
    }

    @Test fun scopeChangesAndOutOfBoundsPixelsWithholdProjection() {
        val calibration = requireNotNull(SyntheticCalibration.fit(scope, anchors, heldOut, 0.25))
        val changedScopes = listOf(
            scope.copy(model = "sample other"), scope.copy(firmware = "fixture v2"),
            scope.copy(mapId = "map B"), scope.copy(width = 5), scope.copy(height = 4),
            scope.copy(origin = RasterPoint(0.0, 1.0)), scope.copy(generation = 8)
        )
        for (changed in changedScopes) assertNull(calibration.project(changed, heldOut.pixel))
        assertNull(calibration.project(scope, RasterPoint(-1.0, 0.0)))
        assertNull(calibration.project(scope, RasterPoint(4.0, 1.0)))
        assertNull(calibration.project(scope, RasterPoint(Double.NaN, 0.0)))
        assertEquals(heldOut.world, calibration.project(scope, heldOut.pixel))
    }

    @Test fun onlyIndependentlyLabelledUnsignedByteValuesAreClassified() {
        val classifier = SyntheticOccupancy(mapOf(
            16 to OccupancyLabel.FREE, 200 to OccupancyLabel.OBSTACLE, 128 to OccupancyLabel.UNKNOWN
        ))
        val pixels = byteArrayOf(16, 200.toByte(), 128.toByte(), 15, 17, 199.toByte(), 201.toByte())
        assertEquals(listOf(
            OccupancyLabel.FREE, OccupancyLabel.OBSTACLE, OccupancyLabel.UNKNOWN,
            OccupancyLabel.UNKNOWN, OccupancyLabel.UNKNOWN, OccupancyLabel.UNKNOWN, OccupancyLabel.UNKNOWN
        ), pixels.map(classifier::label))
        assertEquals(byteArrayOf(16, -56, -128, 15, 17, -57, -55).toList(), pixels.toList())
    }
}
