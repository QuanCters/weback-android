package com.weback.robot.provisioning

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TrainingProvisioningTest {
    private class RecordingClient(override val secure: Boolean = true) : TrainingClient {
        override var network = "network-A"
        var sends = 0
        var restores = 0
        var fail = false
        var reply: (() -> Unit)? = null
        var bytes = emptyList<ByteArray>()

        override fun begin(profile: TrainingProfile, frames: List<ByteArray>, confirmed: () -> Unit) {
            sends++
            bytes = frames
            network = "network-B"
            reply = confirmed
            if (fail) throw IllegalStateException("fixture-pass-31", Exception("fixture-pass-31"))
        }

        override fun restore(previous: String) {
            restores++
            network = previous
        }
    }

    @Test fun unknownAndUnsupportedNeverRequestPermissionAndDenialNeverStartsATransfer() = runTest {
        val client = RecordingClient()
        val prompts = mutableListOf<String>()
        val session = TrainingProvisioning(this, client, prompts::add)
        assertEquals(emptyList<String>(), prompts)
        session.select(TrainingProfile.Unknown)
        assertEquals(TrainingPhase.UnknownModel, session.state.value.phase)
        session.select(TrainingProfile.Unsupported)
        assertEquals(TrainingPhase.UnsupportedTransport, session.state.value.phase)
        assertTrue(prompts.isEmpty())
        session.select(TrainingProfile.Ble)
        session.permission(false)
        assertEquals(listOf("nearby device"), prompts)
        assertEquals(TrainingPhase.Denied, session.state.value.phase)
        assertEquals(0, client.sends)
        assertEquals("network-A", client.network)
    }

    @Test fun failuresExposeOnlyFixedStateAndInsecureLinkCannotReceiveCredentials() = runTest {
        for (secure in listOf(false, true)) {
            val client = RecordingClient(secure).apply { fail = true }
            val session = TrainingProvisioning(this, client) {}
            session.select(TrainingProfile.SoftAp)
            session.permission(true)
            val secret = "fixture-pass-31".toCharArray()
            session.confirm(secret)
            assertTrue(secret.all { it == '\u0000' })
            assertEquals(if (secure) 1 else 0, client.sends)
            assertEquals(if (secure) 1 else 0, client.restores)
            assertTrue(client.bytes.all { frame -> frame.all { it == 0.toByte() } })
            assertEquals(if (secure) TrainingPhase.Failed else TrainingPhase.Insecure, session.state.value.phase)
            assertFalse(session.state.value.toString().contains("fixture-pass-31"))
            assertEquals("network-A", session.state.value.network)
        }
    }

    @Test fun cancellationAndTimeoutRestoreOnlyTheOriginatingTransferOnce() = runTest {
        for (timeout in listOf(false, true)) {
            val client = RecordingClient()
            val session = TrainingProvisioning(this, client) {}
            session.select(TrainingProfile.Ble)
            session.permission(true)
            session.confirm("fixture-pass-31".toCharArray())
            assertEquals("network-B", client.network)
            assertEquals(TrainingPhase.Transferring, session.state.value.phase)
            val late = requireNotNull(client.reply)
            if (timeout) { advanceTimeBy(5_000); runCurrent() } else session.cancel()
            late()
            assertEquals(if (timeout) TrainingPhase.TimedOut else TrainingPhase.Idle, session.state.value.phase)
            assertEquals(TrainingClientPhase.Idle, session.state.value.clientPhase)
            assertEquals("network-A", session.state.value.network)
            assertEquals(1, client.restores)
            assertEquals(1, client.sends)
            assertTrue(client.bytes.all { frame -> frame.all { it == 0.toByte() } })
        }
    }

    @Test fun explicitConfirmationIsRequiredAndOnlyTheMatchingReplyReportsSuccess() = runTest {
        val client = RecordingClient()
        val prompts = mutableListOf<String>()
        val session = TrainingProvisioning(this, client, prompts::add)
        session.select(TrainingProfile.SoftAp)
        assertEquals(listOf("nearby Wi-Fi"), prompts)
        session.permission(true)
        assertEquals(0, client.sends)
        session.confirm("first".toCharArray())
        val late = requireNotNull(client.reply)
        session.cancel()
        session.select(TrainingProfile.SoftAp)
        session.permission(true)
        session.confirm("second".toCharArray())
        late()
        assertEquals(TrainingPhase.Transferring, session.state.value.phase)
        requireNotNull(client.reply)()
        assertEquals(TrainingPhase.Confirmed, session.state.value.phase)
        assertEquals(2, client.sends)
        assertEquals(1, client.restores)
    }

    @Test fun checkedFailureAfterChangingNetworkRollsBackAndRedactsItsMessage() = runTest {
        val client = object : TrainingClient {
            override val secure = true
            override var network = "network-A"
            var restores = 0
            override fun begin(profile: TrainingProfile, frames: List<ByteArray>, confirmed: () -> Unit) {
                network = "network-B"
                throw Exception("fixture-pass-31", Exception("fixture-pass-31"))
            }
            override fun restore(previous: String) {
                restores++
                network = previous
            }
        }
        val wizard = TrainingProvisioning(this, client) {}
        wizard.select(TrainingProfile.Ble)
        wizard.permission(true)
        val secret = "fixture-pass-31".toCharArray()
        wizard.confirm(secret)
        assertEquals(TrainingPhase.Failed, wizard.state.value.phase)
        assertEquals("network-A", wizard.state.value.network)
        assertEquals(1, client.restores)
        assertFalse(wizard.state.value.toString().contains("fixture-pass-31"))
        assertTrue(secret.all { it == '\u0000' })
    }

    @Test fun inlineConfirmationCannotSettleATransferWhoseBeginFails() = runTest {
        lateinit var wizard: TrainingProvisioning
        var observedAfterReply: TrainingPhase? = null
        val client = object : TrainingClient {
            override val secure = true
            override var network = "network-A"
            var restores = 0

            override fun begin(profile: TrainingProfile, frames: List<ByteArray>, confirmed: () -> Unit) {
                assertEquals(TrainingProfile.Ble, profile)
                assertArrayEquals("test".toByteArray(), frames.single().drop(2).toByteArray())
                network = "network-B"
                confirmed()
                observedAfterReply = wizard.state.value.phase
                throw IllegalStateException("fixture failure after inline reply")
            }

            override fun restore(previous: String) {
                restores++
                network = previous
            }
        }
        wizard = TrainingProvisioning(this, client) {}
        wizard.select(TrainingProfile.Ble)
        wizard.permission(true)
        wizard.confirm("test".toCharArray())
        assertEquals(TrainingPhase.Transferring, observedAfterReply)
        assertEquals(TrainingPhase.Failed, wizard.state.value.phase)
        assertEquals(TrainingClientPhase.Idle, wizard.state.value.clientPhase)
        assertEquals("network-A", wizard.state.value.network)
        assertEquals("network-A", client.network)
        assertEquals(1, client.restores)
    }
}
