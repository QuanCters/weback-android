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
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.Proxy
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * Receive-only TCP HOSLAM stream source confined to the `local` build variant (`AC-506.2`, `AC-507.1`).
 *
 * Enforces canonical RFC1918 `.1..254`:9999 pre-connect validation, `Socket(Proxy.NO_PROXY)`,
 * post-connect peer verification, input-stream read only (never acquires `OutputStream`),
 * pre-connect socket registration so `CONNECTING` teardown unblocks in `<= 1_000 ms`,
 * and generation-isolated cancellation/close teardown.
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
        val socket = AtomicReference<Socket?>(null)
        val closedOrCancelled = AtomicBoolean(false)
    }

    private val generationCounter = AtomicLong(0L)
    private val activeSessions = ConcurrentHashMap<Long, TrackedSession>()

    init {
        require(connectTimeoutMs > 0) { "connectTimeoutMs must be positive, got $connectTimeoutMs" }
        require(readChunkSizeBytes > 0) { "readChunkSizeBytes must be positive, got $readChunkSizeBytes" }
    }

    override fun openStream(): Flow<LocalTelemetryEvent> = callbackFlow {
        val sessionGeneration = generationCounter.incrementAndGet()
        val session = TrackedSession()
        activeSessions[sessionGeneration] = session

        val readerJob = launch(ioDispatcher) {
            try {
                val validation = trustPolicy.validate(targetHost, targetPort)
                if (validation !is LocalLanTrustPolicy.ValidationResult.Accepted) {
                    send(LocalTelemetryEvent.StreamFailure(LocalStreamFailureCode.TRUST_REJECTED))
                    return@launch
                }

                val endpoint = validation.endpoint
                if (session.closedOrCancelled.get() || !isActive) {
                    return@launch
                }

                val openedSocket = if (socketOpener != null) {
                    val customSocket = socketOpener.invoke(endpoint, connectTimeoutMs)
                    if (!session.socket.compareAndSet(null, customSocket)) {
                        closeQuietly(customSocket)
                        return@launch
                    }
                    customSocket
                } else {
                    val rawSocket = unconnectedSocketFactory()
                    if (!session.socket.compareAndSet(null, rawSocket)) {
                        closeQuietly(rawSocket)
                        return@launch
                    }
                    if (session.closedOrCancelled.get() || !isActive) {
                        closeSessionSocket(sessionGeneration, markCancelled = true)
                        return@launch
                    }
                    try {
                        rawSocket.connect(endpoint.toSocketAddress(), connectTimeoutMs)
                    } catch (t: Throwable) {
                        closeQuietly(rawSocket)
                        throw t
                    }
                    rawSocket
                }

                if (session.closedOrCancelled.get() || !isActive) {
                    closeSessionSocket(sessionGeneration, markCancelled = true)
                    return@launch
                }

                if (!trustPolicy.verifyConnectedPeer(endpoint, openedSocket.remoteSocketAddress)) {
                    closeSessionSocket(sessionGeneration, markCancelled = true)
                    send(LocalTelemetryEvent.StreamFailure(LocalStreamFailureCode.TRUST_REJECTED))
                    return@launch
                }

                send(LocalTelemetryEvent.Connected(peerVerified = true))

                val input = openedSocket.getInputStream()
                val buffer = ByteArray(readChunkSizeBytes)
                while (isActive && !session.closedOrCancelled.get()) {
                    val bytesRead = input.read(buffer)
                    if (bytesRead == -1) {
                        if (!session.closedOrCancelled.get() && isActive) {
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
                if (!session.closedOrCancelled.get() && isActive) {
                    runCatching { send(LocalTelemetryEvent.StreamFailure(sanitizer.classifyFailure(t))) }
                }
            } finally {
                closeSessionSocket(sessionGeneration, markCancelled = true)
                close()
            }
        }

        awaitClose {
            closeSessionSocket(sessionGeneration, markCancelled = true)
            readerJob.cancel()
        }
    }

    override fun close() {
        val generations = activeSessions.keys().toList()
        generations.forEach { closeSessionSocket(it, markCancelled = true) }
    }

    private fun closeSessionSocket(sessionGeneration: Long, markCancelled: Boolean) {
        val session = activeSessions.remove(sessionGeneration) ?: return
        if (markCancelled) {
            session.closedOrCancelled.set(true)
        }
        closeQuietly(session.socket.getAndSet(null))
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

        override val sourceKind: LocalTelemetrySourceKind = LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY

        @Volatile
        private var currentHost: String = initialHost

        @Volatile
        private var activeSource: ReceiveOnlyTcpSource? = null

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
            val hostSnapshot = currentHost
            val delegate = ReceiveOnlyTcpSource(
                targetHost = hostSnapshot,
                targetPort = targetPort,
                trustPolicy = trustPolicy,
                sanitizer = sanitizer,
                ioDispatcher = ioDispatcher,
                connectTimeoutMs = connectTimeoutMs,
                readChunkSizeBytes = readChunkSizeBytes,
                socketOpener = socketOpener,
                unconnectedSocketFactory = unconnectedSocketFactory
            )
            activeSource?.close()
            activeSource = delegate
            return delegate.openStream().onCompletion {
                delegate.close()
                if (activeSource === delegate) {
                    activeSource = null
                }
            }
        }

        override fun close() {
            activeSource?.close()
            activeSource = null
        }
    }

    companion object {
        const val DEFAULT_READ_CHUNK_SIZE_BYTES: Int = 8_192
    }
}
