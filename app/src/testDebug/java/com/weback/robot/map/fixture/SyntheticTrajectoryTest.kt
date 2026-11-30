package com.weback.robot.map.fixture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyntheticTrajectoryTest {
    private val scope = SyntheticMapScope("simulator", "fixture", "map A", 100, 10, RasterPoint(3.0, 4.0), 7)
    private val path = SyntheticTrajectory()

    @Test fun fixturePairsKeepTheirOrderAndInvertTheVerticalAxis() {
        val deliver = path.bind(scope)
        // ASCII "-2,3\n2,-1" in the simulator profile. Physical records are opaque.
        assertTrue(deliver(byteArrayOf(45, 50, 44, 51, 10, 50, 44, 45, 49)))
        assertEquals(listOf(RasterPoint(1.0, 1.0), RasterPoint(5.0, 5.0)), path.points.value)
    }

    @Test fun asciiDecimalsPreserveSignsFractionsAndExponents() {
        val deliver = path.bind(scope)
        assertTrue(deliver("+.5,-2E-1\r\n01e+1,+0.25\n".encodeToByteArray()))
        val expected = listOf(RasterPoint(3.5, 4.2), RasterPoint(13.0, 3.75))
        assertEquals(expected, path.points.value)
        for (token in listOf(".", "-", "1.", "2.e2", "1e", "1E+", "1e2e0", "1f",
            "0x1p0", " 1", "1 ", "--1", "1_0", "１")) {
            assertFalse(token, deliver("0,0\n${token},0".encodeToByteArray()))
            assertFalse(token, deliver("0,${token}".encodeToByteArray()))
            assertEquals(expected, path.points.value)
        }
    }

    @Test fun invalidSecondPointsAndOversizedFramesLeaveTheVisiblePathIntact() {
        val deliver = path.bind(scope)
        assertTrue(deliver("0,0".encodeToByteArray()))
        val expected = listOf(RasterPoint(3.0, 4.0))
        for (bad in listOf("0,0\n1,1\n2,2", "1,2\nNaN,0", "1,2\n0,Infinity", "1,2\n1e400,0",
            "1,2\n-4,0", "1,2\n0,5", "1,2\n0,", "1,2\n1,2,3", "", "0".repeat(160) + ",1")) {
            assertFalse(bad, deliver(bad.encodeToByteArray()))
            assertEquals(expected, path.points.value)
        }
        assertFalse(deliver(byteArrayOf(49, 44, -1)))
        assertEquals(expected, path.points.value)
    }

    @Test fun burstKeepsThreeNewestPointsAndLateCallbacksCannotRepopulateAnotherMap() {
        val first = path.bind(scope.copy(origin = RasterPoint(0.0, 0.0)))
        for (sequence in 1..64) assertTrue(first("$sequence,0".encodeToByteArray()))
        assertEquals(listOf(RasterPoint(62.0, 0.0), RasterPoint(63.0, 0.0), RasterPoint(64.0, 0.0)), path.points.value)

        assertTrue(first("65,0\n66,0".encodeToByteArray()))
        assertEquals(listOf(RasterPoint(64.0, 0.0), RasterPoint(65.0, 0.0), RasterPoint(66.0, 0.0)), path.points.value)

        val next = scope.copy(origin = RasterPoint(0.0, 0.0), generation = 8)
        val nextGeneration = path.bind(next)
        assertTrue(path.points.value.isEmpty())
        assertTrue(nextGeneration("9,0".encodeToByteArray()))
        assertFalse(first("1,0".encodeToByteArray()))
        assertEquals(listOf(RasterPoint(9.0, 0.0)), path.points.value)

        val replacement = path.bind(next)
        assertTrue(path.points.value.isEmpty())
        assertTrue(replacement("8,0".encodeToByteArray()))
        assertFalse(nextGeneration("1,0".encodeToByteArray()))
        assertEquals(listOf(RasterPoint(8.0, 0.0)), path.points.value)

        val second = path.bind(scope.copy(generation = 8))
        assertTrue(path.points.value.isEmpty())
        assertTrue(second("0,0".encodeToByteArray()))
        assertFalse(first("1,0".encodeToByteArray()))
        assertEquals(listOf(RasterPoint(3.0, 4.0)), path.points.value)
        val resized = path.bind(scope.copy(generation = 8, width = 5))
        assertTrue(path.points.value.isEmpty())
        assertFalse(second("0,0".encodeToByteArray()))
        assertTrue(resized("-2,1".encodeToByteArray()))
        path.clear()
        assertTrue(path.points.value.isEmpty())
        assertFalse(resized("0,0".encodeToByteArray()))
        val returned = path.bind(scope)
        assertFalse(first("1,0".encodeToByteArray()))
        assertTrue(returned("2,-1".encodeToByteArray()))
        assertEquals(listOf(RasterPoint(5.0, 5.0)), path.points.value)
    }
}
