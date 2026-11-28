package com.weback.robot.protocol.local

import com.weback.robot.app.local.LocalLiveLanCapability
import com.weback.robot.security.LocalDiagnosticSanitizer
import com.weback.robot.security.LocalLanTrustPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.Proxy
import java.net.Socket

/**
 * Receive-only TCP HOSLAM stream source confined to the `local` build variant (`AC-506.2`, `AC-507.1`).
 *
 * Enforces canonical RFC1918 `.1..254`:9999 pre-connect validation, `Socket(Proxy.NO_PROXY)`,
 * post-connect peer verification, input-stream read only (never acquires `OutputStream`),
 * pre-connect socket registration so `CONNECTING` teardown unblocks in `<= 1_000 ms`,
 * and monitor-synchronized atomic generation/socket ownership teardown.
 */
class ReceiveOnlyTcpSource(
    private val targetHost: String = "",
    private val targetPort: Int = LocalLanTrustPolicy.DEFAULT_PORT,
    private val trustPolicy: LocalLanTrustPolicy = LocalLanTrustPolicy(targetPort),
    private val sanitizer: LocalDiagnosticSanitizer = LocalDiagnosticSanitizer(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val connectTimeoutMs: Int = LocalLanTrustPolicy.CONNECT_TIMEOUT_MS,
    private val readChunkSizeBytes: Int = DEFAULT_READ_CHUNK_SIZE_BYTES,
    private val socketOpener: ((LocalLanTrustPolicy.ValidatedEndpoint, Int) -> Socket)? = null,
    private val unconnectedSocketFactory: () -> Socket = { Socket(Proxy.NO_PROXY) }
) : LocalTelemetryStreamSource {

    override val sourceKind: LocalTelemetrySourceKind = LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY

    private class TrackedSession {
        private val lock = Any()
        private var closedOrCancelled: Boolean = false
        private var socket: Socket? = null

        fun isClosed(): Boolean = synchronized(lock) { closedOrCancelled }

        fun attachSocketIfOpen(candidate: Socket): Boolean = synchronized(lock) {
            if (closedOrCancelled || socket != null) {
                false
            } else {
                socket = candidate
                true
            }
        }

        fun detachSocket(candidate: Socket): Socket? = synchronized(lock) {
            if (socket === candidate) {
                socket = null
                candidate
            } else {
                null
            }
        }

        fun closeAndDetach(): Socket? = synchronized(lock) {
            closedOrCancelled = true
            val current = socket
            socket = null
            current
        }
    }

    private val sessionsLock = Any()
    private var generationCounter: Long = 0L
    private val activeSessions = LinkedHashMap<Long, TrackedSession>()

    init {
        require(connectTimeoutMs > 0) { "connectTimeoutMs must be positive, got $connectTimeoutMs" }
        require(readChunkSizeBytes > 0) { "readChunkSizeBytes must be positive, got $readChunkSizeBytes" }
    }

    override fun openStream(): Flow<LocalTelemetryEvent> = callbackFlow {
        val session = TrackedSession()
        val sessionGeneration = synchronized(sessionsLock) {
            val nextGen = ++generationCounter
            activeSessions[nextGen] = session
            nextGen
        }

        val readerJob = launch(ioDispatcher) {
            try {
                val validation = trustPolicy.validate(targetHost, targetPort)
                if (validation !is LocalLanTrustPolicy.ValidationResult.Accepted) {
                    send(LocalTelemetryEvent.StreamFailure(LocalStreamFailureCode.TRUST_REJECTED))
                    return@launch
                }

                val endpoint = validation.endpoint
                if (session.isClosed() || !isActive) {
                    return@launch
                }

                val openedSocket = if (socketOpener != null) {
                    val customSocket = socketOpener.invoke(endpoint, connectTimeoutMs)
                    if (!session.attachSocketIfOpen(customSocket)) {
                        closeQuietly(customSocket)
                        return@launch
                    }
                    customSocket
                } else {
                    val rawSocket = unconnectedSocketFactory()
                    if (!session.attachSocketIfOpen(rawSocket)) {
                        closeQuietly(rawSocket)
                        return@launch
                    }
                    if (session.isClosed() || !isActive) {
                        closeSession(sessionGeneration, session)
                        return@launch
                    }
                    try {
                        rawSocket.connect(endpoint.toSocketAddress(), connectTimeoutMs)
                    } catch (t: Throwable) {
                        closeQuietly(session.detachSocket(rawSocket))
                        throw t
                    }
                    rawSocket
                }

                if (session.isClosed() || !isActive) {
                    closeSession(sessionGeneration, session)
                    return@launch
                }

                if (!trustPolicy.verifyConnectedPeer(endpoint, openedSocket.remoteSocketAddress)) {
                    closeSession(sessionGeneration, session)
                    send(LocalTelemetryEvent.StreamFailure(LocalStreamFailureCode.TRUST_REJECTED))
                    return@launch
                }

                send(LocalTelemetryEvent.Connected(peerVerified = true))

                val input = openedSocket.getInputStream()
                val buffer = ByteArray(readChunkSizeBytes)
                while (isActive && !session.isClosed()) {
                    val bytesRead = input.read(buffer)
                    if (bytesRead == -1) {
                        if (!session.isClosed() && isActive) {
                            send(LocalTelemetryEvent.EndOfStream)
                        }
                        break
                    }
                    if (bytesRead > 0) {
                        send(LocalTelemetryEvent.BytesChunk(buffer.copyOf(bytesRead)))
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                if (!session.isClosed() && isActive) {
                    runCatching { send(LocalTelemetryEvent.StreamFailure(sanitizer.classifyFailure(t))) }
                }
            } finally {
                closeSession(sessionGeneration, session)
                close()
            }
        }

        awaitClose {
            closeSession(sessionGeneration, session)
            readerJob.cancel()
        }
    }

    override fun close() {
        val snapshot = synchronized(sessionsLock) {
            val sessions = activeSessions.values.toList()
            activeSessions.clear()
            sessions
        }
        snapshot.forEach { session ->
            closeQuietly(session.closeAndDetach())
        }
    }

    private fun closeSession(sessionGeneration: Long, session: TrackedSession) {
        synchronized(sessionsLock) {
            if (activeSessions[sessionGeneration] === session) {
                activeSessions.remove(sessionGeneration)
            }
        }
        closeQuietly(session.closeAndDetach())
    }

    private fun closeQuietly(socket: Socket?) {
        if (socket == null) return
        try {
            socket.close()
        } catch (_: Throwable) {
            // Ignore close errors during fail-closed socket teardown.
        }
    }

    /**
     * Mutable-target variant adapter injected solely from `src/local` into `OfflineAppContainer`
     * via `VariantAppContainerFactory` while exposing zero networking symbols to `src/main`.
     */
    class VariantStreamSource(
        initialHost: String = "",
        private val targetPort: Int = LocalLanTrustPolicy.DEFAULT_PORT,
        private val syntheticReplayFactory: (() -> LocalTelemetryStreamSource)? = null,
        private val trustPolicy: LocalLanTrustPolicy = LocalLanTrustPolicy(targetPort),
        private val sanitizer: LocalDiagnosticSanitizer = LocalDiagnosticSanitizer(),
        private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
        private val connectTimeoutMs: Int = LocalLanTrustPolicy.CONNECT_TIMEOUT_MS,
        private val readChunkSizeBytes: Int = DEFAULT_READ_CHUNK_SIZE_BYTES,
        private val socketOpener: ((LocalLanTrustPolicy.ValidatedEndpoint, Int) -> Socket)? = null,
        private val unconnectedSocketFactory: () -> Socket = { Socket(Proxy.NO_PROXY) }
    ) : LocalTelemetryStreamSource, LocalLiveLanCapability {

        private class ActiveStreamHandle(
            val delegate: ReceiveOnlyTcpSource
        ) {
            private val lock = Any()
            private var cancelled: Boolean = false

            fun isCancelled(): Boolean = synchronized(lock) { cancelled }

            fun cancelAndClose() {
                synchronized(lock) {
                    cancelled = true
                }
                delegate.close()
            }
        }

        override val sourceKind: LocalTelemetrySourceKind = LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY

        @Volatile
        private var currentHost: String = initialHost

        private val ownershipLock = Any()
        private var activeHandle: ActiveStreamHandle? = null

        override fun setTargetHost(host: String) {
            currentHost = host
        }

        override fun validateTargetHost(host: String): String? =
            when (val res = trustPolicy.validate(host, targetPort)) {
                is LocalLanTrustPolicy.ValidationResult.Accepted -> null
                is LocalLanTrustPolicy.ValidationResult.Rejected -> res.reason.name
            }

        override fun currentTargetPort(): Int = targetPort

        override fun createSyntheticFallbackReplaySource(): LocalTelemetryStreamSource =
            syntheticReplayFactory?.invoke() ?: SyntheticReplayTelemetrySource(
                fixtureBytesProvider = { byteArrayOf() },
                expectedSha256Hex = null,
                ioDispatcher = ioDispatcher
            )

        override fun openStream(): Flow<LocalTelemetryEvent> {
            val previous: ActiveStreamHandle?
            val handle: ActiveStreamHandle
            synchronized(ownershipLock) {
                previous = activeHandle
                val delegate = ReceiveOnlyTcpSource(
                    targetHost = currentHost,
                    targetPort = targetPort,
                    trustPolicy = trustPolicy,
                    sanitizer = sanitizer,
                    ioDispatcher = ioDispatcher,
                    connectTimeoutMs = connectTimeoutMs,
                    readChunkSizeBytes = readChunkSizeBytes,
                    socketOpener = socketOpener,
                    unconnectedSocketFactory = unconnectedSocketFactory
                )
                handle = ActiveStreamHandle(delegate)
                activeHandle = handle
            }
            previous?.cancelAndClose()
            return flow {
                if (handle.isCancelled()) {
                    handle.delegate.close()
                    return@flow
                }
                handle.delegate.openStream().collect { event ->
                    if (!handle.isCancelled()) {
                        emit(event)
                    }
                }
            }.onCompletion {
                handle.cancelAndClose()
                synchronized(ownershipLock) {
                    if (activeHandle === handle) {
                        activeHandle = null
                    }
                }
            }
        }

        override fun close() {
            val toClose = synchronized(ownershipLock) {
                val existing = activeHandle
                activeHandle = null
                existing
            }
            toClose?.cancelAndClose()
        }
    }

    companion object {
        const val DEFAULT_READ_CHUNK_SIZE_BYTES: Int = 8_192
    }
}
