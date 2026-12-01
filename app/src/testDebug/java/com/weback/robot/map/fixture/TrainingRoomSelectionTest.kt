package com.weback.robot.map.fixture

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.compose.setContent
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.window.DialogWindowProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import kotlin.math.roundToInt
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.MainActivity
import com.weback.robot.WeBackApplication
import com.weback.robot.domain.model.RobotState
import com.weback.robot.protocol.SimulatorCommandSession
import com.weback.robot.protocol.SimulatorRobotTransport
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(AndroidJUnit4::class)
class TrainingRoomSelectionTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun openRooms() = ui.onNodeWithText("Training rooms").performScrollTo().performClick()

    private fun transport() = (ui.activity.application as WeBackApplication).container.robotTransport as SimulatorRobotTransport

    @Test @Config(qualifiers = "he-ldrtl-w360dp-h780dp-port-mdpi")
    fun rtlDragSelectsTheRoomWhoseLabelWasTouched() {
        openRooms()
        val roomA = ui.onNodeWithText("Room A").assertIsDisplayed()
        val roomB = ui.onNodeWithText("Room B").assertIsDisplayed()
        assertTrue("Fixture must lay Room A to the right of B",
            roomA.fetchSemanticsNode().boundsInRoot.center.x > roomB.fetchSemanticsNode().boundsInRoot.center.x)
        for (room in listOf("Room A", "Room B")) {
            ui.onNodeWithText(room).performTouchInput {
                swipe(Offset(width * 0.2f, center.y), Offset(width * 0.8f, center.y), 300L)
            }
            ui.onNodeWithText("Confirm $room on Training map A").assertIsEnabled()
            ui.onNodeWithText("Training requests: 0").assertExists()
            ui.onNodeWithText("Cancel selection").performClick()
        }
        assertFalse(transport().commandSession.state.value.reserved)
    }

    @Test fun movingBelowTheSecondRoomKeepsOnlyTheFirstRoom() = checkDragPath(false, false)

    @Test @Config(qualifiers = "he-ldrtl-w360dp-h780dp-port-mdpi")
    fun movingBelowTheSecondRoomInRtlKeepsOnlyTheFirstRoom() = checkDragPath(true, false)

    @Test fun crossingTheDividerBeforeTouchSlopIncludesTheDownRoom() = checkDragPath(false, true)

    @Test @Config(qualifiers = "he-ldrtl-w360dp-h780dp-port-mdpi")
    fun crossingTheDividerBeforeTouchSlopInRtlIncludesTheDownRoom() = checkDragPath(true, true)

    private fun checkDragPath(rtl: Boolean, crossesDivider: Boolean) {
        openRooms()
        val roomA = ui.onNodeWithText("Room A").fetchSemanticsNode().boundsInRoot.center.x
        val roomB = ui.onNodeWithText("Room B").fetchSemanticsNode().boundsInRoot.center.x
        assertEquals(rtl, roomA > roomB)
        ui.onNodeWithTag("training_room_regions").performTouchInput {
            val direction = if (rtl) -1f else 1f
            val nearA = center.x - 2f * direction
            val insideA = center.x - width * 0.3f * direction
            val insideB = center.x + width * 0.25f * direction
            if (crossesDivider) {
                down(Offset(nearA, center.y))
                moveTo(Offset(center.x + 24f * direction, center.y))
                moveTo(Offset(insideB, center.y))
            } else {
                down(Offset(insideA, center.y))
                val nextX = center.x - width * 0.13f * direction
                moveTo(Offset(nextX, center.y))
                moveTo(Offset(nextX, height + 8f))
                moveTo(Offset(insideB, height + 8f))
            }
            up()
        }
        val expected = if (crossesDivider) "Room A, Room B" else "Room A"
        ui.onNodeWithText("Confirm $expected on Training map A").assertIsEnabled()
        ui.onNodeWithText("Training requests: 0").assertExists()
        assertFalse(transport().commandSession.state.value.reserved)
    }

    @Test @Config(qualifiers = "w360dp-h780dp-port-mdpi")
    fun oddWidthDragInsideRoomBConfirmsOnlyB() = checkOddRoomDivider(rtl = false)

    @Test @Config(qualifiers = "he-ldrtl-w360dp-h780dp-port-mdpi")
    fun oddWidthDragInsideRoomBInRtlConfirmsOnlyB() = checkOddRoomDivider(rtl = true)

    @OptIn(androidx.compose.ui.InternalComposeUiApi::class)
    private fun checkOddRoomDivider(rtl: Boolean) {
        val transport = transport()
        val scope = SyntheticMapScope("training", "v1", "A", 8, 8, RasterPoint(0.0, 0.0), 7)
        fun landmark(x: Double, y: Double) = Landmark(RasterPoint(x, y), CentimetrePoint(x, y))
        val calibration = requireNotNull(SyntheticCalibration.fit(scope,
            listOf(landmark(0.0, 0.0), landmark(4.0, 0.0), landmark(0.0, 4.0)), landmark(1.0, 3.0), 0.0))
        val map = RegionMap("Training map A", scope, calibration, true, true)
        val writes = mutableListOf<TrainingRoomRequest>()
        val editor = TrainingRoomSelection(transport.commandSession,
            CoroutineScope(transport.simulatorLifetime + Dispatchers.Main.immediate), { trainingRooms(map) }) { request, report ->
            writes.add(request)
            report(request)
        }
        ui.runOnIdle { ui.activity.setContent { TrainingRoomsPanel(transport, map, editor) } }
        ui.onNodeWithText("Training rooms").performClick()
        val row = ui.onNodeWithTag("training_room_regions")
        val host = (row.fetchSemanticsNode().root as ViewRootForTest).view
        ui.runOnIdle {
            val dialog = generateSequence(host) { it.parent as? View }.filterIsInstance<DialogWindowProvider>().first()
            dialog.window.setLayout(289, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        val rowBounds = row.fetchSemanticsNode().boundsInRoot
        val roomB = ui.onNodeWithText("Room B").fetchSemanticsNode().boundsInRoot
        assertEquals("Expected an odd-width room row, got $rowBounds", 1, rowBounds.width.toInt() % 2)
        assertEquals(rtl, roomB.center.x < rowBounds.center.x)
        val startX = (if (rtl) roomB.right - 0.25f else roomB.left + 0.25f) - rowBounds.left
        row.performTouchInput {
            val step = if (rtl) -30f else 30f
            down(Offset(startX, center.y))
            moveTo(Offset(startX + step, center.y))
            moveTo(Offset(startX + step * 2, center.y))
            up()
        }
        ui.runOnIdle {
            assertTrue(writes.isEmpty())
            assertFalse(transport.commandSession.state.value.reserved)
            assertEquals(listOf("b"), editor.preview?.rooms)
        }
        ui.onNodeWithText("Confirm Room B on Training map A").assertIsEnabled().performClick()
        ui.runOnIdle { assertEquals(listOf(listOf("b")), writes.map { it.rooms }) }
    }

    @Test @Config(qualifiers = "w360dp-h780dp-port-mdpi")
    fun shortViewportCannotAddHiddenRoomB() = checkClippedRoomDrag(rtl = false)

    @Test @Config(qualifiers = "he-ldrtl-w360dp-h780dp-port-mdpi")
    fun shortViewportInRtlCannotAddHiddenRoomB() = checkClippedRoomDrag(rtl = true)

    @OptIn(androidx.compose.ui.InternalComposeUiApi::class)
    private fun shortenRoomViewport(): SemanticsNodeInteraction {
        val row = ui.onNodeWithTag("training_room_regions")
        val scroll = ui.onNode(hasScrollAction() and hasAnyDescendant(hasTestTag("training_room_regions")))
        val host = (row.fetchSemanticsNode().root as ViewRootForTest).view
        val dialog = ui.runOnIdle {
            generateSequence(host) { it.parent as? View }.filterIsInstance<DialogWindowProvider>().first().window
        }
        ui.runOnIdle { dialog.setLayout(289, ViewGroup.LayoutParams.WRAP_CONTENT) }
        val before = row.fetchSemanticsNode()
        val desiredBottom = before.positionInRoot.y + before.size.height / 2f
        val reduction = (scroll.fetchSemanticsNode().boundsInRoot.bottom - desiredBottom).roundToInt()
        ui.runOnIdle { dialog.setLayout(289, host.rootView.height - reduction) }
        val clipped = row.fetchSemanticsNode()
        assertTrue("Expected half-visible room row, got ${clipped.boundsInRoot} of ${clipped.size}",
            clipped.boundsInRoot.height in 16f..(clipped.size.height - 8f))
        return scroll
    }

    private fun checkClippedRoomDrag(rtl: Boolean) {
        openRooms()
        ui.onNodeWithText("Room A").performClick()
        shortenRoomViewport()
        val row = ui.onNodeWithTag("training_room_regions")
        val node = row.fetchSemanticsNode()
        val a = ui.onNodeWithText("Room A").fetchSemanticsNode().boundsInRoot.center.x - node.boundsInRoot.left
        val b = ui.onNodeWithText("Room B").fetchSemanticsNode().boundsInRoot.center.x - node.boundsInRoot.left
        assertEquals(rtl, a > b)
        val visibleY = node.boundsInRoot.height * 0.5f
        val hiddenY = (node.boundsInRoot.height + node.size.height) / 2f
        row.performTouchInput {
            down(Offset(a, visibleY))
            moveTo(Offset(a + (if (rtl) -24f else 24f), visibleY))
            moveTo(Offset(a, hiddenY))
            moveTo(Offset(b, hiddenY))
            up()
        }
        ui.onNodeWithText("Training requests: 0").assertExists()
        assertFalse(transport().commandSession.state.value.reserved)
        ui.onNodeWithText("Confirm Room A on Training map A").assertIsEnabled().performClick()
        ui.onNodeWithText("Training requests: 1").assertExists()
    }

    @Test @Config(qualifiers = "w360dp-h780dp-port-mdpi")
    fun verticalRoomSwipeScrollsWithoutSelecting() {
        openRooms()
        val scroll = shortenRoomViewport()
        fun scrollOffset() = scroll.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
        val before = scrollOffset()
        val row = ui.onNodeWithTag("training_room_regions")
        val clipped = row.fetchSemanticsNode().boundsInRoot
        row.performTouchInput {
            val x = width * 0.25f
            down(Offset(x, clipped.height - 1f))
            moveTo(Offset(x, clipped.height - 14f))
            moveTo(Offset(x, 1f))
            up()
        }
        assertTrue("Vertical room swipe should advance the scroll offset", scrollOffset() > before)
        ui.onNodeWithText("Confirm Room A on Training map A").assertDoesNotExist()
        ui.onNodeWithText("Training requests: 0").assertExists()
        assertFalse(transport().commandSession.state.value.reserved)
    }

    @Test fun savedCancelCannotDiscardANewerRoomPreview() {
        openRooms()
        ui.onNodeWithText("Room A").performClick()
        val cancel = ui.onNodeWithText("Cancel selection")
        val old = requireNotNull(cancel.fetchSemanticsNode().config[SemanticsActions.OnClick].action)
        ui.onNodeWithText("Room B").performClick()
        val expanded = ui.onNodeWithText("Confirm Room A, Room B on Training map A")
        expanded.assertIsEnabled()
        ui.runOnIdle { old() }
        expanded.assertIsEnabled()
        cancel.performClick()
        expanded.assertDoesNotExist()
        ui.onNodeWithText("Training requests: 0").assertExists()
        assertFalse(transport().commandSession.state.value.reserved)
    }

    @Test fun retainedRoomConfirmationCannotSubmitAnExpandedSelection() {
        openRooms()
        ui.onNodeWithText("Room A").performScrollTo().performClick()
        val saved = requireNotNull(ui.onNodeWithText("Confirm Room A on Training map A")
            .assertIsEnabled().fetchSemanticsNode().config[SemanticsActions.OnClick].action)
        ui.onNodeWithText("Room B").performScrollTo().performClick()
        val expanded = ui.onNodeWithText("Confirm Room A, Room B on Training map A")
        expanded.assertIsEnabled()
        val session = transport().commandSession
        ui.runOnIdle {
            saved()
            assertFalse("A discarded preview reserved the command session", session.state.value.reserved)
        }
        ui.onNodeWithText("Training requests: 0").assertExists()
        expanded.performClick()
        ui.onNodeWithText("Training requests: 1").assertExists()
    }

    @Test fun activityRecreationPreservesThePendingRequestUntilItsReport() {
        openRooms()
        ui.onNodeWithText("Room A").performScrollTo().performClick()
        val original = transport()
        ui.onNodeWithText("Confirm Room A on Training map A").performClick()
        assertTrue(original.commandSession.state.value.reserved)
        ui.activityRule.scenario.recreate()
        assertSame(original, transport())
        assertTrue("Recreation released a pending room request", original.commandSession.state.value.reserved)
        openRooms()
        ui.onNodeWithText("Training requests: 1").assertExists()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250))
        ui.onNodeWithText("Training selection confirmed").assertExists()
        ui.onNodeWithText("Training requests: 1").assertExists()
        assertFalse(original.commandSession.state.value.reserved)
    }

    @Test fun draggingAcrossBothRoomsOnlyUpdatesThePreview() {
        ui.onNodeWithText("Training rooms").performScrollTo().performClick()
        ui.onNodeWithTag("training_room_regions").performTouchInput { swipeRight() }
        ui.onNodeWithText("Confirm Room A, Room B on Training map A").assertIsEnabled()
        ui.onNodeWithText("Training requests: 0").assertExists()
        ui.onNodeWithText("Cancel selection").performClick()
        ui.onNodeWithText("Training requests: 0").assertExists()
        ui.onNodeWithText("Confirm Room A, Room B on Training map A").assertDoesNotExist()
    }

    @Test fun cancelledPreviewNeverWritesAndConfirmationNamesTheTrainingTarget() {
        fun tap(text: String) = ui.onNodeWithText(text).performScrollTo().performClick()
        tap("Training rooms")
        tap("Room A")
        ui.onNodeWithText("Confirm Room A on Training map A").assertIsEnabled()
        ui.onNodeWithText("Training requests: 0").assertExists()
        tap("Cancel selection")
        ui.onNodeWithText("Training requests: 0").assertExists()
        tap("Room B")
        ui.onNodeWithText("Confirm Room B on Training map A").assertIsDisplayed().assertIsEnabled().performClick()
        ui.onNodeWithText("Training requests: 1").assertExists()
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class TrainingRoomDispatchTest {
    private val mapScope = SyntheticMapScope("training", "v1", "A", 8, 8, RasterPoint(0.0, 0.0), 7)
    private fun landmark(x: Double, y: Double) = Landmark(RasterPoint(x, y), CentimetrePoint(x, y))
    private val calibration = requireNotNull(SyntheticCalibration.fit(mapScope, listOf(
        landmark(0.0, 0.0), landmark(4.0, 0.0), landmark(0.0, 4.0)
    ), landmark(1.0, 3.0), 0.0))
    private val initial = trainingRooms(RegionMap("Training map A", mapScope, calibration, true, true))

    @Test fun invalidMembershipCalibrationRevisionAndEligibilityHaveZeroWrites() = runTest {
        var source = initial
        val admission = SimulatorCommandSession(RobotState())
        val writes = mutableListOf<TrainingRoomRequest>()
        val editor = TrainingRoomSelection(admission, backgroundScope, { source }) { request, _ -> writes.add(request) }
        for (ids in listOf(emptyList(), listOf("a", "a"), listOf("missing"))) {
            editor.select(initial, ids)
            assertNull(editor.preview)
        }
        for (invalid in listOf(initial.copy(ids = null), initial.copy(ids = listOf("a", "a")),
            initial.copy(map = initial.map.copy(calibration = null)))) {
            source = invalid
            editor.select(invalid, listOf("a"))
            assertNull(editor.preview)
        }
        for (changed in listOf(initial.copy(ids = listOf("b")), initial.copy(map = initial.map.copy(target = "Other")),
            initial.copy(map = initial.map.copy(scope = mapScope.copy(mapId = "B"))),
            initial.copy(map = initial.map.copy(scope = mapScope.copy(generation = 8))))) {
            source = initial
            editor.select(initial, listOf("a"))
            val shown = requireNotNull(editor.preview)
            source = changed
            editor.confirm(shown) { true }
            assertFalse(admission.state.value.reserved)
        }
        source = initial
        editor.select(initial, listOf("a"))
        val shown = requireNotNull(editor.preview)
        var checks = 0
        editor.confirm(shown) { ++checks == 1 }
        assertEquals(2, checks)
        assertTrue(writes.isEmpty())
        assertFalse(admission.state.value.reserved)
        editor.cancel()
        editor.confirm(shown) { true }
        assertTrue(writes.isEmpty())
    }

    @Test fun onlyTheMatchingTrainingReadbackSettlesTheCurrentRequest() = runTest {
        val admission = SimulatorCommandSession(RobotState())
        val writes = mutableListOf<TrainingRoomRequest>()
        lateinit var report: (TrainingRoomRequest) -> Unit
        val editor = TrainingRoomSelection(admission, backgroundScope, { initial }) { request, callback ->
            writes += request
            report = callback
        }
        editor.select(initial, listOf("b", "a"))
        val shown = requireNotNull(editor.preview)
        editor.confirm(shown) { true }
        editor.confirm(shown) { true }
        val expected = TrainingRoomRequest(1, "Training map A", mapScope, listOf("b", "a"))
        assertEquals(listOf(expected), writes)
        report(expected.copy(rooms = listOf("a")))
        report(expected.copy(scope = mapScope.copy(generation = 8)))
        report(expected.copy(id = 2))
        assertEquals(RegionOutcome.Pending, editor.outcome)
        testScheduler.advanceTimeBy(5001)
        assertEquals(RegionOutcome.Uncertain, editor.outcome)
        assertTrue(admission.state.value.reserved)
        report(expected)
        assertEquals(RegionOutcome.Confirmed, editor.outcome)
        assertFalse(admission.state.value.reserved)
        editor.select(initial, listOf("a"))
        editor.confirm(requireNotNull(editor.preview)) { true }
        editor.retire()
        report(writes.last())
        editor.select(initial, listOf("a"))
        assertNull(editor.preview)
        assertEquals(RegionOutcome.Uncertain, editor.outcome)
        assertEquals(2, writes.size)
        assertFalse(admission.state.value.reserved)
    }
}
