package com.weback.robot.protocol.fixture

import com.weback.robot.domain.device.DeviceCapabilityRegistry
import com.weback.robot.domain.model.CommandExecutionState
import com.weback.robot.domain.model.CommandResult
import com.weback.robot.domain.model.RobotCommand
import com.weback.robot.domain.model.RobotState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.*
import org.junit.Test

class SimulatorDeviceCommandSessionTest {
    private val a = FixtureTarget("192.0.2.1:7000", "A")
    private val b = a.copy(identity = "B")
    private var now = 80L
    private val writers = mutableListOf<FixtureTarget>()
    private val commands = mutableListOf<RobotCommand>()
    private val replies = mutableListOf<(CommandResult) -> Unit>()
    private var duringConstruction: () -> Unit = {}
    private val session = SimulatorDeviceCommandSession({ now }) { target ->
        writers.add(target)
        duringConstruction()
        FixtureCommandWriter { command, reply ->
            commands.add(command)
            replies.add(reply)
        }
    }

    private fun proof(selection: FixtureSelection) =
        FixtureIdentityBinding(selection, selection.target, 50, 100, authorized = true)

    @Test fun identityEndpointAuthorizationCapabilityAndClockGateWriterConstruction() {
        val selection = session.select(a, DeviceCapabilityRegistry.simulator)
        val valid = proof(selection)
        for (binding in listOf(null, valid.copy(observed = b), valid.copy(authorized = false),
            valid.copy(observed = a.copy(endpoint = "192.0.2.2:7000")),
            valid.copy(issuedAtMs = 81), valid.copy(expiresAtMs = 80))) {
            assertFalse(session.submit(selection, binding, RobotCommand.CLEAN))
        }
        val readOnly = session.select(a, DeviceCapabilityRegistry.local("rapido-r8s-"))
        assertFalse(session.submit(readOnly, proof(readOnly), RobotCommand.CLEAN))
        for (unknownTarget in listOf(a.copy(identity = ""), a.copy(endpoint = ""))) {
            val unknown = session.select(unknownTarget, DeviceCapabilityRegistry.simulator)
            assertFalse(session.submit(unknown, proof(unknown), RobotCommand.CLEAN))
        }
        assertEquals(emptyList<FixtureTarget>(), writers)
        assertEquals(emptyList<RobotCommand>(), commands)

        val active = session.select(a, DeviceCapabilityRegistry.simulator)
        now = 99
        assertTrue(session.submit(active, proof(active), RobotCommand.CLEAN))
        assertFalse(session.submit(active, proof(active), RobotCommand.DOCK))
        replies.single()(CommandResult.Acknowledged(RobotState()))
        assertEquals(CommandExecutionState.Acknowledged(RobotCommand.CLEAN, 1, 99), session.outcome.value)
        now = 100
        assertFalse(session.submit(active, proof(active), RobotCommand.CLEAN))
        assertEquals(listOf(a), writers)
        assertEquals(listOf(RobotCommand.CLEAN), commands)
    }

    @Test fun disconnectDuringConstructionPreventsSend() {
        val selection = session.select(a, DeviceCapabilityRegistry.simulator)
        duringConstruction = session::disconnect
        assertFalse(session.submit(selection, proof(selection), RobotCommand.CLEAN))
        assertEquals(listOf(a), writers)
        assertTrue(commands.isEmpty())
        assertEquals(CommandExecutionState.Idle, session.outcome.value)
    }

    @Test fun expirationDuringConstructionPreventsSendAndReleasesAdmission() {
        val selection = session.select(a, DeviceCapabilityRegistry.simulator)
        duringConstruction = { now = 100 }
        assertFalse(session.submit(selection, proof(selection), RobotCommand.CLEAN))
        assertEquals(listOf(a), writers)
        assertTrue(commands.isEmpty())
        assertFalse(session.outcome.value is CommandExecutionState.InFlight)
        duringConstruction = {}
        assertTrue(session.submit(selection, proof(selection).copy(expiresAtMs = 120), RobotCommand.DOCK))
        assertEquals(listOf(RobotCommand.DOCK), commands)
    }

    @Test fun disconnectWhilePublishingPendingPreventsEvenWriterConstruction() {
        val selection = session.select(a, DeviceCapabilityRegistry.simulator)
        val observer = CoroutineScope(Dispatchers.Unconfined)
        try {
            observer.launch {
                session.outcome.collect { if (it is CommandExecutionState.Pending) session.disconnect() }
            }
            assertFalse(session.submit(selection, proof(selection), RobotCommand.CLEAN))
            assertTrue(writers.isEmpty())
            assertTrue(commands.isEmpty())
            assertEquals(CommandExecutionState.Idle, session.outcome.value)
        } finally {
            observer.cancel()
        }
    }

    @Test fun switchReopenAndDisconnectRetirePriorPermissionsAndReplies() {
        val first = session.select(a, DeviceCapabilityRegistry.simulator)
        assertTrue(session.submit(first, proof(first), RobotCommand.CLEAN))
        val second = session.select(b, DeviceCapabilityRegistry.simulator)
        assertFalse(session.submit(first, proof(first), RobotCommand.CLEAN))
        assertFalse(session.submit(second, proof(first), RobotCommand.CLEAN))
        assertTrue(session.submit(second, proof(second), RobotCommand.DOCK))
        val pendingB = CommandExecutionState.Pending(RobotCommand.DOCK, 2, 80)
        replies.first()(CommandResult.Acknowledged(RobotState()))
        assertEquals(pendingB, session.outcome.value)
        val reopened = session.select(a, DeviceCapabilityRegistry.simulator)
        assertFalse(session.submit(reopened, proof(first), RobotCommand.CLEAN))
        replies[1](CommandResult.Acknowledged(RobotState()))
        assertEquals(CommandExecutionState.Idle, session.outcome.value)
        assertTrue(session.submit(reopened, proof(reopened), RobotCommand.PAUSE))
        replies.first()(CommandResult.Acknowledged(RobotState()))
        assertEquals(CommandExecutionState.Pending(RobotCommand.PAUSE, 3, 80), session.outcome.value)
        replies.last()(CommandResult.Acknowledged(RobotState()))
        assertEquals(CommandExecutionState.Acknowledged(RobotCommand.PAUSE, 3, 80), session.outcome.value)
        assertTrue(session.submit(reopened, proof(reopened), RobotCommand.DOCK))
        session.disconnect()
        replies.last()(CommandResult.Acknowledged(RobotState()))
        assertFalse(session.submit(reopened, proof(reopened), RobotCommand.CLEAN))
        assertEquals(CommandExecutionState.Idle, session.outcome.value)
        assertEquals(listOf(a, b, a, a), writers)
        assertEquals(listOf(RobotCommand.CLEAN, RobotCommand.DOCK, RobotCommand.PAUSE, RobotCommand.DOCK), commands)
    }
}
