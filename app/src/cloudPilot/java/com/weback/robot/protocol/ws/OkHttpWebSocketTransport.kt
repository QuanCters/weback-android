package com.weback.robot.protocol.ws

import com.weback.robot.core.AndroidAuthMonotonicClock
import com.weback.robot.core.AuthMonotonicClock
import com.weback.robot.core.DefaultDispatcherProvider
import com.weback.robot.core.DispatcherProvider
import com.weback.robot.domain.auth.LifetimeEvaluation
import com.weback.robot.domain.auth.TokenExpiryPolicy
import com.weback.robot.domain.model.AuthFailureReason
import com.weback.robot.domain.model.ConnectionState
import com.weback.robot.domain.model.ConnectivityError
import com.weback.robot.domain.model.DeviceInventoryItem
import com.weback.robot.domain.pilot.PilotFieldObservation
import com.weback.robot.domain.pilot.ReceivedPilotField
import com.weback.robot.domain.pilot.PilotTelemetrySource
import com.weback.robot.domain.model.RobotState
import com.weback.robot.domain.model.SessionCredentials
import com.weback.robot.domain.pilot.PilotAdmissionTicket
import com.weback.robot.protocol.inventory.OkHttpDeviceInventoryGateway
import com.weback.robot.protocol.pilot.StrictJsonKeyUniquenessValidator
import com.weback.robot.security.DiagnosticEvent
import com.weback.robot.security.DiagnosticLogger
import com.weback.robot.security.EndpointTrustDecision
import com.weback.robot.security.EndpointTrustPolicy
import com.weback.robot.security.NoOpDiagnosticLogger
import com.weback.robot.security.OkHttpSecurityGuard
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okio.utf8Size
import okhttp3.WebSocketListener

/**
 * Clean-room OkHttp WebSocket adapter (`REG-09`, `IC-303`, `SEC-304`).
 * - Enforces explicit [EndpointTrustPolicy] + pre-connect & in-connection session expiry checks.
 * - Attaches ONLY `"token"` and `"region"` HTTP upgrade headers (zero query tokens, disabled redirects).
 * - Fences every listener callback and reconnect timer with `(sessionEpoch, connectionGeneration)`.
 * - Enforces active selected `thing_name` AND `MvpSupportedShadowWs` capability before applying telemetry.
 */
class OkHttpWebSocketTransport(
    private val trustPolicy: EndpointTrustPolicy,
    private val authClock: AuthMonotonicClock = AndroidAuthMonotonicClock,
    private val dispatchers: DispatcherProvider = DefaultDispatcherProvider(),
    private val connectionConfig: ConnectionConfig = ConnectionConfig(),
    private val logger: DiagnosticLogger = NoOpDiagnosticLogger,
    private val client: OkHttpClient = OkHttpSecurityGuard.buildHardenedClient(trustPolicy),
    private val onSessionInvalidated: (Long, AuthFailureReason) -> Unit = { _, _ -> },
    private val resetReconnectAttemptOnOpen: Boolean = true
) : RealtimeSessionTransport {

    private val json = Json { ignoreUnknownKeys = true }
    private val commitLock = Any()
    private val scope = CoroutineScope(SupervisorJob() + dispatchers.io)

    private val _connectionState = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected())
    override val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val _robotState = MutableStateFlow(RobotState())
    override val robotState: StateFlow<RobotState> = _robotState.asStateFlow()

    private val _pilotObservation = MutableStateFlow<PilotFieldObservation?>(null)
    internal val pilotObservation = _pilotObservation.asStateFlow()

    private var activeEpoch: Long = 0L
    private var activeGeneration: Long = 0L
    // The reconnect timer and session expiry still own the generation after its socket terminates.
    private var terminalSocketGeneration: Long? = null
    private var selectionGeneration: Long = 0L
    private var connectionSelectionGeneration: Long? = null
    private var isClosed: Boolean = false
    private var activeSession: SessionCredentials? = null
    private var activeSelectedDevice: DeviceInventoryItem? = null
    private var activeSocket: WebSocket? = null
    private var lastActivityElapsedMs: Long = 0L
    private var reconnectAttempt: Int = 0
    private var reconnectJob: Job? = null
    private var expiryWatchJob: Job? = null
    @Volatile
    private var pilotAdmissionPolicy: ((url: String, isReconnect: Boolean) -> PilotAdmissionTicket?)? = null
    @Volatile
    private var pilotMaxReconnectsProvider: (() -> Int?)? = null

    fun attachPilotAdmissionPolicy(
        maxReconnectsProvider: (() -> Int?)? = null,
        policy: ((url: String, isReconnect: Boolean) -> PilotAdmissionTicket?)?
    ) {
        pilotMaxReconnectsProvider = maxReconnectsProvider
        pilotAdmissionPolicy = policy
    }

    @Serializable
    private data class WsTelemetryFrame(
        @SerialName("notify_info") val notifyInfo: String? = null,
        @SerialName("thing_name") val thingName: String? = null,
        @SerialName("working_status") val workingStatus: JsonElement? = null,
        @SerialName("battery_level") val batteryLevel: JsonElement? = null,
        @SerialName("error_info") val errorInfo: JsonElement? = null
    )

    private fun JsonElement?.reportedInt(): Int? =
        (this as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull

    override fun currentGeneration(): Long = synchronized(commitLock) { activeGeneration }

    override fun selectDevice(item: DeviceInventoryItem?, epoch: Long) {
        val socketToCancel = synchronized(commitLock) {
            if (isClosed) return
            if (activeEpoch != 0L && epoch < activeEpoch) return
            var retiredSocket: WebSocket? = null
            if (activeEpoch == 0L || epoch > activeEpoch) {
                activeEpoch = epoch
                // Selection cannot transfer the previous session's connection into this epoch.
                advanceGenerationLocked()
                cancelJobsLocked()
                activeSession = null
                retiredSocket = activeSocket
                activeSocket = null
                connectionSelectionGeneration = null
                _connectionState.value = ConnectionState.Disconnected()
            }
            _pilotObservation.value = null
            selectionGeneration++
            activeSelectedDevice = item
            if (connectionSelectionGeneration == null && item != null) {
                connectionSelectionGeneration = selectionGeneration
            }
            _robotState.value = item?.initialState ?: RobotState()
            retiredSocket
        }
        socketToCancel?.cancel()
    }

    override fun connect(session: SessionCredentials, epoch: Long) {
        val nowMs = authClock.elapsedRealtimeMs()
        if (TokenExpiryPolicy.evaluateInProcess(session, nowMs) == LifetimeEvaluation.EXPIRED_OR_INVALID) {
            synchronized(commitLock) {
                if (!enterConnectionEpochLocked(epoch)) return
                advanceGenerationLocked()
                cancelJobsLocked()
                activeSocket?.cancel()
                activeSocket = null
                _connectionState.value = ConnectionState.Disconnected(ConnectivityError.TokenExpired)
            }
            onSessionInvalidated(epoch, AuthFailureReason.TokenExpiredOrRevoked)
            return
        }

        if (trustPolicy.authorize(session.wssUrl) !is EndpointTrustDecision.Trusted) {
            synchronized(commitLock) {
                if (!enterConnectionEpochLocked(epoch)) return
                advanceGenerationLocked()
                cancelJobsLocked()
                activeSocket?.cancel()
                activeSocket = null
                _connectionState.value = ConnectionState.Disconnected(ConnectivityError.UntrustedEndpoint)
            }
            return
        }

        val (gen, oldSocket) = synchronized(commitLock) {
            if (!enterConnectionEpochLocked(epoch)) return
            cancelJobsLocked()
            val prev = activeSocket
            activeSocket = null
            val newGen = advanceGenerationLocked()
            activeSession = session
            reconnectAttempt = 0
            lastActivityElapsedMs = nowMs
            _connectionState.value = ConnectionState.Connecting(epoch, newGen)
            newGen to prev
        }
        oldSocket?.close(NORMAL_CLOSE_CODE, "Superseded connection")
        val initialTicket = pilotAdmissionPolicy?.let { policy ->
            val admitted = policy(session.wssUrl, false)
            if (admitted == null) {
                synchronized(commitLock) {
                    if (!isClosed && epoch == activeEpoch && gen == activeGeneration) {
                        activeSession = null
                        advanceGenerationLocked()
                        _connectionState.value = ConnectionState.Disconnected(ConnectivityError.AuthorizationDenied)
                    }
                }
                return
            }
            admitted
        }
        openWebSocketInternal(session, epoch, gen, initialTicket)
        scheduleSessionExpiryWatch(session, epoch, gen)
    }

    override fun sendOutbound(payload: String, epoch: Long): Boolean {
        val nowMs = authClock.elapsedRealtimeMs()
        val snap = synchronized(commitLock) {
            if (isClosed || epoch != activeEpoch || activeSocket == null ||
                _connectionState.value !is ConnectionState.Connected
            ) {
                return false
            }
            val currentSession = activeSession ?: return false
            val isExpired = TokenExpiryPolicy.evaluateInProcess(currentSession, nowMs) == LifetimeEvaluation.EXPIRED_OR_INVALID
            val elapsedSinceTraffic = if (nowMs >= lastActivityElapsedMs) {
                nowMs - lastActivityElapsedMs
            } else {
                Long.MAX_VALUE
            }
            val isStalled = elapsedSinceTraffic > connectionConfig.sendStallTimeoutMs
            if (isStalled && !isExpired) {
                val stalledSocket = activeSocket
                activeSocket = null
                val nextGen = advanceGenerationLocked()
                SendSnapshot(stalledSocket, currentSession, nextGen, isExpired = false, isStalled = true)
            } else {
                SendSnapshot(activeSocket, currentSession, activeGeneration, isExpired = isExpired, isStalled = false)
            }
        }

        if (snap.isExpired) {
            handleExpiryInvalidation(epoch, snap.generation)
            return false
        }
        if (snap.isStalled) {
            logger.log(
                DiagnosticEvent(
                    category = "WS_SEND_STALL",
                    sessionEpoch = epoch,
                    connectionGeneration = snap.generation,
                    errorCategory = "SEND_STALL_TIMEOUT"
                )
            )
            snap.socket?.cancel()
            scheduleReconnectIfCurrent(snap.session, epoch, snap.generation, ConnectivityError.TransportTimeout)
            return false
        }
        return snap.socket?.send(payload) ?: false
    }

    /**
     * Deterministically checks active session expiry while a socket is connected (`IC-303`).
     */
    fun enforceSessionExpiryIfNeeded(epoch: Long) {
        val nowMs = authClock.elapsedRealtimeMs()
        val (isExpired, gen) = synchronized(commitLock) {
            if (isClosed || epoch != activeEpoch) return
            val s = activeSession ?: return
            val expired = TokenExpiryPolicy.evaluateInProcess(s, nowMs) == LifetimeEvaluation.EXPIRED_OR_INVALID
            expired to activeGeneration
        }
        if (isExpired) {
            handleExpiryInvalidation(epoch, gen)
        }
    }

    override fun invalidateForEpoch(expectedEpoch: Long, reason: ConnectivityError) {
        val socketToClose = synchronized(commitLock) {
            if (isClosed || expectedEpoch != activeEpoch) return
            activeEpoch++
            advanceGenerationLocked()
            activeSession = null
            activeSelectedDevice = null
            _robotState.value = RobotState()
            cancelJobsLocked()
            val s = activeSocket
            activeSocket = null
            _connectionState.value = ConnectionState.Disconnected(reason)
            s
        }
        socketToClose?.close(NORMAL_CLOSE_CODE, "Session invalidated")
    }

    /**
     * Unconditionally revokes and tears down any active or pending WebSocket connection
     * without requiring an exact epoch match (`SEC-404` Emergency Disconnect race guard).
     */
    fun forceInvalidate(reason: ConnectivityError, expectedEpoch: Long? = null) {
        val (socketToClose, wasConnecting) = synchronized(commitLock) {
            if (isClosed) return
            if (expectedEpoch != null && expectedEpoch != activeEpoch) return
            val connecting = _connectionState.value is ConnectionState.Connecting
            activeEpoch++
            advanceGenerationLocked()
            activeSession = null
            activeSelectedDevice = null
            _robotState.value = RobotState()
            cancelJobsLocked()
            val s = activeSocket
            activeSocket = null
            _connectionState.value = ConnectionState.Disconnected(reason)
            s to connecting
        }
        if (wasConnecting) {
            socketToClose?.cancel()
        } else {
            socketToClose?.close(NORMAL_CLOSE_CODE, "Emergency disconnect")
        }
    }

    override fun close() {
        val socketToClose = synchronized(commitLock) {
            if (isClosed) return
            isClosed = true
            activeEpoch++
            advanceGenerationLocked()
            activeSession = null
            activeSelectedDevice = null
            cancelJobsLocked()
            val s = activeSocket
            activeSocket = null
            _connectionState.value = ConnectionState.Closed
            s
        }
        socketToClose?.close(NORMAL_CLOSE_CODE, "Client closed")
        scope.cancel()
    }

    /**
     * Deterministic entrypoint enabling generation/device ownership tests (`TEST-CONN-308`, `TEST-CONN-309`)
     * to inject parsed frames without real clock sleeps.
     */
    internal fun onInboundFrameForTest(frameEpoch: Long, frameGeneration: Long, rawText: String) {
        handleInboundMessage(frameEpoch, frameGeneration, rawText)
    }

    private fun ownsSocketCallbacksLocked(epoch: Long, generation: Long): Boolean =
        !isClosed && epoch == activeEpoch && generation == activeGeneration && generation != terminalSocketGeneration

    private fun openWebSocketInternal(
        session: SessionCredentials,
        epoch: Long,
        generation: Long,
        admissionTicket: PilotAdmissionTicket? = null
    ) {
        synchronized(commitLock) {
            if (!ownsSocketCallbacksLocked(epoch, generation)) return
        }
        val requestBuilder = Request.Builder()
            .url(session.wssUrl)
            .addHeader("token", session.jwtToken)
            .addHeader("region", session.regionName)
        if (admissionTicket != null) {
            requestBuilder.tag(PilotAdmissionTicket::class.java, admissionTicket)
        }
        val request = requestBuilder.build()

        val ws = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                val nowMs = authClock.elapsedRealtimeMs()
                val outcome = synchronized(commitLock) {
                    if (!ownsSocketCallbacksLocked(epoch, generation)) {
                        0 // stale generation/epoch
                    } else {
                        val s = activeSession
                        if (s == null || TokenExpiryPolicy.evaluateInProcess(s, nowMs) == LifetimeEvaluation.EXPIRED_OR_INVALID) {
                            1 // expired before open settled
                        } else {
                            lastActivityElapsedMs = nowMs
                            if (resetReconnectAttemptOnOpen) {
                                reconnectAttempt = 0
                            }
                            activeSocket = webSocket
                            _connectionState.value = ConnectionState.Connected(epoch, generation)
                            2
                        }
                    }
                }
                if (outcome == 0) {
                    webSocket.close(NORMAL_CLOSE_CODE, "Superseded generation")
                    return
                }
                if (outcome == 1) {
                    webSocket.close(NORMAL_CLOSE_CODE, "Session expired")
                    handleExpiryInvalidation(epoch, generation)
                    return
                }
                logger.log(
                    DiagnosticEvent(
                        category = "WS_OPEN",
                        httpStatus = response.code,
                        sessionEpoch = epoch,
                        connectionGeneration = generation
                    )
                )
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val bindingAtReceipt = synchronized(commitLock) {
                    if (!ownsSocketCallbacksLocked(epoch, generation)) return
                    connectionSelectionGeneration
                }
                handleInboundMessage(epoch, generation, text, bindingAtReceipt)
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                logger.log(
                    DiagnosticEvent(
                        category = "WS_CLOSING",
                        httpStatus = code,
                        sessionEpoch = epoch,
                        connectionGeneration = generation
                    )
                )
                // OkHttp reports an empty peer close as 1005, a reserved code that cannot be sent.
                val replyCode = if (code == NO_STATUS_RECEIVED) NORMAL_CLOSE_CODE else code
                webSocket.close(replyCode, reason)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                logger.log(
                    DiagnosticEvent(
                        category = "WS_CLOSED",
                        httpStatus = code,
                        sessionEpoch = epoch,
                        connectionGeneration = generation
                    )
                )
                synchronized(commitLock) {
                    if (!ownsSocketCallbacksLocked(epoch, generation)) return
                    terminalSocketGeneration = generation
                    activeSocket = null
                    _connectionState.value = ConnectionState.Disconnected()
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val httpCode = response?.code
                val isAuthRejection = httpCode == 401 || httpCode == 403 || (httpCode != null && httpCode in 300..399)
                val err: ConnectivityError = when {
                    httpCode == 401 -> ConnectivityError.TokenExpired
                    httpCode == 403 -> ConnectivityError.AuthorizationDenied
                    httpCode != null && httpCode in 300..399 -> ConnectivityError.RedirectRejected
                    httpCode != null -> ConnectivityError.HandshakeRejected(httpCode)
                    else -> ConnectivityError.NetworkUnavailable
                }

                val stillActive = synchronized(commitLock) {
                    if (!ownsSocketCallbacksLocked(epoch, generation)) {
                        false
                    } else {
                        terminalSocketGeneration = generation
                        activeSocket = null
                        true
                    }
                }
                if (!stillActive) return

                logger.log(
                    DiagnosticEvent(
                        category = "WS_FAILURE",
                        httpStatus = httpCode,
                        sessionEpoch = epoch,
                        connectionGeneration = generation,
                        errorCategory = err.safeCategory
                    )
                )

                if (isAuthRejection) {
                    synchronized(commitLock) {
                        if (isClosed || epoch != activeEpoch || generation != activeGeneration) return
                        cancelJobsLocked()
                        advanceGenerationLocked()
                        _connectionState.value = ConnectionState.Disconnected(err)
                    }
                    onSessionInvalidated(epoch, connectivityErrorToAuthFailure(err))
                } else {
                    scheduleReconnectIfCurrent(session, epoch, generation, err)
                }
            }
        })

        val stale = synchronized(commitLock) {
            if (!ownsSocketCallbacksLocked(epoch, generation)) {
                true
            } else {
                activeSocket = ws
                false
            }
        }
        if (stale) {
            ws.cancel()
        }
    }

    private fun handleInboundMessage(
        frameEpoch: Long, frameGeneration: Long, rawText: String,
        receivedSelection: Long? = synchronized(commitLock) { selectionGeneration }
    ) {
        val nowMs = authClock.elapsedRealtimeMs()
        if (rawText.length > MAX_STATUS_BYTES || rawText.utf8Size() > MAX_STATUS_BYTES) return
        if (!StrictJsonKeyUniquenessValidator.hasUniqueObjectKeys(rawText)) return
        val parsed = runCatching { json.decodeFromString<WsTelemetryFrame>(rawText) }.getOrNull() ?: return
        if (parsed.notifyInfo != "thing_status_update") return

        var expiredNow = false
        synchronized(commitLock) {
            if (!ownsSocketCallbacksLocked(frameEpoch, frameGeneration)) return
            val s = activeSession
            if (s != null && TokenExpiryPolicy.evaluateInProcess(s, nowMs) == LifetimeEvaluation.EXPIRED_OR_INVALID) {
                expiredNow = true
            } else {
                lastActivityElapsedMs = nowMs
                if (receivedSelection != selectionGeneration) return
                val selected = activeSelectedDevice ?: return
                if (!selected.canObservePilotTelemetry) return
                val frameThing = parsed.thingName?.takeIf { it.isNotBlank() } ?: return
                if (frameThing != selected.thingName) return

                val prev = _robotState.value
                val status = (parsed.workingStatus as? JsonPrimitive)?.takeIf { it.isString }?.content
                val battery = parsed.batteryLevel.reportedInt()?.takeIf { it in 0..100 }
                val mode = OkHttpDeviceInventoryGateway.observedMode(status)
                val error = parsed.errorInfo.reportedInt()
                if (battery != null || mode != null || error != null) {
                    val last = _pilotObservation.value
                        ?: PilotFieldObservation(frameThing, frameEpoch, PilotTelemetrySource.WEBSOCKET)
                    _pilotObservation.value = last.copy(
                        battery = battery?.let { ReceivedPilotField(it, nowMs) } ?: last.battery,
                        mode = mode?.let { ReceivedPilotField(it, nowMs) } ?: last.mode,
                        error = error?.let { ReceivedPilotField(it, nowMs) } ?: last.error
                    )
                }
                _robotState.value = prev.copy(
                    name = selected.nickname,
                    batteryPercentage = battery ?: prev.batteryPercentage,
                    mode = mode ?: prev.mode,
                    errorCode = error ?: prev.errorCode
                )
            }
        }
        if (expiredNow) {
            handleExpiryInvalidation(frameEpoch, frameGeneration)
        }
    }

    private fun scheduleReconnectIfCurrent(
        session: SessionCredentials,
        epoch: Long,
        generation: Long,
        reason: ConnectivityError
    ) {
        val nextDelay: Long? = synchronized(commitLock) {
            if (isClosed || epoch != activeEpoch || generation != activeGeneration) return
            reconnectJob?.cancel()
            val nextAttempt = reconnectAttempt + 1
            val effectiveMaxReconnects = minOf(
                connectionConfig.maxReconnectAttempts,
                pilotMaxReconnectsProvider?.invoke() ?: connectionConfig.maxReconnectAttempts
            )
            if (nextAttempt > effectiveMaxReconnects) {
                _connectionState.value = ConnectionState.Disconnected(reason)
                return
            }
            reconnectAttempt = nextAttempt
            val delayMs = connectionConfig.reconnectDelayMs
            _connectionState.value = ConnectionState.Reconnecting(
                epoch = epoch,
                generation = generation,
                attempt = nextAttempt,
                retryDelayMs = delayMs,
                reason = reason
            )
            delayMs
        }
        if (nextDelay == null) return

        val job = scope.launch {
            delay(nextDelay)
            val newGen = synchronized(commitLock) {
                if (isClosed || epoch != activeEpoch || generation != activeGeneration) {
                    null
                } else {
                    val nowMs = authClock.elapsedRealtimeMs()
                    if (TokenExpiryPolicy.evaluateInProcess(session, nowMs) == LifetimeEvaluation.EXPIRED_OR_INVALID) {
                        -1L
                    } else {
                        val updatedGen = advanceGenerationLocked()
                        _connectionState.value = ConnectionState.Connecting(epoch, updatedGen)
                        updatedGen
                    }
                }
            } ?: return@launch

            if (newGen == -1L) {
                handleExpiryInvalidation(epoch, generation)
                return@launch
            }
            val reconnectTicket = pilotAdmissionPolicy?.let { policy ->
                val admitted = policy(session.wssUrl, true)
                if (admitted == null) {
                    synchronized(commitLock) {
                        if (!isClosed && epoch == activeEpoch && newGen == activeGeneration) {
                            cancelJobsLocked()
                            advanceGenerationLocked()
                            _connectionState.value = ConnectionState.Disconnected(reason)
                        }
                    }
                    return@launch
                }
                admitted
            }
            openWebSocketInternal(session, epoch, newGen, reconnectTicket)
            scheduleSessionExpiryWatch(session, epoch, newGen)
        }
        synchronized(commitLock) {
            if (!isClosed && epoch == activeEpoch && generation == activeGeneration) {
                reconnectJob = job
            } else {
                job.cancel()
            }
        }
    }

    private fun scheduleSessionExpiryWatch(session: SessionCredentials, epoch: Long, generation: Long) {
        val remainingMs = TokenExpiryPolicy.remainingLifetimeMs(session, authClock.elapsedRealtimeMs())
        val job = scope.launch {
            delay(remainingMs.coerceAtLeast(1L))
            val shouldInvalidate = synchronized(commitLock) {
                !isClosed && epoch == activeEpoch && generation == activeGeneration
            }
            if (shouldInvalidate) {
                handleExpiryInvalidation(epoch, generation)
            }
        }
        synchronized(commitLock) {
            if (!isClosed && epoch == activeEpoch && generation == activeGeneration) {
                expiryWatchJob?.cancel()
                expiryWatchJob = job
            } else {
                job.cancel()
            }
        }
    }

    private fun handleExpiryInvalidation(epoch: Long, expectedGen: Long) {
        val socketToClose = synchronized(commitLock) {
            if (isClosed || epoch != activeEpoch || expectedGen != activeGeneration) return
            cancelJobsLocked()
            advanceGenerationLocked()
            val s = activeSocket
            activeSocket = null
            activeSession = null
            _connectionState.value = ConnectionState.Disconnected(ConnectivityError.TokenExpired)
            s
        }
        socketToClose?.close(NORMAL_CLOSE_CODE, "Session expired")
        onSessionInvalidated(epoch, AuthFailureReason.TokenExpiredOrRevoked)
    }

    private fun enterConnectionEpochLocked(epoch: Long): Boolean {
        if (isClosed || epoch < activeEpoch) return false
        if (epoch != activeEpoch) {
            activeEpoch = epoch
            activeSelectedDevice = null
            selectionGeneration++
            _robotState.value = RobotState()
        }
        return true
    }

    private fun advanceGenerationLocked(): Long {
        // An unselected connection may receive its first selection once. Any reselection invalidates it.
        connectionSelectionGeneration = activeSelectedDevice?.let { selectionGeneration }
        _pilotObservation.value = null
        return ++activeGeneration
    }

    private fun cancelJobsLocked() {
        reconnectJob?.cancel()
        reconnectJob = null
        expiryWatchJob?.cancel()
        expiryWatchJob = null
    }

    private data class SendSnapshot(
        val socket: WebSocket?,
        val session: SessionCredentials,
        val generation: Long,
        val isExpired: Boolean,
        val isStalled: Boolean
    )

    companion object {
        // Same decode budget as a read-only inventory response. Applied before JSON parsing.
        private const val MAX_STATUS_BYTES = 2_097_152
        private const val NORMAL_CLOSE_CODE = 1000
        private const val NO_STATUS_RECEIVED = 1005
    }
}
