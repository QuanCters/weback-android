package com.weback.robot.provisioning

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal enum class TrainingProfile(val permission: String?) {
    Unknown(null), Unsupported(null), Ble("nearby device"), SoftAp("nearby Wi-Fi")
}

internal enum class TrainingPhase {
    Idle, UnknownModel, UnsupportedTransport, Permission, Denied, Ready,
    Insecure, Transferring, Confirmed, TimedOut, Failed
}

internal data class TrainingState(val phase: TrainingPhase, val network: String)

internal interface TrainingClient {
    val secure: Boolean
    val network: String
    /** Consume the transient frames before returning. Deliver completion on the wizard dispatcher. */
    fun begin(profile: TrainingProfile, frames: List<ByteArray>, confirmed: () -> Unit)
    fun restore(previous: String)
}

private val trainingCodec = FixtureProvisioningFrames(byteArrayOf(0x31, 0x7e))

internal class InProcessTrainingClient(private val scope: CoroutineScope) : TrainingClient {
    override val secure = true
    override var network = "network-A"
        private set
    private var reply: Job? = null

    override fun begin(profile: TrainingProfile, frames: List<ByteArray>, confirmed: () -> Unit) {
        require(profile.permission != null && frames.isNotEmpty())
        trainingCodec.reassemble(frames).fill(0)
        network = "network-B"
        reply = scope.launch {
            delay(250)
            confirmed()
        }
    }

    override fun restore(previous: String) {
        reply?.cancel()
        network = previous
    }
}

/** The Debug wizard and its fake callbacks share the UI dispatcher. */
internal class TrainingProvisioning(
    private val scope: CoroutineScope,
    private val client: TrainingClient,
    private val requestPermission: (String) -> Unit
) {
    private val current = MutableStateFlow(TrainingState(TrainingPhase.Idle, client.network))
    val state = current.asStateFlow()
    private var profile = TrainingProfile.Unknown
    private class Transfer(val previousNetwork: String, var timer: Job? = null)
    private var transfer: Transfer? = null

    fun select(selection: TrainingProfile) {
        if (transfer != null) return
        profile = selection
        show(when (selection) {
            TrainingProfile.Unknown -> TrainingPhase.UnknownModel
            TrainingProfile.Unsupported -> TrainingPhase.UnsupportedTransport
            else -> TrainingPhase.Permission
        })
        selection.permission?.let(requestPermission)
    }

    fun permission(allowed: Boolean) {
        if (current.value.phase == TrainingPhase.Permission) {
            show(if (allowed) TrainingPhase.Ready else TrainingPhase.Denied)
        }
    }

    fun confirm(secret: CharArray) {
        try {
            if (current.value.phase != TrainingPhase.Ready || secret.isEmpty()) return
            if (!client.secure) {
                show(TrainingPhase.Insecure)
                return
            }
            val frames = try {
                trainingCodec.encode(secret.concatToString())
            } catch (_: IllegalArgumentException) {
                show(TrainingPhase.Failed)
                return
            }
            val active = Transfer(client.network)
            transfer = active
            show(TrainingPhase.Transferring)
            try {
                active.timer = scope.launch {
                    delay(5_000)
                    if (transfer === active) retire(TrainingPhase.TimedOut)
                }
                client.begin(profile, frames) {
                    if (transfer === active) {
                        active.timer?.cancel()
                        transfer = null
                        show(TrainingPhase.Confirmed)
                    }
                }
                if (transfer === active) show(TrainingPhase.Transferring)
            } catch (_: RuntimeException) {
                if (transfer === active) retire(TrainingPhase.Failed)
            } finally {
                frames.forEach { it.fill(0) }
            }
        } finally {
            secret.fill('\u0000')
        }
    }

    fun cancel() = retire(TrainingPhase.Idle)

    private fun retire(phase: TrainingPhase) {
        val active = transfer
        transfer = null
        active?.timer?.cancel()
        if (active != null) client.restore(active.previousNetwork)
        show(phase)
    }

    private fun show(phase: TrainingPhase) {
        current.value = TrainingState(phase, client.network)
    }
}
