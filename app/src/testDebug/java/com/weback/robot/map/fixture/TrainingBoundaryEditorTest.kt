package com.weback.robot.map.fixture

import android.content.res.Configuration
import android.os.Looper
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.MainActivity
import com.weback.robot.WeBackApplication
import com.weback.robot.domain.model.RobotState
import com.weback.robot.protocol.SimulatorCommandSession
import com.weback.robot.protocol.SimulatorRobotTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.DisposableHandle
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowDialog
import org.robolectric.annotation.Config
import java.time.Duration
import kotlin.coroutines.CoroutineContext

@RunWith(AndroidJUnit4::class)
class TrainingBoundaryEditorTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private val confirm get() = ui.onNodeWithText("Confirm add on Training map A")
    private val admission get() =
        ((ui.activity.application as WeBackApplication).container.robotTransport as SimulatorRobotTransport).commandSession

    private fun tap(label: String) = ui.onNodeWithText(label).performScrollTo().performClick()
    private fun savedAction(node: SemanticsNodeInteraction) =
        requireNotNull(node.assertIsEnabled().fetchSemanticsNode().config[SemanticsActions.OnClick].action)

    private fun openDraft() {
        tap("Training boundaries")
        tap("Draft virtual wall")
    }

    private val startXPlus get() = ui.onAllNodesWithText("X+")[0]

    @Test fun savedEntryCannotReopenTheDialogDuringDismissal() {
        val entry = ui.onNodeWithText("Training boundaries")
        val close = ui.onNodeWithText("Close training boundaries")
        val oldEntry = savedAction(entry)
        entry.performScrollTo().performClick()
        val dismiss = savedAction(close)
        ui.runOnIdle {
            dismiss()
            oldEntry()
        }
        close.assertDoesNotExist()
        assertFalse(admission.state.value.reserved)
        entry.performScrollTo().performClick()
        ui.onNodeWithText("Training boundary requests: 0").assertExists()
        close.assertIsEnabled().performClick()
        close.assertDoesNotExist()
        assertFalse(admission.state.value.reserved)
    }

    private fun assertDraftCells(start: String) {
        ui.onNodeWithText(start).assertExists()
        ui.onNodeWithText("End cell (4,4)").assertExists()
        ui.onNodeWithText("Training boundary requests: 0").assertExists()
        assertFalse(admission.state.value.reserved)
    }

    @Test fun savedNudgeCannotMoveTheReplacementZone() {
        openDraft()
        val old = savedAction(startXPlus)
        tap("Draft no-go zone")
        ui.onNodeWithText("Draft shape: No-go zone").assertExists()
        ui.runOnIdle { old() }
        assertDraftCells("Start cell (1,2)")
        startXPlus.performScrollTo().performClick()
        assertDraftCells("Start cell (2,2)")
    }

    @Test fun freshNudgeMovesTheReselectedIdenticalWall() {
        openDraft()
        tap("Draft virtual wall")
        startXPlus.performScrollTo().performClick()
        assertDraftCells("Start cell (2,2)")
    }

    @Test fun savedAddCannotUseANewerFreeSlot() {
        openDraft()
        // Keep the submitted wall outside the default zone so a fresh Add can be reviewed.
        ui.onAllNodesWithText("Y−")[0].performScrollTo().performClick()
        repeat(3) { ui.onAllNodesWithText("Y−")[1].performScrollTo().performClick() }
        ui.onNodeWithText("Start cell (1,1)").assertExists()
        ui.onNodeWithText("End cell (4,1)").assertExists()
        val old = savedAction(ui.onNodeWithText("Draft no-go zone"))
        confirm.performClick()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250))
        ui.onNodeWithText("Confirmed training boundaries: 2").assertExists()
        ui.runOnIdle { old() }
        confirm.assertDoesNotExist()
        ui.onNodeWithText("Training boundary requests: 1").assertExists()
        assertFalse(admission.state.value.reserved)
        tap("Draft no-go zone")
        ui.onNodeWithText("Draft 3 · Training map A · map revision 1").assertExists()
        confirm.assertIsEnabled()
    }

    @Test fun savedReviewCannotReopenAfterASecondCancellation() {
        openDraft()
        tap("Cancel confirmation")
        val old = savedAction(ui.onNodeWithText("Review draft"))
        tap("Review draft")
        confirm.assertIsEnabled()
        tap("Cancel confirmation")
        ui.runOnIdle { old() }
        confirm.assertDoesNotExist()
        assertDraftCells("Start cell (1,2)")
        tap("Review draft")
        confirm.assertIsEnabled()
    }

    @Test fun changedShapeInvalidatesThePreviousConfirmation() {
        openDraft()
        val old = savedAction(confirm)
        tap("Draft no-go zone")
        ui.runOnIdle { old() }
        ui.onNodeWithText("Training boundary requests: 0").assertExists()
        assertFalse(admission.state.value.reserved)
        ui.onNodeWithText("Draft shape: No-go zone").assertExists()
        confirm.assertIsEnabled().performClick()
        ui.onNodeWithText("Training boundary requests: 1").assertExists()
    }

    @Test fun reselectingTheSameWallAllowsExactlyOneFreshConfirmation() {
        openDraft()
        tap("Draft virtual wall")
        confirm.assertIsEnabled().performClick()
        ui.onNodeWithText("Training boundary requests: 1").assertExists()
    }

    @Test fun reviewingAgainNeverRevivesTheCancelledConfirmation() {
        openDraft()
        val old = savedAction(confirm)
        tap("Cancel confirmation")
        tap("Review draft")
        ui.runOnIdle { old() }
        ui.onNodeWithText("Training boundary requests: 0").assertExists()
        assertFalse(admission.state.value.reserved)
        confirm.performClick()
        ui.onNodeWithText("Training boundary requests: 1").assertExists()
    }

    @Test fun dialogBackInvalidatesAQueuedConfirmationBeforeDisposal() {
        openDraft()
        val queued = savedAction(confirm)
        ui.runOnIdle {
            requireNotNull(ShadowDialog.getLatestDialog()).onBackPressed()
            queued()
            assertFalse("Dismissed confirmation reserved admission", admission.state.value.reserved)
        }
        confirm.assertDoesNotExist()
        tap("Training boundaries")
        ui.onNodeWithText("Training boundary requests: 0").assertExists()
    }

    @Test fun editActionFromAnOlderReportedRevisionCannotStartAnotherDraft() {
        openDraft()
        val old = savedAction(ui.onNodeWithText("Edit boundary 1"))
        confirm.performClick()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250))
        ui.onNodeWithText("Confirmed training boundaries: 2").assertExists()
        ui.runOnIdle { old() }
        ui.onNodeWithText("Confirm update on Training map A").assertDoesNotExist()
        ui.onNodeWithText("Training boundary requests: 1").assertExists()
        tap("Edit boundary 1")
        ui.onNodeWithText("Confirm update on Training map A").assertIsEnabled()
    }

    @Test @Config(qualifiers = "w360dp-h780dp-port-mdpi")
    fun boundaryDraftSurvivesRotationWithoutAWriteOrAnEnforcementClaim() {
        fun tap(label: String) = ui.onNodeWithText(label).performScrollTo().performClick()
        tap("Training boundaries")
        ui.onNodeWithText("Simulator only · no physical enforcement").assertIsDisplayed()
        ui.onNodeWithText("Confirmed training boundaries: 1").assertExists()
        tap("Draft virtual wall")
        ui.onNodeWithText("Draft 2 · Training map A · map revision 1").assertExists()
        ui.onNodeWithText("Confirm add on Training map A").assertIsEnabled()
        assertEquals(Configuration.ORIENTATION_PORTRAIT, ui.activity.resources.configuration.orientation)
        RuntimeEnvironment.setQualifiers("w780dp-h360dp-land-mdpi")
        ui.activityRule.scenario.recreate()
        assertEquals(Configuration.ORIENTATION_LANDSCAPE, ui.activity.resources.configuration.orientation)
        ui.onNodeWithText("Confirm add on Training map A").assertIsEnabled()
        ui.onNodeWithText("Training boundary requests: 0").assertExists()
        tap("Cancel confirmation")
        ui.onNodeWithText("Confirmed training boundaries: 1").assertExists()
        ui.onNodeWithText("Training boundary requests: 0").assertExists()
        ui.onNodeWithText("Review draft").assertExists()
        ui.onNodeWithText("Close training boundaries").assertIsDisplayed().assertIsEnabled().performClick()
        ui.onNodeWithText("Confirm add on Training map A").assertDoesNotExist()
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class TrainingBoundaryContractTest {
    private val map = SyntheticMapScope("training", "v1", "A", 8, 8, RasterPoint(0.0, 0.0), 7)
    private fun point(x: Double, y: Double) = Landmark(RasterPoint(x, y), CentimetrePoint(x, 7 - y))
    private val calibration = requireNotNull(SyntheticCalibration.fit(map, listOf(point(0.0, 0.0),
        point(4.0, 0.0), point(0.0, 4.0)), point(3.0, 1.0), 0.0))
    private val target = RegionMap("Training map A", map, calibration, true, true)
    private val seed = TrainingBoundary(BoundaryShape.Wall, BoundaryCell(0, 0), BoundaryCell(2, 0))
    private val zone = TrainingBoundary(BoundaryShape.Zone, BoundaryCell(1, 2), BoundaryCell(4, 4))
    private val add = BoundaryDraft(BoundaryChange.Add, 2, zone, map, 0)

    @Test fun retiringReviewedSessionLeavesComposeIdle() = runTest {
        val editor = TrainingBoundaryEditor(target, SimulatorCommandSession(RobotState()), backgroundScope, { target }) {}
        editor.edit(add)
        val snapshot = Snapshot.takeMutableSnapshot()
        try {
            snapshot.enter {
                assertFalse(snapshot.hasPendingChanges())
                editor.close()
                assertFalse("Retired session left pending composition work", snapshot.hasPendingChanges())
            }
        } finally {
            snapshot.dispose()
        }
    }

    @Test fun rejectedRequestsRequireANewConfirmation() = runTest {
        val writes = mutableListOf<BoundaryRequest>()
        val admission = SimulatorCommandSession(RobotState())
        val editor = TrainingBoundaryEditor(target, admission, backgroundScope, { target }, writes::add)
        editor.edit(add)
        editor.confirm(add) { true }
        editor.report(writes.single(), 1, null)
        editor.confirm(add) { true }
        assertEquals(1, writes.size)
        assertFalse(admission.state.value.reserved)
        val fresh = add.copy()
        editor.edit(fresh)
        editor.confirm(fresh) { true }
        assertEquals(2, writes.size)
    }

    @Test fun retiredEditorsReleaseTheirLifetimeRegistration() {
        val parent = Job()
        var registrations = 0
        val tracked = object : Job by parent {
            override fun invokeOnCompletion(handler: (Throwable?) -> Unit): DisposableHandle {
                val handle = parent.invokeOnCompletion(handler)
                registrations++
                return DisposableHandle { handle.dispose(); registrations-- }
            }
            override fun <E : CoroutineContext.Element> get(key: CoroutineContext.Key<E>): E? = super<Job>.get(key)
        }
        val scope = CoroutineScope(tracked)
        repeat(10) {
            val editor = TrainingBoundaryEditor(target, SimulatorCommandSession(RobotState()), scope, { target }) {}
            assertEquals(1, registrations)
            editor.close()
            editor.close()
            assertEquals(0, registrations)
        }
        parent.cancel()
    }

    @Test fun invalidGeometryMembershipUnitsAndRevisionNeverWrite() = runTest {
        var current = target
        val writes = mutableListOf<BoundaryRequest>()
        val admission = SimulatorCommandSession(RobotState())
        val editor = TrainingBoundaryEditor(target, admission, backgroundScope, { current }, writes::add)
        val crossesSeed = TrainingBoundary(BoundaryShape.Wall, BoundaryCell(1, 0), BoundaryCell(1, 3))
        for (invalid in listOf(add.copy(geometry = crossesSeed), add.copy(geometry = seed.copy(first = seed.last)),
            add.copy(geometry = zone.copy(last = BoundaryCell(8, 4))), add.copy(slot = 5), add.copy(slot = 1),
            add.copy(change = BoundaryChange.Update), add.copy(change = BoundaryChange.Remove),
            add.copy(units = "m"), add.copy(map = map.copy(mapId = "B")),
            add.copy(map = map.copy(generation = 8)), add.copy(revision = 1))) {
            editor.edit(invalid)
            editor.confirm(invalid) { true }
        }
        editor.edit(add)
        editor.confirm(add) { false }
        current = target.copy(target = "B")
        editor.confirm(add) { true }
        assertTrue(writes.isEmpty())
        assertFalse(admission.state.value.reserved)
        assertEquals(mapOf(1 to seed), editor.confirmed)
    }

    @Test fun rejectionTimeoutAndStaleReadbackPreserveOnlyThePreviousReport() = runTest {
        val writes = mutableListOf<BoundaryRequest>()
        val admission = SimulatorCommandSession(RobotState())
        val editor = TrainingBoundaryEditor(target, admission, backgroundScope, { target }, writes::add)
        editor.edit(add)
        editor.confirm(add) { true }
        editor.report(writes.single(), 1, null)
        assertEquals(BoundaryResult.Rejected, editor.result)
        assertEquals(mapOf(1 to seed), editor.confirmed)
        val again = add.copy()
        editor.edit(again)
        editor.confirm(again) { true }
        editor.report(writes.first(), 1, mapOf(1 to seed, 2 to zone))
        editor.report(writes.last(), 0, mapOf(1 to seed, 2 to zone))
        editor.report(writes.last(), 1, mapOf(2 to zone))
        testScheduler.advanceTimeBy(5001)
        assertEquals(BoundaryResult.Uncertain, editor.result)
        assertEquals(mapOf(1 to seed), editor.confirmed)
        assertTrue(admission.state.value.reserved)
        editor.close()
        editor.report(writes.last(), 1, mapOf(1 to seed, 2 to zone))
        assertEquals(mapOf(1 to seed), editor.confirmed)
        assertFalse(admission.state.value.reserved)
        assertEquals(2, writes.size)
    }

    @Test fun explicitAddUpdateAndRemoveWriteLiteralTargetCoordinatesOnceEach() = runTest {
        val writes = mutableListOf<BoundaryRequest>()
        val admission = SimulatorCommandSession(RobotState())
        val editor = TrainingBoundaryEditor(target, admission, backgroundScope, { target }, writes::add)
        val moved = zone.copy(first = BoundaryCell(2, 3))
        val update = add.copy(change = BoundaryChange.Update, revision = 1, geometry = moved)
        val remove = update.copy(change = BoundaryChange.Remove, revision = 2)
        val cases = listOf(
            Triple(add, CentimetrePoint(1.0, 5.0), mapOf(1 to seed, 2 to zone)),
            Triple(update, CentimetrePoint(2.0, 4.0), mapOf(1 to seed, 2 to moved)),
            Triple(remove, CentimetrePoint(2.0, 4.0), mapOf(1 to seed))
        )
        for ((index, row) in cases.withIndex()) {
            val (draft, firstCm, expected) = row
            editor.edit(draft)
            assertEquals(index, writes.size)
            editor.confirm(draft) { true }
            editor.confirm(draft) { true }
            val request = BoundaryRequest(index + 1L, draft, "Training map A", firstCm, CentimetrePoint(4.0, 3.0))
            assertEquals(index + 1, writes.size)
            assertEquals(request, writes.last())
            editor.report(request, index + 1L, expected)
            assertEquals(BoundaryResult.Confirmed, editor.result)
            assertEquals(expected, editor.confirmed)
            assertFalse(admission.state.value.reserved)
        }
    }
}
