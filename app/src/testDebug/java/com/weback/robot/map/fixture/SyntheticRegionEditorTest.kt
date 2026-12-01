package com.weback.robot.map.fixture

import com.weback.robot.domain.model.RobotState
import com.weback.robot.protocol.SimulatorCommandSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SyntheticRegionEditorTest {
    private val map = SyntheticMapScope("sim", "v1", "A", 8, 8, RasterPoint(0.0, 0.0), 7)
    private fun landmark(x: Double, y: Double, worldY: Double) =
        Landmark(RasterPoint(x, y), CentimetrePoint(x, worldY))
    private val calibration = requireNotNull(SyntheticCalibration.fit(map, listOf(
        landmark(0.0, 0.0, 7.0), landmark(4.0, 0.0, 7.0), landmark(0.0, 4.0, 3.0)
    ), landmark(3.0, 1.0, 6.0), 0.0))
    private val initial = RegionMap("fixture A", map, calibration, supportsSpot = true, supportsZone = true)
    private val spot = RegionDraft.Spot(RasterPoint(2.0, 2.0))
    private val zone = RegionDraft.Rectangle(RasterPoint(1.0, 2.0), RasterPoint(4.0, 5.0))
    private val writes = mutableListOf<RegionRequest>()
    private val admission = SimulatorCommandSession(RobotState())

    @Test fun asymmetricSpotRequiresOneConfirmAndOnlyItsOwnReadbackCanSettle() = runTest {
        val editor = SyntheticRegionEditor(initial, admission, backgroundScope, writes::add)
        editor.preview(spot)
        assertTrue(writes.isEmpty())
        val request = requireNotNull(editor.confirm())
        assertNull(editor.confirm())
        assertEquals(listOf(request), writes)
        assertEquals("fixture A", request.target)
        assertEquals(listOf(CentimetrePoint(2.0, 5.0)), request.pointsCm)
        assertEquals(RegionOutcome.Pending, editor.state.value.outcome)
        assertFalse(editor.report(request.copy(target = "fixture B")))
        assertFalse(editor.report(request.copy(id = request.id + 1)))
        assertFalse(editor.report(request.copy(pointsCm = listOf(CentimetrePoint(5.0, 2.0)))))
        assertEquals(RegionOutcome.Pending, editor.state.value.outcome)
        testScheduler.advanceTimeBy(5001)
        assertEquals(RegionOutcome.Uncertain, editor.state.value.outcome)
        assertTrue(admission.state.value.reserved)
        assertNull(editor.confirm())
        assertEquals(1, writes.size)
        assertTrue(editor.report(request))
        assertEquals(RegionOutcome.Confirmed, editor.state.value.outcome)
        assertFalse(admission.state.value.reserved)
    }

    @Test fun previewUndoCancelAndInvalidGeometryNeverSend() = runTest {
        val editor = SyntheticRegionEditor(initial, admission, backgroundScope, writes::add)
        editor.preview(spot)
        editor.preview(zone)
        editor.undo()
        assertEquals(spot, editor.state.value.draft)
        editor.cancel()
        assertNull(editor.confirm())
        for (invalid in listOf(
            RegionDraft.Rectangle(RasterPoint(4.0, 2.0), RasterPoint(1.0, 5.0)),
            RegionDraft.Rectangle(RasterPoint(1.0, 2.0), RasterPoint(1.0, 5.0)),
            RegionDraft.Rectangle(RasterPoint(1.0, 2.0), RasterPoint(4.0, 8.0)),
            RegionDraft.Spot(RasterPoint(-1.0, 0.0)), RegionDraft.Spot(RasterPoint(Double.NaN, 1.0))
        )) {
            editor.preview(invalid)
            assertNull(editor.confirm())
        }
        editor.bind(initial.copy(supportsZone = false))
        editor.preview(zone)
        assertNull(editor.confirm())
        assertTrue(writes.isEmpty())
        editor.bind(initial)
        editor.preview(zone)
        val sent = requireNotNull(editor.confirm())
        assertEquals(listOf(CentimetrePoint(1.0, 5.0), CentimetrePoint(4.0, 2.0)), sent.pointsCm)
        assertEquals(listOf(sent), writes)
        editor.close()
        assertFalse(admission.state.value.reserved)
    }

    @Test fun staleTransformsAndRetiredPreviewsCannotSend() = runTest {
        val editor = SyntheticRegionEditor(initial, admission, backgroundScope, writes::add)
        for (changed in listOf(map.copy(width = 9), map.copy(height = 7),
            map.copy(origin = RasterPoint(1.0, 0.0)), map.copy(mapId = "B"),
            map.copy(generation = 8), map.copy(model = "another"), map.copy(firmware = "v2"))) {
            editor.bind(initial)
            editor.preview(zone)
            editor.bind(initial.copy(scope = changed))
            assertNull(editor.confirm())
            editor.preview(zone)
            assertNull(editor.confirm())
        }
        editor.bind(initial.copy(calibration = null))
        editor.preview(zone)
        assertNull(editor.confirm())
        assertTrue(writes.isEmpty())
        editor.bind(initial)
        editor.preview(zone)
        requireNotNull(editor.confirm())
        editor.bind(initial.copy(target = "fixture B"))
        assertFalse(editor.report(writes.single()))
        assertFalse(admission.state.value.reserved)
        assertEquals(1, writes.size)
    }
    @Test fun reentrantRetirementInFinalEligibilityCannotWrite() = runTest {
        lateinit var editor: SyntheticRegionEditor
        var checks = 0
        editor = SyntheticRegionEditor(initial, admission, backgroundScope, writes::add) {
            if (++checks == 2) editor.bind(initial.copy(target = "other"))
            true
        }
        editor.preview(spot)
        assertNull(editor.confirm())
        assertTrue(writes.isEmpty())
        assertFalse(admission.state.value.reserved)
    }

    @Test fun retiredSimulatorLifetimeCannotPublishALateRegionReport() = runTest {
        val lifetime = Job()
        val editor = SyntheticRegionEditor(initial, admission, CoroutineScope(coroutineContext + lifetime), writes::add)
        editor.preview(spot)
        val sent = requireNotNull(editor.confirm())
        lifetime.cancel()
        assertFalse(editor.report(sent))
        assertFalse(admission.state.value.reserved)
        assertEquals(listOf(sent), writes)
    }

    @Test fun retiringAfterDispatchKeepsAnUncertainOutcomeAcrossRepeatedCloseAndLateReadback() = runTest {
        for (timeOutFirst in listOf(false, true)) {
            val session = SimulatorCommandSession(RobotState())
            val submitted = mutableListOf<RegionRequest>()
            val editor = SyntheticRegionEditor(initial, session, backgroundScope, submitted::add)
            editor.preview(spot)
            val request = requireNotNull(editor.confirm())
            if (timeOutFirst) testScheduler.advanceTimeBy(5_001)
            editor.close()
            assertEquals(RegionOutcome.Uncertain, editor.state.value.outcome)
            editor.close()
            assertFalse(editor.report(request))
            assertEquals(RegionOutcome.Uncertain, editor.state.value.outcome)
            assertFalse(session.state.value.reserved)
            assertEquals(listOf(request), submitted)
        }
    }
}
