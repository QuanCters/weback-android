package com.weback.robot.protocol

import com.weback.robot.domain.model.RobotCommand
import com.weback.robot.domain.settings.SimulatorSettingsProfile
import com.weback.robot.testutils.TestDispatcherProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SimulatorLocateAdmissionTest {
    private val dispatcher = StandardTestDispatcher()
    private val writes = mutableListOf<Long>()
    private val replies = mutableListOf<(Boolean) -> Unit>()

    private fun trainingRobot() = SimulatorRobotTransport(SimulatorSettingsProfile(),
        SimulatorLocateWriter { id, reply -> writes += id; replies += reply },
        TestDispatcherProvider(dispatcher))

    private fun advance(ms: Long) {
        dispatcher.scheduler.advanceTimeBy(ms)
        dispatcher.scheduler.runCurrent()
    }

    @Test fun duplicateTapAndTimeoutKeepOneRequestAndNeverResend() {
        trainingRobot().use { robot ->
            val locate = requireNotNull(robot.locate)
            val first = requireNotNull(locate.submit())
            assertNull(locate.submit())
            advance(250)
            assertEquals(listOf(first), writes)
            assertNull(robot.commandSession.admit(this, RobotCommand.CLEAN, 250) { robot.robotState.value })
            advance(4_999)
            assertEquals(LocateOutcome.Pending, locate.feedback.value?.outcome)
            advance(1)
            assertEquals(LocateFeedback(first, LocateOutcome.UnknownOutcome), locate.feedback.value)
            assertNull(locate.submit())
            advance(10_000)
            assertEquals(listOf(first), writes)
        }
    }

    @Test fun lateAcceptanceCannotReopenAdmission() = checkLateReply(true)

    @Test fun lateRejectionCannotReopenAdmission() = checkLateReply(false)

    private fun checkLateReply(accepted: Boolean) {
        trainingRobot().use { robot ->
            val locate = requireNotNull(robot.locate)
            val id = requireNotNull(locate.submit())
            advance(250)
            advance(5_000)
            replies.single()(accepted)
            assertEquals(LocateFeedback(id, LocateOutcome.UnknownOutcome), locate.feedback.value)
            assertTrue(robot.commandSession.state.value.reserved)
            assertNull(locate.submit())
            advance(250)
            assertEquals(listOf(id), writes)
        }
    }

    @Test fun correlatedRepliesChangeOnlyLocateFeedbackAndAnOldReplyCannotSettleANewRequest() {
        trainingRobot().use { robot ->
            val initial = robot.robotState.value
            val locate = requireNotNull(robot.locate)
            val first = requireNotNull(locate.submit())
            advance(250)
            replies.single()(true)
            assertEquals(LocateFeedback(first, LocateOutcome.Accepted), locate.feedback.value)
            assertSame(initial, robot.robotState.value)
            val second = requireNotNull(locate.submit())
            advance(250)
            replies.first()(true)
            assertEquals(LocateFeedback(second, LocateOutcome.Pending), locate.feedback.value)
            replies.last()(false)
            assertEquals(LocateFeedback(second, LocateOutcome.Rejected), locate.feedback.value)
            assertSame(initial, robot.robotState.value)
            assertEquals(listOf(first, second), writes)
        }
    }

    @Test fun aRetiredSimulatorCannotWriteOrAcceptAnOutstandingReply() {
        trainingRobot().use { robot ->
            val locate = requireNotNull(robot.locate)
            val first = requireNotNull(locate.submit())
            robot.close()
            advance(250)
            assertEquals(emptyList<Long>(), writes)
            assertEquals(LocateFeedback(first, LocateOutcome.Cancelled), locate.feedback.value)
            assertNull(locate.submit())
        }
        trainingRobot().use { robot ->
            val locate = requireNotNull(robot.locate)
            val id = requireNotNull(locate.submit())
            advance(250)
            robot.close()
            replies.single()(true)
            assertEquals(LocateFeedback(id, LocateOutcome.UnknownOutcome), locate.feedback.value)
        }
    }

    @Test fun onlyAnExplicitlySupportedSimulatorHasALocateWriter() {
        SimulatorRobotTransport().use { assertNull(it.locate) }
        assertTrue(writes.isEmpty())
    }
}
