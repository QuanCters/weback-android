package com.weback.robot.ui

import com.weback.robot.core.DispatcherProvider
import com.weback.robot.core.MonotonicClock
import com.weback.robot.domain.model.CommandExecutionState
import com.weback.robot.domain.model.CommandRejectionReason
import com.weback.robot.domain.model.ControlAvailability
import com.weback.robot.domain.model.CommandResult
import com.weback.robot.domain.model.RobotCommand
import com.weback.robot.domain.model.RobotMode
import com.weback.robot.domain.model.RobotState
import com.weback.robot.protocol.RobotTransport
import com.weback.robot.protocol.SimulatorConfig
import com.weback.robot.protocol.SimulatorRobotTransport
import com.weback.robot.testutils.TestDispatcherProvider
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.DisposableHandle
import kotlinx.coroutines.Delay
import kotlinx.coroutines.ExperimentalForInheritanceCoroutinesApi
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.InternalCoroutinesApi
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

internal class AcceptanceFixture : RobotTransport {
    override val robotState = MutableStateFlow(RobotState(mode = RobotMode.DOCK))
    val calls = mutableListOf<Pair<Long, RobotCommand>>()
    var acceptInline = true
    val acceptances = mutableListOf<() -> Unit>()
    val replies = mutableListOf<CompletableDeferred<CommandResult>>()

    override suspend fun sendCommand(command: RobotCommand): CommandResult =
        error("Expected a correlated command")

    override suspend fun sendCommand(
        command: RobotCommand,
        commandId: Long,
        onAccepted: () -> Unit
    ): CommandResult {
        calls += commandId to command
        val reply = CompletableDeferred<CommandResult>()
        replies += reply
        acceptances += onAccepted
        if (acceptInline) onAccepted()
        return reply.await()
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class DashboardCommandOutcomeTest {
    private val scheduler = TestCoroutineScheduler()
    private val dispatcher = StandardTestDispatcher(scheduler)
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val fixture = AcceptanceFixture()
    private val vm = DashboardViewModel(fixture, TestDispatcherProvider(dispatcher), scope,
        MonotonicClock { scheduler.currentTime }, commandTimeoutMs = 100)
    private val state get() = vm.uiState.value

    @After fun close() {
        scope.cancel()
        scheduler.runCurrent()
    }

    @Test fun `WB-012-DEF-01 accepted clean timeout and dismissal block a later clean`() {
        vm.onIntent(DashboardIntent.Clean)
        val first = (state.commandState as CommandExecutionState.Pending).commandId
        scheduler.runCurrent()
        assertEquals(first, (state.commandState as CommandExecutionState.TransportAccepted).commandId)
        vm.onIntent(DashboardIntent.Clean)
        vm.onIntent(DashboardIntent.Dock)
        vm.onIntent(DashboardIntent.DismissCommandFeedback)
        scheduler.runCurrent()
        assertFalse(state.controls.canClean)
        assertEquals(listOf(first to RobotCommand.CLEAN), fixture.calls)
        assertEquals(RobotMode.DOCK, state.mode)

        scheduler.advanceTimeBy(100)
        scheduler.runCurrent()
        assertEquals(first, (state.commandState as CommandExecutionState.UnknownOutcome).commandId)
        assertEquals(RobotMode.DOCK, state.mode)
        assertEquals(1, fixture.calls.size)

        vm.onIntent(DashboardIntent.DismissCommandFeedback)
        scheduler.runCurrent()
        vm.onIntent(DashboardIntent.Clean)
        scheduler.runCurrent()
        assertEquals(listOf(first to RobotCommand.CLEAN), fixture.calls)
        assertEquals(RobotMode.DOCK, state.mode)
    }

    @Test fun `WB-012-DEF-02 dashboard owners serialize shared transport calls and use distinct IDs`() {
        val otherScope = CoroutineScope(SupervisorJob() + dispatcher)
        try {
            val other = DashboardViewModel(fixture, TestDispatcherProvider(dispatcher), otherScope,
                MonotonicClock { scheduler.currentTime }, commandTimeoutMs = 100)
            vm.onIntent(DashboardIntent.Clean)
            scheduler.runCurrent()
            val first = fixture.calls.single().first
            assertEquals(first, (state.commandState as CommandExecutionState.TransportAccepted).commandId)

            // The first send is suspended in the transport when the second owner submits.
            other.onIntent(DashboardIntent.Clean)
            scheduler.runCurrent()
            assertEquals(listOf(first to RobotCommand.CLEAN), fixture.calls)

            val cleaning = RobotState(mode = RobotMode.CLEAN)
            fixture.robotState.value = cleaning
            fixture.replies.single().complete(CommandResult.Acknowledged(cleaning))
            scheduler.runCurrent()
            assertEquals(first, (state.commandState as CommandExecutionState.Acknowledged).commandId)
            other.onIntent(DashboardIntent.Dock)
            scheduler.runCurrent()
            assertEquals(listOf(RobotCommand.CLEAN, RobotCommand.DOCK), fixture.calls.map { it.second })
            val second = fixture.calls.last().first
            assertFalse("The next owner reused the settled command ID", first == second)

            val docked = CommandResult.Acknowledged(RobotState(mode = RobotMode.DOCK))
            other.settleCommandResult(RobotCommand.DOCK, first, docked)
            other.settleCommandResult(RobotCommand.CLEAN, second, docked)
            val beforeConfirmation = other.uiState.value
            assertEquals(second, (beforeConfirmation.commandState as CommandExecutionState.TransportAccepted).commandId)
            assertEquals(RobotMode.CLEAN, beforeConfirmation.mode)

            fixture.replies.last().complete(docked)
            scheduler.runCurrent()
            val confirmed = other.uiState.value
            assertEquals(second, (confirmed.commandState as CommandExecutionState.Acknowledged).commandId)
            assertEquals(RobotMode.DOCK, confirmed.mode)
        } finally {
            otherScope.cancel()
        }
    }

    @Test fun simulatorPreAcceptanceCancellationReleasesSharedAdmission() {
        val dispatchers = TestDispatcherProvider(dispatcher)
        val simulator = SimulatorRobotTransport(dispatcherProvider = dispatchers, config = SimulatorConfig(ackDelayMs = 20))
        val peerScope = CoroutineScope(SupervisorJob() + dispatcher)
        try {
            val first = DashboardViewModel(simulator, dispatchers, scope)
            val peer = DashboardViewModel(simulator, dispatchers, peerScope)
            first.onIntent(DashboardIntent.Clean)
            scheduler.runCurrent()
            assertEquals(1L, (peer.uiState.value.commandState as CommandExecutionState.Pending).commandId)
            scope.cancel()
            scheduler.runCurrent()
            assertEquals(CommandExecutionState.Idle, peer.uiState.value.commandState)
            peer.onIntent(DashboardIntent.Clean)
            scheduler.advanceTimeBy(20)
            scheduler.runCurrent()
            assertEquals(2L, (peer.uiState.value.commandState as CommandExecutionState.Acknowledged).commandId)
            assertEquals(RobotMode.CLEAN, peer.uiState.value.mode)
        } finally {
            simulator.close()
            peerScope.cancel()
            scheduler.runCurrent()
        }
    }

    @Test fun peerSeesSharedStateAndCannotSettleEvenWithMatchingCommandAndId() {
        val peer = DashboardViewModel(fixture, TestDispatcherProvider(dispatcher), scope)
        vm.onIntent(DashboardIntent.Clean)
        val pending = state.commandState as CommandExecutionState.Pending
        val ack = CommandResult.Acknowledged(RobotState(mode = RobotMode.CLEAN))
        peer.settleCommandResult(RobotCommand.CLEAN, pending.commandId, ack)
        assertEquals(pending, peer.uiState.value.commandState)

        scheduler.runCurrent()
        val accepted = CommandExecutionState.TransportAccepted(RobotCommand.CLEAN, pending.commandId)
        assertEquals(accepted, peer.uiState.value.commandState)
        peer.settleCommandResult(RobotCommand.CLEAN, pending.commandId, ack)
        assertEquals(accepted, peer.uiState.value.commandState)
        assertEquals(RobotMode.DOCK, peer.uiState.value.mode)

        fixture.replies.single().complete(ack)
        scheduler.runCurrent()
        assertEquals(pending.commandId, (peer.uiState.value.commandState as CommandExecutionState.Acknowledged).commandId)
        assertEquals(RobotMode.CLEAN, peer.uiState.value.mode)

        val replacementScope = CoroutineScope(SupervisorJob() + dispatcher)
        try {
            scope.cancel()
            scheduler.runCurrent()
            val recreated = DashboardViewModel(fixture, TestDispatcherProvider(dispatcher), replacementScope)
            assertEquals(RobotMode.DOCK, fixture.robotState.value.mode)
            assertEquals(RobotMode.CLEAN, recreated.uiState.value.mode)
            assertTrue(recreated.uiState.value.controls.canPause)
            recreated.onIntent(DashboardIntent.Pause)
            scheduler.runCurrent()
            assertEquals(listOf(RobotCommand.CLEAN, RobotCommand.PAUSE), fixture.calls.map { it.second })
            assertEquals(RobotMode.CLEAN, recreated.uiState.value.mode)
        } finally {
            replacementScope.cancel()
            scheduler.runCurrent()
        }
    }

    @Test fun recreatedDashboardRetainsUncertaintyAndIndependentTransportCanDispatch() {
        vm.onIntent(DashboardIntent.Clean)
        scheduler.runCurrent()
        scope.cancel()
        scheduler.runCurrent()
        val unknown = state.commandState as CommandExecutionState.UnknownOutcome
        val replacementScope = CoroutineScope(SupervisorJob() + dispatcher)
        try {
            val recreated = DashboardViewModel(fixture, TestDispatcherProvider(dispatcher), replacementScope)
            assertEquals(unknown, recreated.uiState.value.commandState)
            fixture.robotState.value = RobotState(mode = RobotMode.CLEAN)
            scheduler.runCurrent()
            recreated.onIntent(DashboardIntent.DismissCommandFeedback)
            recreated.onIntent(DashboardIntent.Pause)
            recreated.onIntent(DashboardIntent.Dock)
            recreated.settleCommandResult(RobotCommand.CLEAN, unknown.commandId,
                CommandResult.Acknowledged(RobotState(mode = RobotMode.DOCK)))
            scheduler.runCurrent()
            assertEquals(unknown, recreated.uiState.value.commandState)
            assertEquals(ControlAvailability.ALL_DISABLED, recreated.uiState.value.controls)
            assertEquals(RobotMode.CLEAN, recreated.uiState.value.mode)
            assertEquals(listOf(unknown.commandId to RobotCommand.CLEAN), fixture.calls)

            val fresh = AcceptanceFixture()
            val independent = DashboardViewModel(fresh, TestDispatcherProvider(dispatcher), replacementScope)
            independent.onIntent(DashboardIntent.Clean)
            scheduler.runCurrent()
            assertEquals(listOf(1L to RobotCommand.CLEAN), fresh.calls)
            assertEquals(unknown, recreated.uiState.value.commandState)
        } finally {
            replacementScope.cancel()
            scheduler.runCurrent()
        }
    }

    @Test fun cancelledSendCannotAcceptItsPendingReplacement() {
        fixture.acceptInline = false
        vm.onIntent(DashboardIntent.Clean)
        scheduler.runCurrent()
        val oldId = fixture.calls.single().first
        val oldAcceptance = fixture.acceptances.single()
        scope.cancel()
        scheduler.runCurrent()
        val replacementScope = CoroutineScope(SupervisorJob() + dispatcher)
        try {
            val peer = DashboardViewModel(fixture, TestDispatcherProvider(dispatcher), replacementScope)
            peer.onIntent(DashboardIntent.Clean)
            scheduler.runCurrent()
            val pending = peer.uiState.value.commandState as CommandExecutionState.Pending
            assertTrue(oldId != pending.commandId)
            oldAcceptance()
            scheduler.runCurrent()
            assertEquals(pending, peer.uiState.value.commandState)
            assertEquals(listOf(oldId to RobotCommand.CLEAN, pending.commandId to RobotCommand.CLEAN), fixture.calls)
            fixture.acceptances.last()()
            scheduler.runCurrent()
            assertEquals(CommandExecutionState.TransportAccepted(RobotCommand.CLEAN, pending.commandId),
                peer.uiState.value.commandState)
        } finally {
            replacementScope.cancel()
            scheduler.runCurrent()
        }
    }

    @Test fun simultaneousDashboardAdmissionsShareOneWinningSend() {
        val peer = DashboardViewModel(fixture, TestDispatcherProvider(dispatcher), scope)
        val barrier = CyclicBarrier(2)
        val threads = Executors.newFixedThreadPool(2)
        try {
            listOf(vm, peer).map { dashboard ->
                threads.submit {
                    barrier.await(5, TimeUnit.SECONDS)
                    dashboard.onIntent(DashboardIntent.Clean)
                }
            }.forEach { it.get(10, TimeUnit.SECONDS) }
            scheduler.runCurrent()
            val id = fixture.calls.single().first
            val expected = CommandExecutionState.TransportAccepted(RobotCommand.CLEAN, id)
            assertEquals(expected, state.commandState)
            assertEquals(expected, peer.uiState.value.commandState)
        } finally {
            threads.shutdownNow()
        }
    }

    @Test fun transportReportedTimeoutAfterAcceptanceIsUncertain() {
        vm.onIntent(DashboardIntent.Clean)
        scheduler.runCurrent()
        fixture.replies.single().complete(CommandResult.Rejected(CommandRejectionReason.TIMEOUT, "deadline"))
        scheduler.runCurrent()
        assertEquals(1L, (state.commandState as CommandExecutionState.UnknownOutcome).commandId)
        assertEquals(RobotMode.DOCK, state.mode)
        assertEquals(listOf(1L to RobotCommand.CLEAN), fixture.calls)
    }

    @Test fun cancellationAfterAcceptancePreservesTelemetryAndNeverDispatchesAgain() {
        vm.onIntent(DashboardIntent.Clean)
        scheduler.runCurrent()
        val accepted = state.commandState as CommandExecutionState.TransportAccepted
        fixture.robotState.value = RobotState(mode = RobotMode.IDLE)
        scheduler.runCurrent()
        assertEquals(accepted, state.commandState)
        scope.cancel()
        scheduler.advanceUntilIdle()
        assertEquals(accepted.commandId, (state.commandState as CommandExecutionState.UnknownOutcome).commandId)
        val beforeLateAck = state
        vm.settleCommandResult(RobotCommand.CLEAN, accepted.commandId,
            CommandResult.Acknowledged(RobotState(mode = RobotMode.CLEAN)))
        scheduler.runCurrent()
        assertEquals(beforeLateAck, state)
        assertEquals(RobotMode.IDLE, state.mode)
        assertEquals(listOf(accepted.commandId to RobotCommand.CLEAN), fixture.calls)
    }

    @Test fun startAndResumeRequireCurrentEligibleTelemetry() {
        for ((mode, intent) in listOf(RobotMode.DOCK to DashboardIntent.Clean,
            RobotMode.PAUSED to DashboardIntent.Resume)) {
            for (report in listOf(RobotState(mode = mode, hasCurrentStatus = false),
                RobotState(mode = mode, batteryPercentage = 14), RobotState(mode = mode, errorCode = 9002))) {
                fixture.robotState.value = report
                scheduler.runCurrent()
                assertFalse(state.controls.canClean)
                assertFalse(state.controls.canResume)
                vm.onIntent(intent)
                scheduler.runCurrent()
                assertTrue(state.commandState is CommandExecutionState.Rejected)
                assertTrue(fixture.calls.isEmpty())
            }
        }
    }

    @Test fun cleaningLifecycleWaitsForEachCorrelatedReply() {
        val steps = listOf(
            Triple(DashboardIntent.Clean, RobotCommand.CLEAN, RobotMode.CLEAN),
            Triple(DashboardIntent.Pause, RobotCommand.PAUSE, RobotMode.PAUSED),
            Triple(DashboardIntent.Resume, RobotCommand.RESUME, RobotMode.CLEAN)
        )
        var previous = RobotMode.DOCK
        for ((index, step) in steps.withIndex()) {
            val (intent, command, target) = step
            val id = index + 1L
            vm.onIntent(intent)
            scheduler.runCurrent()
            assertEquals(id to command, fixture.calls[index])
            assertEquals(CommandExecutionState.TransportAccepted(command, id), state.commandState)
            assertEquals(previous, state.mode)
            fixture.replies[index].complete(CommandResult.Acknowledged(RobotState(mode = target)))
            scheduler.runCurrent()
            assertEquals(id, (state.commandState as CommandExecutionState.Acknowledged).commandId)
            assertEquals(target, state.mode)
            previous = target
        }
        assertEquals(3, fixture.calls.size)
    }

    @Test fun dockAdmissionUsesCurrentReportAndDockCapability() {
        for (report in listOf(RobotState(mode = RobotMode.DOCK), RobotState(mode = RobotMode.CHARGING),
            RobotState(mode = RobotMode.CLEAN, supportsDock = false),
            RobotState(mode = RobotMode.PAUSED, hasCurrentStatus = false))) {
            fixture.robotState.value = report
            scheduler.runCurrent()
            assertFalse(state.controls.canDock)
            vm.onIntent(DashboardIntent.Dock)
            scheduler.runCurrent()
            assertTrue(state.commandState is CommandExecutionState.Rejected)
            assertTrue(fixture.calls.isEmpty())
        }
    }

    @Test fun acceptedDockTimeoutIgnoresDuplicateIntentAndLateConfirmation() {
        fixture.robotState.value = RobotState(mode = RobotMode.CLEAN)
        vm.onIntent(DashboardIntent.Dock)
        scheduler.runCurrent()
        assertEquals(RobotMode.CLEAN, state.mode)
        assertFalse(state.isDocked)
        vm.onIntent(DashboardIntent.Dock)
        scheduler.advanceTimeBy(100)
        scheduler.runCurrent()
        val uncertain = state.commandState as CommandExecutionState.UnknownOutcome
        vm.settleCommandResult(RobotCommand.DOCK, uncertain.commandId,
            CommandResult.Acknowledged(RobotState(mode = RobotMode.DOCK)))
        vm.onIntent(DashboardIntent.Dock)
        scheduler.runCurrent()
        assertEquals(uncertain, state.commandState)
        assertEquals(RobotMode.CLEAN, state.mode)
        assertEquals(listOf(1L to RobotCommand.DOCK), fixture.calls)
    }

    @OptIn(InternalCoroutinesApi::class)
    @Test fun closeAtWorkerTimeoutRegistrationPreventsSimulatorSend() {
        var sendSettlements = 0
        val providers = TestDispatcherProvider(dispatcher)
        val simulator = SimulatorRobotTransport(RobotState(mode = RobotMode.DOCK), providers,
            clock = MonotonicClock { sendSettlements++; scheduler.currentTime })
        var registrations = 0
        // withTimeout registers this deadline after prepareDispatch has sampled eligible status.
        val workerDispatcher = object : CoroutineDispatcher(), Delay by dispatcher {
            override fun dispatch(context: CoroutineContext, block: Runnable) = dispatcher.dispatch(context, block)
            override fun invokeOnTimeout(timeMillis: Long, block: Runnable, context: CoroutineContext): DisposableHandle {
                registrations++
                simulator.close()
                return dispatcher.invokeOnTimeout(timeMillis, block, context)
            }
        }
        val workerProviders = object : DispatcherProvider by providers {
            override val main = workerDispatcher
        }
        try {
            val dashboard = DashboardViewModel(simulator, workerProviders, scope)
            dashboard.onIntent(DashboardIntent.Clean)
            assertTrue(dashboard.uiState.value.commandState is CommandExecutionState.Pending)
            scheduler.runCurrent()
            assertEquals(1, registrations)
            assertFalse(simulator.robotState.value.hasCurrentStatus)
            assertEquals(RobotMode.DOCK, simulator.robotState.value.mode)
            assertTrue(dashboard.uiState.value.commandState is CommandExecutionState.Rejected)
            assertEquals("Simulator send settled after close won handoff", 0, sendSettlements)
            assertEquals(CommandRejectionReason.INVALID_TRANSITION,
                (dashboard.uiState.value.commandState as CommandExecutionState.Rejected).reason)
        } finally {
            simulator.close()
        }
    }

    @Test fun closeAfterSimulatorHandoffRejectsPendingCommandBeforeMutation() {
        val providers = TestDispatcherProvider(dispatcher)
        val simulator = SimulatorRobotTransport(RobotState(mode = RobotMode.DOCK), providers,
            config = SimulatorConfig(ackDelayMs = 20))
        val dashboard = DashboardViewModel(simulator, providers, scope)
        try {
            dashboard.onIntent(DashboardIntent.Clean)
            scheduler.runCurrent()
            val pending = dashboard.uiState.value.commandState as CommandExecutionState.Pending
            simulator.close()
            scheduler.advanceTimeBy(20)
            scheduler.runCurrent()
            val rejected = dashboard.uiState.value.commandState as CommandExecutionState.Rejected
            assertEquals(pending.commandId, rejected.commandId)
            assertEquals(CommandRejectionReason.TRANSPORT_ERROR, rejected.reason)
            assertEquals(RobotMode.DOCK, simulator.robotState.value.mode)
            assertFalse(simulator.robotState.value.hasCurrentStatus)
        } finally {
            simulator.close()
        }
    }

    @OptIn(ExperimentalForInheritanceCoroutinesApi::class)
    @Test fun legacyDecoratorReturningPreCloseSnapshotCountsEntryDespiteSimulatorRejection() {
        val providers = TestDispatcherProvider(dispatcher)
        val simulator = SimulatorRobotTransport(RobotState(mode = RobotMode.DOCK), providers)
        var closeOnRead = false
        var wrapperEntries = 0
        val legacy = object : RobotTransport by simulator {
            override val robotState = object : StateFlow<RobotState> by simulator.robotState {
                override val value: RobotState
                    get() {
                        val snapshot = simulator.robotState.value
                        if (closeOnRead) {
                            closeOnRead = false
                            simulator.close()
                        }
                        return snapshot
                    }
            }
            override suspend fun sendCommand(command: RobotCommand, commandId: Long, onAccepted: () -> Unit): CommandResult {
                wrapperEntries++
                return simulator.sendCommand(command, commandId, onAccepted)
            }
        }
        try {
            val dashboard = DashboardViewModel(legacy, providers, scope)
            scheduler.runCurrent()
            dashboard.onIntent(DashboardIntent.Clean)
            closeOnRead = true
            scheduler.runCurrent()
            assertFalse(closeOnRead)
            assertEquals(1, wrapperEntries)
            assertEquals(CommandRejectionReason.TRANSPORT_ERROR,
                (dashboard.uiState.value.commandState as CommandExecutionState.Rejected).reason)
            assertEquals(RobotMode.DOCK, simulator.robotState.value.mode)
            assertFalse(simulator.robotState.value.hasCurrentStatus)
        } finally {
            simulator.close()
        }
    }

    @Test fun closingSimulatorWithdrawsCleanAndDockBeforeDispatch() = assertClosedSimulatorCannotDispatch(closeBeforeIntent = true)

    @Test fun closingAfterIntentButBeforeWorkerRunsWithdrawsDispatch() = assertClosedSimulatorCannotDispatch(closeBeforeIntent = false)

    private fun assertClosedSimulatorCannotDispatch(closeBeforeIntent: Boolean) {
        for ((mode, intent) in listOf(RobotMode.DOCK to DashboardIntent.Clean, RobotMode.CLEAN to DashboardIntent.Dock)) {
            val real = SimulatorRobotTransport(RobotState(mode = mode), TestDispatcherProvider(dispatcher))
            var sends = 0
            val counted = object : RobotTransport by real {
                override suspend fun sendCommand(command: RobotCommand, commandId: Long, onAccepted: () -> Unit): CommandResult {
                    sends++
                    return real.sendCommand(command, commandId, onAccepted)
                }
            }
            val screen = DashboardViewModel(counted, TestDispatcherProvider(dispatcher), scope)
            try {
                assertTrue(if (mode == RobotMode.DOCK) screen.uiState.value.controls.canClean else screen.uiState.value.controls.canDock)
                if (closeBeforeIntent) real.close()
                screen.onIntent(intent)
                if (!closeBeforeIntent) real.close()
                scheduler.runCurrent()
                assertEquals("Closed simulator accepted $intent for dispatch", 0, sends)
                assertFalse(screen.uiState.value.hasCurrentStatus)
                assertFalse(screen.uiState.value.controls.canClean)
                assertFalse(screen.uiState.value.controls.canDock)
            } finally {
                real.close()
            }
        }
    }

    @Test fun dockedReportWhileDockIsPendingCannotReleaseAdmissionBeforeSettlement() {
        fixture.robotState.value = RobotState(mode = RobotMode.PAUSED)
        vm.onIntent(DashboardIntent.Dock)
        scheduler.runCurrent()
        fixture.robotState.value = RobotState(mode = RobotMode.DOCK)
        scheduler.runCurrent()
        assertTrue(state.commandState is CommandExecutionState.TransportAccepted)
        vm.onIntent(DashboardIntent.Clean)
        scheduler.runCurrent()
        assertEquals(listOf(1L to RobotCommand.DOCK), fixture.calls)
        scheduler.advanceTimeBy(100)
        scheduler.runCurrent()
        val outcome = state.commandState
        assertTrue("A dock status report cannot acknowledge command 1", outcome is CommandExecutionState.UnknownOutcome)
        assertEquals(1L, (outcome as CommandExecutionState.UnknownOutcome).commandId)
        assertEquals(RobotCommand.DOCK, outcome.command)
        assertTrue(state.controls.canClean)
        assertEquals(listOf(1L to RobotCommand.DOCK), fixture.calls)
    }

    @Test fun currentDockedTelemetryAfterUncertainDockRestoresDeliberateControl() {
        fixture.robotState.value = RobotState(mode = RobotMode.CLEAN)
        vm.onIntent(DashboardIntent.Dock)
        scheduler.runCurrent()
        scheduler.advanceTimeBy(100)
        scheduler.runCurrent()
        val expired = state.commandState as CommandExecutionState.UnknownOutcome
        fixture.robotState.value = RobotState(mode = RobotMode.DOCK, hasCurrentStatus = false)
        scheduler.runCurrent()
        assertEquals(expired, state.commandState)
        fixture.robotState.value = RobotState(mode = RobotMode.CHARGING)
        scheduler.runCurrent()
        val outcome = state.commandState
        assertTrue("A dock status report cannot acknowledge command 1", outcome is CommandExecutionState.UnknownOutcome)
        assertEquals(1L, (outcome as CommandExecutionState.UnknownOutcome).commandId)
        assertEquals(RobotCommand.DOCK, outcome.command)
        assertTrue(state.controls.canClean)
        assertEquals(listOf(1L to RobotCommand.DOCK), fixture.calls)
        vm.onIntent(DashboardIntent.Clean)
        scheduler.runCurrent()
        val pending = state.commandState
        vm.settleCommandResult(RobotCommand.DOCK, expired.commandId, CommandResult.Acknowledged(RobotState(mode = RobotMode.DOCK)))
        assertEquals(pending, state.commandState)
        assertEquals(RobotMode.CHARGING, state.mode)
        assertEquals(listOf(1L to RobotCommand.DOCK, 2L to RobotCommand.CLEAN), fixture.calls)
    }

    @Test fun unavailableReportCannotExplainRejectionUsingOldBatteryOrFault() {
        for (report in listOf(RobotState(batteryPercentage = 4), RobotState(mode = RobotMode.FAULT, errorCode = 42))) {
            fixture.robotState.value = report.copy(hasCurrentStatus = false)
            vm.onIntent(DashboardIntent.Clean)
            scheduler.runCurrent()
            val rejection = state.commandState as CommandExecutionState.Rejected
            assertEquals(CommandRejectionReason.INVALID_TRANSITION, rejection.reason)
            assertEquals("Current simulator status is unavailable.", rejection.message)
        }
        assertTrue(fixture.calls.isEmpty())
    }

    @Test fun refusedDockCanBeRequestedAgainOnlyByExplicitIntent() {
        fixture.robotState.value = RobotState(mode = RobotMode.PAUSED)
        vm.onIntent(DashboardIntent.Dock)
        scheduler.runCurrent()
        fixture.replies.single().complete(CommandResult.Rejected(
            CommandRejectionReason.TRANSPORT_REJECTED, "Dock unavailable"))
        scheduler.advanceUntilIdle()
        assertTrue(state.commandState is CommandExecutionState.Rejected)
        assertEquals(RobotMode.PAUSED, state.mode)
        assertTrue(state.controls.canDock)
        assertEquals(listOf(1L to RobotCommand.DOCK), fixture.calls)
        vm.onIntent(DashboardIntent.Dock)
        scheduler.runCurrent()
        assertEquals(listOf(1L to RobotCommand.DOCK, 2L to RobotCommand.DOCK), fixture.calls)
    }

    @Test fun cancelledAcceptedDockStaysUncertainOnReplacementDashboard() {
        fixture.robotState.value = RobotState(mode = RobotMode.PAUSED)
        vm.onIntent(DashboardIntent.Dock)
        scheduler.runCurrent()
        scope.cancel()
        scheduler.runCurrent()

        val replacementScope = CoroutineScope(SupervisorJob() + dispatcher)
        try {
            val peer = DashboardViewModel(fixture, TestDispatcherProvider(dispatcher), replacementScope)
            val uncertain = peer.uiState.value.commandState as CommandExecutionState.UnknownOutcome
            assertEquals(RobotCommand.DOCK, uncertain.command)
            fixture.robotState.value = RobotState(mode = RobotMode.RETURNING_DOCK)
            scheduler.runCurrent()
            peer.onIntent(DashboardIntent.DismissCommandFeedback)
            peer.onIntent(DashboardIntent.Dock)
            scheduler.advanceUntilIdle()
            assertEquals(RobotMode.RETURNING_DOCK, peer.uiState.value.mode)
            assertEquals(uncertain, peer.uiState.value.commandState)
            assertEquals(listOf(1L to RobotCommand.DOCK), fixture.calls)
        } finally {
            replacementScope.cancel()
            scheduler.runCurrent()
        }
    }
}
