package com.weback.robot.control

import com.weback.robot.core.AuthMonotonicClock
import com.weback.robot.domain.auth.LifetimeEvaluation
import com.weback.robot.domain.auth.TokenExpiryPolicy
import com.weback.robot.domain.model.AuthCredentials
import com.weback.robot.domain.model.AuthFailureReason
import com.weback.robot.domain.model.SessionCredentials
import com.weback.robot.protocol.inventory.InventoryFetchResult
import com.weback.robot.protocol.pilot.PilotAuthProbeOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString

internal enum class ControlPhase {
    SIGN_IN, SIGNING_IN, UNVERIFIED_ORIGINS, EMPTY, TARGET_MISSING, SELECT, CONNECTING,
    WAITING, READY, BLOCKED, DISCONNECTED, AUTH_FAILED, INVENTORY_FAILED, CHALLENGE, EXPIRED,
    NETWORK_FAILED, SERVER_REJECTED, UNTRUSTED_RESPONSE
}
internal enum class ControlOutcome { NONE, PENDING, QUEUED, REJECTED, UNKNOWN }
internal sealed interface SignInDetail {
    data object Timeout : SignInDetail
    data object HttpError : SignInDetail
    data object ProfileMismatch : SignInDetail
    data class Declined(val code: Int) : SignInDetail
}
internal enum class BlockReason { UNVERIFIED, FAULT, STALE, FIRMWARE_MISMATCH }
internal class CommandReview(val action: R8sAction)

internal data class ControlState(
    val phase: ControlPhase = ControlPhase.SIGN_IN,
    val deviceLabel: String? = null,
    val firmware: String? = null,
    val battery: Int? = null,
    val mode: R8sMode? = null,
    val available: Set<R8sAction> = emptySet(),
    val review: CommandReview? = null,
    val outcome: ControlOutcome = ControlOutcome.NONE,
    val lastAction: R8sAction? = null,
    val origins: String? = null,
    val profileAvailable: Boolean = false,
    val signInDetail: SignInDetail? = null,
    val blockReason: BlockReason = BlockReason.UNVERIFIED
)

/** One login, one selected device, one socket. No credential enters the observable state. */
internal class ControlSession(
    private val profile: ControlProfile?,
    private val cloud: ControlCloud,
    private val clock: AuthMonotonicClock,
    private val utcMs: () -> Long
) : AutoCloseable {
    private val mutable = MutableStateFlow(ControlState(profileAvailable = profile != null))
    val state = mutable.asStateFlow()
    private var current: ControlState
        get() = mutable.value
        set(value) { mutable.value = value }

    private var ended = false
    private var token: SessionCredentials? = null
    private var socket: WebSocket? = null
    private var started = 0L
    private var previousElapsed = 0L
    private var previousUtc = 0L
    private var received: Long? = null
    private var workingStatus: String? = null
    private var submitted: Long? = null

    suspend fun login(credentials: AuthCredentials) {
        try {
            synchronized(this) {
                if (ended || current.phase != ControlPhase.SIGN_IN) return
                started = clock.elapsedRealtimeMs()
                if (!valid(started)) return
                if (profile != null && (profile.account != credentials.account ||
                        profile.callingCode != credentials.regionCallingCode)) {
                    return finish(ControlPhase.AUTH_FAILED, signInDetail = SignInDetail.ProfileMismatch)
                }
                current = current.copy(phase = ControlPhase.SIGNING_IN)
                if (ended) return
            }
            val result = try {
                cloud.login(credentials)
            } finally {
                credentials.wipeSecret()
            }
            val session = synchronized(this) {
                if (!valid()) return
                when (result) {
                    is PilotAuthProbeOutcome.Failed -> return finish(
                        when (result.reason) {
                            AuthFailureReason.ChallengeRequired -> ControlPhase.CHALLENGE
                            AuthFailureReason.NetworkUnavailable, AuthFailureReason.Timeout -> ControlPhase.NETWORK_FAILED
                            is AuthFailureReason.ServerRejected -> ControlPhase.SERVER_REJECTED
                            AuthFailureReason.UntrustedEndpoint, AuthFailureReason.RedirectRejected,
                            AuthFailureReason.MalformedResponse -> ControlPhase.UNTRUSTED_RESPONSE
                            else -> ControlPhase.AUTH_FAILED
                        },
                        signInDetail = when (val reason = result.reason) {
                            AuthFailureReason.Timeout -> SignInDetail.Timeout
                            is AuthFailureReason.ServerRejected ->
                                reason.serverCode?.let { SignInDetail.Declined(it) } ?: SignInDetail.HttpError
                            else -> null
                        }
                    )
                    is PilotAuthProbeOutcome.QuarantinedDynamicOrigins -> {
                        val origins = listOfNotNull(result.summary.apiOrigin, result.summary.wssOrigin)
                        return finish(ControlPhase.UNVERIFIED_ORIGINS, origins.joinToString("\n"))
                    }
                    is PilotAuthProbeOutcome.Authenticated -> result.session
                }.also {
                    if (profile == null || it.apiUrl != profile.apiUrl || it.wssUrl != profile.wssUrl) {
                        return finish(ControlPhase.UNVERIFIED_ORIGINS)
                    }
                    if (it.jwtToken.isBlank() || it.regionName.isBlank()) return finish(ControlPhase.AUTH_FAILED)
                    token = it
                    if (!valid()) return
                }
            }
            val inventory = cloud.inventory(session)
            synchronized(this) {
                if (!valid()) return
                val items = (inventory as? InventoryFetchResult.Success)?.items
                    ?: return finish(ControlPhase.INVENTORY_FAILED)
                if (items.isEmpty()) return finish(ControlPhase.EMPTY)
                val binding = requireNotNull(profile)
                val robot = items.singleOrNull { it.thingName == binding.thing }
                if (robot == null || robot.isAdmin != true || robot.subType != binding.subType ||
                    !robot.canObservePilotTelemetry || !R8sWire.matchesModel(robot.thingName, robot.subType)) {
                    return finish(ControlPhase.TARGET_MISSING)
                }
                current = current.copy(
                    phase = ControlPhase.SELECT,
                    deviceLabel = robot.nickname.takeIf { it != robot.thingName && it.isNotBlank() }?.take(80)
                )
            }
        } catch (cancelled: CancellationException) {
            close()
            throw cancelled
        } catch (_: Exception) {
            synchronized(this) {
                finish(if (token == null) ControlPhase.AUTH_FAILED else ControlPhase.INVENTORY_FAILED)
            }
        } finally {
            credentials.wipeSecret()
        }
    }

    @Synchronized
    fun select() {
        val session = token ?: return
        if (current.phase != ControlPhase.SELECT || !valid()) return
        current = current.copy(phase = ControlPhase.CONNECTING)
        if (ended) return
        try {
            val opened = cloud.open(session, listener)
            if (ended) opened.cancel() else socket = opened
        } catch (_: Exception) {
            finish(ControlPhase.DISCONNECTED)
        }
    }

    private val listener = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            synchronized(this@ControlSession) {
                if (webSocket === socket && current.phase == ControlPhase.CONNECTING && valid()) {
                    current = current.copy(phase = ControlPhase.WAITING)
                }
            }
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            val arrival = clock.elapsedRealtimeMs()
            synchronized(this@ControlSession) {
                val binding = profile ?: return
                if (webSocket !== socket || current.phase == ControlPhase.CONNECTING || !valid()) return
                val frame = R8sWire.statusFrame(text)
                if (frame != null && !R8sWire.selected(frame, binding.thing)) {
                    tick()
                    return
                }
                val report = frame?.let { R8sWire.report(it, binding.thing, binding.subType) }
                val now = clock.elapsedRealtimeMs()
                if (!valid(now)) return
                if (report == null || arrival !in 0..now) {
                    return block(BlockReason.UNVERIFIED)
                }
                if (report.firmware != binding.firmware) return block(BlockReason.FIRMWARE_MISMATCH)
                if (now - arrival >= binding.reportMaxAgeMs) return block(BlockReason.STALE)
                if (!report.healthy) return block(BlockReason.FAULT, arrival)
                // Multiple distinct status tokens share a display mode. Consent covers the exact report.
                val unchanged = workingStatus == report.workingStatus && current.battery == report.battery &&
                    received?.let { now - it < binding.reportMaxAgeMs } == true
                workingStatus = report.workingStatus
                received = arrival
                val choices = if (submitted != null) emptySet() else binding.allowed.filterTo(mutableSetOf()) {
                    when (it) {
                        R8sAction.START -> report.battery >= binding.minStartBattery &&
                            (report.mode == R8sMode.STANDBY || report.mode == R8sMode.CHARGING)
                        R8sAction.DOCK -> report.mode == R8sMode.STANDBY || report.mode == R8sMode.CLEANING
                        R8sAction.STANDBY -> report.mode == R8sMode.CLEANING || report.mode == R8sMode.RETURNING
                    }
                }
                current = current.copy(
                    phase = ControlPhase.READY, blockReason = BlockReason.UNVERIFIED,
                    mode = report.mode, battery = report.battery,
                    firmware = report.firmware, available = choices, review = current.review?.takeIf { unchanged }
                )
            }
        }

        override fun onMessage(webSocket: WebSocket, bytes: ByteString) = lost(webSocket)
        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) = lost(webSocket)
        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = lost(webSocket)
        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = lost(webSocket)

        private fun lost(webSocket: WebSocket) {
            synchronized(this@ControlSession) {
                if (webSocket === socket) finish(ControlPhase.DISCONNECTED)
            }
        }
    }

    @Synchronized
    fun review(action: R8sAction) {
        tick()
        if (current.review == null && action in current.available) {
            current = current.copy(review = CommandReview(action))
        }
    }

    @Synchronized
    fun cancelReview() {
        current = current.copy(review = null)
    }

    @Synchronized
    fun confirm(review: CommandReview) {
        val binding = profile ?: return
        val target = socket ?: return
        tick()
        if (current.review !== review || review.action !in current.available || submitted != null) return
        val payload = R8sWire.command(binding.thing, binding.subType, review.action)
        submitted = clock.elapsedRealtimeMs()
        current = current.copy(review = null, available = emptySet(), lastAction = review.action,
            outcome = ControlOutcome.PENDING)
        tick()
        if (ended || current.phase != ControlPhase.READY || current.outcome != ControlOutcome.PENDING) {
            if (!ended) current = current.copy(outcome = ControlOutcome.REJECTED)
            return
        }
        val receipt = try {
            if (target.send(payload)) ControlOutcome.QUEUED else ControlOutcome.REJECTED
        } catch (_: Exception) {
            ControlOutcome.UNKNOWN
        }
        if (!ended && current.outcome == ControlOutcome.PENDING) current = current.copy(outcome = receipt)
    }

    private fun block(reason: BlockReason, reportArrival: Long? = null) {
        received = reportArrival
        workingStatus = null
        current = current.copy(phase = ControlPhase.BLOCKED, blockReason = reason,
            firmware = null, battery = null, mode = null, available = emptySet(), review = null)
    }

    @Synchronized
    fun tick() {
        val binding = profile ?: return
        val now = clock.elapsedRealtimeMs()
        if (current.phase == ControlPhase.SIGN_IN || !valid(now)) return
        if (received?.let { now - it >= binding.reportMaxAgeMs } == true) {
            block(BlockReason.STALE)
        }
        if (submitted?.let { now - it >= binding.outcomeTimeoutMs } == true && uncertain()) {
            current = current.copy(outcome = ControlOutcome.UNKNOWN)
        }
    }

    // Only called under this session's monitor, including after each suspending operation.
    private fun valid(now: Long = clock.elapsedRealtimeMs()): Boolean {
        if (ended) return false
        val binding = profile ?: return true
        val utc = utcMs()
        if (now < previousElapsed || now < started || now - started >= binding.sessionLimitMs ||
            utc <= 0 || utc < previousUtc || utc >= binding.validUntilUtcMs ||
            token?.let { TokenExpiryPolicy.evaluateInProcess(it, now) } == LifetimeEvaluation.EXPIRED_OR_INVALID) {
            finish(ControlPhase.EXPIRED)
            return false
        }
        previousElapsed = now
        previousUtc = utc
        return true
    }

    private fun uncertain() = current.outcome == ControlOutcome.QUEUED || current.outcome == ControlOutcome.PENDING

    private fun finish(phase: ControlPhase, origins: String? = null, signInDetail: SignInDetail? = null) {
        if (ended) return
        ended = true
        token = null
        val oldSocket = socket
        socket = null
        current = ControlState(phase = phase, profileAvailable = profile != null, origins = origins,
            signInDetail = signInDetail,
            lastAction = current.lastAction, outcome = if (uncertain()) ControlOutcome.UNKNOWN else current.outcome)
        try {
            oldSocket?.cancel()
        } finally {
            cloud.close()
        }
    }

    @Synchronized
    override fun close() = finish(ControlPhase.DISCONNECTED)
}
