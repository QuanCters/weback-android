package com.weback.robot.control

import com.weback.robot.core.AuthMonotonicClock
import com.weback.robot.domain.auth.LifetimeEvaluation
import com.weback.robot.domain.auth.TokenExpiryPolicy
import com.weback.robot.domain.device.DeviceCapabilityClassifier
import com.weback.robot.domain.model.AuthCredentials
import com.weback.robot.domain.model.AuthFailureReason
import com.weback.robot.domain.model.ConnectivityError
import com.weback.robot.domain.model.DeviceInventoryItem
import com.weback.robot.domain.model.SessionCredentials
import com.weback.robot.domain.pilot.PilotEndpointConfig
import com.weback.robot.protocol.auth.RegionEndpointRouter
import com.weback.robot.protocol.auth.RegionResolution
import com.weback.robot.protocol.inventory.InventoryFetchResult
import com.weback.robot.protocol.pilot.PilotAuthProbeOutcome
import com.weback.robot.protocol.pilot.PilotCapabilityRestrictedAuthGateway
import com.weback.robot.protocol.pilot.StrictJsonKeyUniquenessValidator
import com.weback.robot.security.AuthorizedPilotEndpointTrustPolicy
import com.weback.robot.security.PilotActiveCallRegistry
import com.weback.robot.security.PilotClientFactory
import com.weback.robot.security.SessionHttpCalls
import com.weback.robot.security.useSessionResponse
import java.io.IOException
import java.net.ProtocolException
import java.nio.charset.CharacterCodingException
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.BufferedSink

internal interface ControlCloud {
    suspend fun login(credentials: AuthCredentials): PilotAuthProbeOutcome
    suspend fun inventory(session: SessionCredentials): InventoryFetchResult
    fun open(session: SessionCredentials, listener: WebSocketListener): WebSocket
    fun close()
}

internal class OkHttpControlCloud(
    private val profile: ControlProfile?,
    private val clock: AuthMonotonicClock,
    private val clientFor: (AuthorizedPilotEndpointTrustPolicy) -> OkHttpClient = {
        PilotClientFactory.buildPilotOkHttpClient(it)
    },
    private val socketFactory: (OkHttpClient) -> WebSocket.Factory = { it },
    private val utcMs: () -> Long = System::currentTimeMillis
) : ControlCloud {
    private val router = RegionEndpointRouter()
    private val calls = PilotActiveCallRegistry()
    private val http = SessionHttpCalls(calls, 1L)
    private var client: OkHttpClient? = null
    private var owner: SessionCredentials? = null
    private var inventoryRequested = false
    private var selected = false
    private var closed = false
    private var started = 0L
    private var lastUtc = 0L

    override suspend fun login(credentials: AuthCredentials): PilotAuthProbeOutcome {
        val denied = PilotAuthProbeOutcome.Failed(AuthFailureReason.ConfigurationError, "Sign-in unavailable")
        val endpoint = router.resolve(credentials.regionCallingCode) as? RegionResolution.Resolved ?: return denied
        val policy = AuthorizedPilotEndpointTrustPolicy(
            PilotEndpointConfig(
                approvedAuthOrigin = endpoint.endpointUrl.removeSuffix("/prod/oauth"),
                pinnedApiOrigin = profile?.apiUrl, pinnedWssOrigin = profile?.wssUrl
            )
        )
        val transport = synchronized(this) {
            if (closed || client != null || profile != null &&
                (credentials.account != profile.account || credentials.regionCallingCode != profile.callingCode)) {
                return denied
            }
            started = clock.elapsedRealtimeMs()
            if (!withinWindow()) return denied
            clientFor(policy).newBuilder().apply {
                // Check the response before the shared login decoder can accept duplicate keys.
                interceptors().add(0) { chain ->
                    val request = chain.request()
                    val login = request.url.toString() == endpoint.endpointUrl && request.header("token") == null
                    synchronized(this@OkHttpControlCloud) {
                        if (closed || if (login) !withinWindow() else owner?.let { active(it) } != true) {
                            throw IOException("Session ended")
                        }
                    }
                    val response = try {
                        // OkHttp may follow a 503 with Retry-After: 0 even with connection retries off.
                        val body = request.body
                        chain.proceed(if (body == null) request else request.newBuilder()
                            .method(request.method, SingleUseBody(body)).build())
                    } catch (failure: SSLPeerUnverifiedException) {
                        if (!login) throw failure
                        // The shared sign-in gateway treats other I/O errors as network loss.
                        throw SSLHandshakeException("Unverified sign-in peer").apply { initCause(failure) }
                    }
                    if (login && response.isSuccessful) {
                        try {
                            validateIdentityEnvelope(response.strictBody())
                        } catch (ex: Exception) {
                            response.close()
                            throw ex
                        }
                    }
                    response
                }
            }.build().also { client = it }
        }
        val result = withContext(http + Dispatchers.IO) {
            PilotCapabilityRestrictedAuthGateway(router, policy, authClock = clock, baseClient = transport)
                .probeLogin(credentials)
        }
        return synchronized(this) {
            if (closed || !withinWindow()) return denied
            if (result is PilotAuthProbeOutcome.Authenticated) {
                val session = result.session
                if (profile == null || profile.apiUrl != session.apiUrl || profile.wssUrl != session.wssUrl) {
                    return PilotAuthProbeOutcome.Failed(AuthFailureReason.UntrustedEndpoint, "Endpoint mismatch")
                }
                owner = session
            }
            result
        }
    }

    private fun withinWindow(): Boolean {
        val binding = profile ?: return true
        val now = clock.elapsedRealtimeMs()
        val utc = utcMs()
        if (utc <= 0 || utc < lastUtc || utc >= binding.validUntilUtcMs) return false
        lastUtc = utc
        return now >= started && now - started < binding.sessionLimitMs
    }

    private fun active(session: SessionCredentials): Boolean =
        !closed && session === owner && withinWindow() &&
            TokenExpiryPolicy.evaluateInProcess(session, clock.elapsedRealtimeMs()) != LifetimeEvaluation.EXPIRED_OR_INVALID

    override suspend fun inventory(session: SessionCredentials): InventoryFetchResult {
        val denied = InventoryFetchResult.Failure(ConnectivityError.AuthorizationDenied)
        val transport = synchronized(this) {
            if (!active(session) || inventoryRequested) return denied
            inventoryRequested = true
            checkNotNull(client)
        }
        return withContext(http + Dispatchers.IO) {
            try {
                val request = authenticatedRequest(session.apiUrl, session)
                    .post("""{"opt":"user_thing_list_get"}""".toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .build()
                transport.newCall(request).useSessionResponse { response ->
                    if (!response.isSuccessful) return@useSessionResponse denied
                    val items = identityRows(response.strictBody())
                    synchronized(this@OkHttpControlCloud) {
                        if (!active(session)) return@useSessionResponse denied
                        val binding = checkNotNull(profile)
                        val target = items.singleOrNull { it.thingName == binding.thing }
                        selected = target?.isAdmin == true && target.subType == binding.subType &&
                            target.canObservePilotTelemetry && R8sWire.matchesModel(target.thingName, target.subType)
                        InventoryFetchResult.Success(items, clock.elapsedRealtimeMs())
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: IOException) {
                InventoryFetchResult.Failure(ConnectivityError.NetworkUnavailable)
            } catch (_: Exception) {
                InventoryFetchResult.Failure(ConnectivityError.MalformedPayload)
            }
        }
    }

    @Synchronized
    override fun open(session: SessionCredentials, listener: WebSocketListener): WebSocket {
        check(active(session) && selected)
        selected = false
        val request = authenticatedRequest(session.wssUrl, session).build()
        val upgrade = checkNotNull(client).newBuilder().cookieJar(SingleUpgrade()).build()
        return socketFactory(upgrade).newWebSocket(request, listener)
    }

    private fun authenticatedRequest(url: String, session: SessionCredentials) =
        Request.Builder().url(url).header("token", session.jwtToken).header("region", session.regionName)

    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        owner = null
        client = null
        calls.revokeAndCancelAll(1L)
    }

    private fun Response.strictBody(): String {
        val bytes = peekBody(1_048_577L).bytes()
        require(bytes.size <= 1_048_576)
        val text = try {
            bytes.decodeToString(throwOnInvalidSequence = true)
        } catch (_: CharacterCodingException) {
            throw IllegalArgumentException("Invalid UTF-8 response")
        }
        require(StrictJsonKeyUniquenessValidator.hasUniqueObjectKeys(text, countEmptyContainers = true))
        return text
    }

    // Do not let the shared serializer coerce quoted numbers into a successful login.
    private fun validateIdentityEnvelope(raw: String) {
        val root = Json.parseToJsonElement(raw).jsonObject
        val code = root["code"] ?: return // The gateway also handles challenge-only replies.
        require(code is JsonPrimitive && !code.isString && code.content.toIntOrNull() != null)
        if (code != JsonPrimitive(1)) return
        val data = root["data"] as? JsonObject ?: return
        val ttl = data["expired_time"] ?: return
        require(ttl is JsonPrimitive && !ttl.isString && ttl.content.toLongOrNull() != null)
    }

    // Only inventory identity is authoritative here. Firmware and status must arrive on this socket.
    private fun identityRows(raw: String): List<DeviceInventoryItem> {
        val envelope = Json.parseToJsonElement(raw).jsonObject
        require(envelope["code"] == JsonPrimitive(1))
        val rows = envelope.getValue("data").jsonObject.getValue("thing_list") as JsonArray
        return rows.map { item ->
            val row = item.jsonObject
            val name = requireNotNull(row.string("thing_name"))
            val type = requireNotNull(row.string("sub_type"))
            val admin = when (row["is_admin"]) {
                null -> null
                JsonPrimitive(true) -> true
                JsonPrimitive(false) -> false
                else -> throw IllegalArgumentException("Ambiguous role")
            }
            DeviceInventoryItem(
                thingName = name, subType = type, nickname = row.string("thing_nickname").orEmpty(),
                isAdmin = admin, capability = DeviceCapabilityClassifier.classify(type)
            )
        }
    }

    private fun JsonObject.string(key: String) = (this[key] as? JsonPrimitive)
        ?.takeIf { it.isString && it.content.isNotBlank() && it.content == it.content.trim() }?.content
}

private class SingleUseBody(private val body: RequestBody) : RequestBody() {
    override fun isOneShot() = true
    override fun contentType() = body.contentType()
    override fun contentLength() = body.contentLength()
    override fun writeTo(sink: BufferedSink) = body.writeTo(sink)
}

// A WebSocket upgrade has no body and OkHttp 4.12 skips network interceptors for it.
// Its bridge calls loadForRequest before each exchange, including a 503 follow-up.
// Keep this guard private to one upgrade. Never store or attach cookies.
private class SingleUpgrade : CookieJar by CookieJar.NO_COOKIES {
    private val attempted = AtomicBoolean()

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        if (!attempted.compareAndSet(false, true)) throw ProtocolException("Repeated WebSocket upgrade")
        return emptyList()
    }
}
