package com.weback.robot.protocol.pilot

import com.weback.robot.core.AndroidAuthMonotonicClock
import com.weback.robot.core.AuthMonotonicClock
import com.weback.robot.core.DefaultDispatcherProvider
import com.weback.robot.core.DispatcherProvider
import com.weback.robot.domain.model.AuthCredentials
import com.weback.robot.domain.model.AuthFailureReason
import com.weback.robot.domain.model.AuthResult
import com.weback.robot.domain.model.ConnectionState
import com.weback.robot.domain.model.ConnectivityError
import com.weback.robot.domain.model.DeviceInventoryItem
import com.weback.robot.domain.model.RobotState
import com.weback.robot.domain.model.SessionCredentials
import com.weback.robot.domain.pilot.AdmissionResult
import com.weback.robot.domain.pilot.GateCheckResult
import com.weback.robot.domain.pilot.ObservedOriginSummary
import com.weback.robot.domain.pilot.PilotAccountScope
import com.weback.robot.domain.pilot.PilotAdmissionTicket
import com.weback.robot.domain.pilot.PilotAuthorizationGate
import com.weback.robot.domain.pilot.PilotOperation
import com.weback.robot.protocol.auth.AuthEnvelopeConfig
import com.weback.robot.protocol.auth.AuthGateway
import com.weback.robot.protocol.auth.RegionEndpointRouter
import com.weback.robot.protocol.auth.RegionResolution
import com.weback.robot.protocol.inventory.DeviceInventoryGateway
import com.weback.robot.protocol.inventory.InventoryFetchResult
import com.weback.robot.protocol.inventory.OkHttpDeviceInventoryGateway
import com.weback.robot.protocol.ws.OfflineFixtureRealtimeTransport
import com.weback.robot.protocol.ws.OkHttpWebSocketTransport
import com.weback.robot.protocol.ws.RealtimeSessionTransport
import com.weback.robot.security.AuthorizedPilotEndpointTrustPolicy
import com.weback.robot.security.DiagnosticEvent
import com.weback.robot.security.DiagnosticLogger
import com.weback.robot.security.DynamicOriginEvaluation
import com.weback.robot.security.EndpointTrustDecision
import com.weback.robot.security.EndpointTrustPolicy
import com.weback.robot.security.NoOpDiagnosticLogger
import com.weback.robot.security.OkHttpSecurityGuard
import com.weback.robot.security.PasswordDigestStrategy
import com.weback.robot.security.Utf8TlsDefault
import java.util.concurrent.TimeUnit
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.Proxy
import java.net.SocketTimeoutException
import java.util.Arrays
import javax.net.ssl.SSLHandshakeException

/**
 * Coroutine context element carrying a pre-admitted [PilotAdmissionTicket] from
 * [com.weback.robot.app.pilot.PilotSessionController] through `SessionCoordinator` /
 * `DeviceInventoryRepository` into the transport layer without double-consuming request budgets (`FIX-401`).
 */
class PilotAdmissionContextElement(
    val ticket: PilotAdmissionTicket
) : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<PilotAdmissionContextElement>
}

/**
 * Capability-restricted read-only telemetry interface exposed to [PilotSessionController]
 * and UI layers. Structurally omits any outbound application-message sending methods (`SEC-402`).
 */
interface PilotReadOnlyTelemetryTransport : AutoCloseable {
    val connectionState: StateFlow<ConnectionState>
    val robotState: StateFlow<RobotState>

    fun connect(session: SessionCredentials, epoch: Long)
    fun selectDevice(item: DeviceInventoryItem?, epoch: Long)
    fun invalidateForEpoch(expectedEpoch: Long, reason: ConnectivityError)
    fun forceDisconnect(reason: ConnectivityError, expectedEpoch: Long? = null)
    fun currentGeneration(): Long
    override fun close()
}

data class LoginEnvelopeIdentity(
    val account: String,
    val callingCode: String
)

/**
 * Structural HTTP operation allowlist validator (`SEC-402`, `B-FIX-01`).
 * Permits ONLY `"login"` and `"user_thing_list_get"` request envelopes; rejects `"send_to_device"`,
 * unknown operations, extra command fields, duplicate JSON keys, wrong field types, and malformed JSON
 * prior to network dispatch without logging secrets.
 */
object PilotHttpOperationGuard {

    private val allowedOpts = setOf("login", "user_thing_list_get")
    private val approvedLoginHeaderKeys = setOf(
        "api_version",
        "app_name",
        "calling_code",
        "account",
        "client_id",
        "language"
    )
    private val approvedLoginPayloadKeys = setOf("opt", "pwd")
    private val callingCodeRegex = Regex("^(\\+|00)[0-9]{1,4}$")
    private val json = Json { ignoreUnknownKeys = false }

    fun validateOperationPayload(expectedOpt: String, rawJson: String): Boolean {
        if (expectedOpt !in allowedOpts) return false
        val root = parseStrictObject(rawJson) ?: return false
        return when (expectedOpt) {
            "login" -> {
                if (root.keys != setOf("header", "payload")) return false
                val header = root["header"] as? JsonObject ?: return false
                val payload = root["payload"] as? JsonObject ?: return false
                if (!header.keys.all { it in approvedLoginHeaderKeys }) return false
                for (key in header.keys) {
                    val value = header.strictString(key) ?: return false
                    if (value.isBlank() || value.any { it.isISOControl() }) return false
                }
                if (header["api_version"] != null && header.strictString("api_version") == "0.1.0-alpha") {
                    return false
                }
                if (payload.keys != approvedLoginPayloadKeys) return false
                if (payload.strictString("opt") != "login") return false
                val pwd = payload.strictString("pwd") ?: return false
                pwd.isNotBlank()
            }
            "user_thing_list_get" -> {
                if (root.keys != setOf("opt")) return false
                root.strictString("opt") == "user_thing_list_get"
            }
            else -> false
        }
    }

    /**
     * Validates that [rawJson] matches the exact approved login wire envelope (`header` + `payload`),
     * rejects missing/extra/duplicate/wrong-type fields, and returns normalized account + calling_code.
     */
    fun validateLoginEnvelopeAndExtractIdentity(rawJson: String): LoginEnvelopeIdentity? {
        val root = parseStrictObject(rawJson) ?: return null
        if (root.keys != setOf("header", "payload")) return null
        val header = root["header"] as? JsonObject ?: return null
        val payload = root["payload"] as? JsonObject ?: return null
        if (header.keys != approvedLoginHeaderKeys) return null
        if (payload.keys != approvedLoginPayloadKeys) return null

        for (key in approvedLoginHeaderKeys) {
            val value = header.strictString(key) ?: return null
            if (value.isBlank() || value.any { it.isISOControl() }) return null
        }
        if (header.strictString("api_version") == "0.1.0-alpha") return null
        val opt = payload.strictString("opt") ?: return null
        if (opt != "login") return null
        val pwd = payload.strictString("pwd") ?: return null
        if (pwd.isBlank()) return null

        val normalizedCallingCode = PilotAccountScope.normalizeCallingCode(header.strictString("calling_code") ?: return null)
        if (!callingCodeRegex.matches(normalizedCallingCode)) return null
        val normalizedAccount = PilotAccountScope.normalizeAccount(header.strictString("account") ?: return null)
        if (normalizedAccount.isBlank()) return null

        return LoginEnvelopeIdentity(
            account = normalizedAccount,
            callingCode = normalizedCallingCode
        )
    }

    private fun JsonObject.strictString(key: String): String? {
        val prim = this[key] as? JsonPrimitive ?: return null
        if (!prim.isString) return null
        return prim.content
    }

    private fun parseStrictObject(rawJson: String): JsonObject? {
        if (!StrictJsonKeyUniquenessValidator.hasUniqueObjectKeys(rawJson)) return null
        return runCatching { json.parseToJsonElement(rawJson) }.getOrNull() as? JsonObject
    }
}

/**
 * Validates strict RFC 8259 JSON syntax and rejects any JSON object containing duplicate keys
 * (preventing ambiguous parser-dependent "first-wins" vs "last-wins" account fields).
 */
private object StrictJsonKeyUniquenessValidator {
    fun hasUniqueObjectKeys(input: String): Boolean {
        val reader = Cursor(input)
        return reader.skipWs() &&
            parseValue(reader, depth = 0) &&
            reader.isAtEndAfterWs()
    }

    private class Cursor(val s: String) {
        var pos: Int = 0

        fun skipWs(): Boolean {
            while (pos < s.length && (s[pos] == ' ' || s[pos] == '\t' || s[pos] == '\n' || s[pos] == '\r')) {
                pos++
            }
            return pos < s.length
        }

        fun isAtEndAfterWs(): Boolean {
            skipWs()
            return pos == s.length
        }

        fun peek(): Char? = if (pos < s.length) s[pos] else null
        fun next(): Char? = if (pos < s.length) s[pos++] else null
    }

    private fun parseValue(c: Cursor, depth: Int): Boolean {
        if (depth > 32) return false
        c.skipWs()
        return when (c.peek()) {
            '{' -> parseObject(c, depth + 1)
            '[' -> parseArray(c, depth + 1)
            '"' -> parseString(c) != null
            't' -> consumeLiteral(c, "true")
            'f' -> consumeLiteral(c, "false")
            'n' -> consumeLiteral(c, "null")
            '-', in '0'..'9' -> parseNumber(c)
            else -> false
        }
    }

    private fun parseObject(c: Cursor, depth: Int): Boolean {
        if (c.next() != '{') return false
        c.skipWs()
        if (c.peek() == '}') {
            c.next()
            return true
        }
        val seenKeys = HashSet<String>()
        while (true) {
            c.skipWs()
            val key = parseString(c) ?: return false
            if (!seenKeys.add(key)) return false
            c.skipWs()
            if (c.next() != ':') return false
            if (!parseValue(c, depth)) return false
            c.skipWs()
            when (c.next()) {
                ',' -> continue
                '}' -> return true
                else -> return false
            }
        }
    }

    private fun parseArray(c: Cursor, depth: Int): Boolean {
        if (c.next() != '[') return false
        c.skipWs()
        if (c.peek() == ']') {
            c.next()
            return true
        }
        while (true) {
            if (!parseValue(c, depth)) return false
            c.skipWs()
            when (c.next()) {
                ',' -> continue
                ']' -> return true
                else -> return false
            }
        }
    }

    private fun parseString(c: Cursor): String? {
        if (c.next() != '"') return null
        val sb = StringBuilder()
        while (true) {
            val ch = c.next() ?: return null
            when {
                ch == '"' -> return sb.toString()
                ch == '\\' -> {
                    val esc = c.next() ?: return null
                    when (esc) {
                        '"', '\\', '/' -> sb.append(esc)
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            var code = 0
                            repeat(4) {
                                val hex = c.next() ?: return null
                                val digit = Character.digit(hex, 16)
                                if (digit < 0) return null
                                code = (code shl 4) or digit
                            }
                            sb.append(code.toChar())
                        }
                        else -> return null
                    }
                }
                ch.code < 0x20 -> return null
                else -> sb.append(ch)
            }
        }
    }

    private fun consumeLiteral(c: Cursor, lit: String): Boolean {
        if (!c.s.startsWith(lit, c.pos)) return false
        c.pos += lit.length
        return true
    }

    private fun parseNumber(c: Cursor): Boolean {
        if (c.peek() == '-') c.next()
        val first = c.next() ?: return false
        if (first == '0') {
            // leading zero cannot be followed by another digit
            if (c.peek() in '0'..'9') return false
        } else if (first in '1'..'9') {
            while (c.peek() in '0'..'9') c.next()
        } else {
            return false
        }
        if (c.peek() == '.') {
            c.next()
            if (c.peek() !in '0'..'9') return false
            while (c.peek() in '0'..'9') c.next()
        }
        if (c.peek() == 'e' || c.peek() == 'E') {
            c.next()
            if (c.peek() == '+' || c.peek() == '-') c.next()
            if (c.peek() !in '0'..'9') return false
            while (c.peek() in '0'..'9') c.next()
        }
        return true
    }
}

sealed interface PilotAuthProbeOutcome {
    data class Authenticated(val session: SessionCredentials) : PilotAuthProbeOutcome
    data class QuarantinedDynamicOrigins(val summary: ObservedOriginSummary) : PilotAuthProbeOutcome
    data class Failed(
        val reason: AuthFailureReason,
        val safeMessage: String,
        val isTlsFailure: Boolean = false
    ) : PilotAuthProbeOutcome
}

/**
 * Capability-restricted auth gateway for bounded FCT-004 pilot execution (`SEC-402`, `SEC-403`, `SEC-406`).
 * - Permits ONLY `"login"` requests via [PilotHttpOperationGuard].
 * - Uses [Utf8TlsDefault] exclusively (zero MD5 fallback).
 * - Quarantines unpinned dynamic origins without exposing tokens or publishing an authenticated session.
 */
class PilotCapabilityRestrictedAuthGateway(
    private val router: RegionEndpointRouter,
    private val trustPolicy: EndpointTrustPolicy,
    private val authClock: AuthMonotonicClock = AndroidAuthMonotonicClock,
    private val logger: DiagnosticLogger = NoOpDiagnosticLogger,
    private val dispatchers: DispatcherProvider = DefaultDispatcherProvider(),
    private val envelopeConfig: AuthEnvelopeConfig = AuthEnvelopeConfig(),
    private val digestStrategy: PasswordDigestStrategy = Utf8TlsDefault,
    baseClient: OkHttpClient = OkHttpSecurityGuard.buildHardenedClient(trustPolicy),
    private val pilotEndpointTrustPolicy: AuthorizedPilotEndpointTrustPolicy? = trustPolicy as? AuthorizedPilotEndpointTrustPolicy,
    private val admissionGate: PilotAuthorizationGate? = null
) : AuthGateway {

    init {
        require(digestStrategy === Utf8TlsDefault) {
            "PilotCapabilityRestrictedAuthGateway permits Utf8TlsDefault only; legacy MD5/alternate digests prohibited"
        }
    }

    private val effectiveBaseCallTimeoutMs: Long =
        baseClient.callTimeoutMillis.takeIf { it in 1..15_000 }?.toLong() ?: 15_000L

    private val client: OkHttpClient = baseClient.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .proxy(trustPolicy.proxy() ?: Proxy.NO_PROXY)
        .callTimeout(effectiveBaseCallTimeoutMs, TimeUnit.MILLISECONDS)
        .connectTimeout(
            baseClient.connectTimeoutMillis.takeIf { it in 1..15_000 }?.toLong() ?: effectiveBaseCallTimeoutMs,
            TimeUnit.MILLISECONDS
        )
        .readTimeout(
            baseClient.readTimeoutMillis.takeIf { it in 1..15_000 }?.toLong() ?: effectiveBaseCallTimeoutMs,
            TimeUnit.MILLISECONDS
        )
        .writeTimeout(
            baseClient.writeTimeoutMillis.takeIf { it in 1..15_000 }?.toLong() ?: effectiveBaseCallTimeoutMs,
            TimeUnit.MILLISECONDS
        )
        .build()

    internal fun configuredClientForInspection(): OkHttpClient = client

    private val lock = Any()
    private var lastQuarantinedObservation: ObservedOriginSummary? = null
    private var lastFailureIsTls: Boolean = false

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Serializable
    private data class LoginRequestEnvelope(
        val header: Header,
        val payload: Payload
    ) {
        @Serializable
        data class Header(
            @SerialName("api_version") val apiVersion: String,
            @SerialName("app_name") val appName: String,
            @SerialName("calling_code") val callingCode: String,
            val account: String,
            @SerialName("client_id") val clientId: String,
            val language: String
        )

        @Serializable
        data class Payload(
            val opt: String,
            val pwd: String
        )
    }

    @Serializable
    private data class LoginResponseProbe(
        val code: Int? = null,
        val msg: String? = null,
        val captcha: Boolean? = null,
        val challenge: Boolean? = null,
        val data: IdentityProbe? = null
    ) {
        @Serializable
        data class IdentityProbe(
            @SerialName("api_url") val apiUrl: String? = null,
            @SerialName("wss_url") val wssUrl: String? = null,
            @SerialName("region_name") val regionName: String? = null,
            @SerialName("jwt_token") val jwtToken: String? = null,
            @SerialName("expired_time") val expiredTime: Long = 0L
        )
    }

    fun consumeLastQuarantinedObservation(): ObservedOriginSummary? = synchronized(lock) {
        lastQuarantinedObservation.also { lastQuarantinedObservation = null }
    }

    fun consumeLastTlsFailureFlag(): Boolean = synchronized(lock) {
        lastFailureIsTls.also { lastFailureIsTls = false }
    }

    override suspend fun signIn(credentials: AuthCredentials): AuthResult {
        return when (val outcome = probeLogin(credentials)) {
            is PilotAuthProbeOutcome.Authenticated -> AuthResult.Success(outcome.session)
            is PilotAuthProbeOutcome.QuarantinedDynamicOrigins -> {
                synchronized(lock) {
                    lastQuarantinedObservation = outcome.summary
                }
                AuthResult.Failure(
                    AuthFailureReason.UntrustedEndpoint,
                    "Dynamic origin quarantined pending provenance verification"
                )
            }
            is PilotAuthProbeOutcome.Failed -> {
                if (outcome.isTlsFailure) {
                    synchronized(lock) { lastFailureIsTls = true }
                }
                AuthResult.Failure(outcome.reason, outcome.safeMessage)
            }
        }
    }

    suspend fun probeLogin(credentials: AuthCredentials): PilotAuthProbeOutcome {
        synchronized(lock) {
            lastQuarantinedObservation = null
            lastFailureIsTls = false
        }
        val secretChars = credentials.copySecretChars()
        if (credentials.account.isBlank() || secretChars.isEmpty()) {
            Arrays.fill(secretChars, '\u0000')
            return PilotAuthProbeOutcome.Failed(AuthFailureReason.InvalidCredentials, "Account and secret must not be blank")
        }

        if (admissionGate != null) {
            val (accountValid, accountError) = admissionGate.verifyAccountCredentials(
                credentials.regionCallingCode,
                credentials.account
            )
            if (!accountValid) {
                Arrays.fill(secretChars, '\u0000')
                logger.log(
                    DiagnosticEvent(
                        category = "PILOT_AUTH_ACCOUNT_MISMATCH",
                        opt = "login",
                        errorCategory = "ACCOUNT_SCOPE_MISMATCH"
                    )
                )
                return PilotAuthProbeOutcome.Failed(AuthFailureReason.ConfigurationError, accountError)
            }
        }

        val resolution = router.resolve(credentials.regionCallingCode)
        if (resolution is RegionResolution.Rejected) {
            Arrays.fill(secretChars, '\u0000')
            return PilotAuthProbeOutcome.Failed(resolution.reason, resolution.safeMessage)
        }
        val endpointUrl = (resolution as RegionResolution.Resolved).endpointUrl

        val authDecision = if (trustPolicy is AuthorizedPilotEndpointTrustPolicy) {
            trustPolicy.authorizeAuthEndpoint(endpointUrl)
        } else {
            trustPolicy.authorize(endpointUrl)
        }
        if (authDecision is EndpointTrustDecision.Untrusted) {
            Arrays.fill(secretChars, '\u0000')
            logger.log(DiagnosticEvent(category = "PILOT_AUTH_BLOCKED", opt = "login", errorCategory = authDecision.safeCategory))
            return PilotAuthProbeOutcome.Failed(authDecision.reason, "Auth endpoint rejected by pilot trust policy")
        }

        val admissionTicket = if (admissionGate != null) {
            val preAdmitted = coroutineContext[PilotAdmissionContextElement]?.ticket
            val nowMs = authClock.elapsedRealtimeMs()
            val endpointMatcher: (com.weback.robot.domain.pilot.PilotAuthorizationContext, String) -> Boolean =
                { ctx, url ->
                    pilotEndpointTrustPolicy?.isUrlAuthorizedForOperation(ctx, PilotOperation.LOGIN, url)
                        ?: true
                }
            if (preAdmitted != null && preAdmitted.operation == PilotOperation.LOGIN) {
                when (
                    val check = admissionGate.verifyTicket(
                        ticket = preAdmitted,
                        nowElapsedMs = nowMs,
                        requestUrl = endpointUrl,
                        endpointValidator = endpointMatcher,
                        accountIdentifier = credentials.account,
                        regionCallingCode = credentials.regionCallingCode
                    )
                ) {
                    is GateCheckResult.Allowed -> preAdmitted
                    is GateCheckResult.Denied -> {
                        Arrays.fill(secretChars, '\u0000')
                        return PilotAuthProbeOutcome.Failed(AuthFailureReason.ConfigurationError, check.safeMessage)
                    }
                }
            } else {
                when (
                    val acquired = admissionGate.acquireAdmission(
                        operation = PilotOperation.LOGIN,
                        nowElapsedMs = nowMs,
                        requestUrl = endpointUrl,
                        endpointValidator = endpointMatcher
                    )
                ) {
                    is AdmissionResult.Admitted -> acquired.ticket
                    is AdmissionResult.Denied -> {
                        Arrays.fill(secretChars, '\u0000')
                        return PilotAuthProbeOutcome.Failed(AuthFailureReason.ConfigurationError, acquired.safeMessage)
                    }
                }
            }
        } else {
            null
        }

        val requestJson = try {
            val encodedSecret = digestStrategy.encodeForTlsPayload(secretChars)
            val envelope = LoginRequestEnvelope(
                header = LoginRequestEnvelope.Header(
                    apiVersion = envelopeConfig.protocolApiVersion,
                    appName = envelopeConfig.appName,
                    callingCode = resolution.normalizedCallingCode,
                    account = credentials.account.trim(),
                    clientId = envelopeConfig.clientId,
                    language = envelopeConfig.languageTag
                ),
                payload = LoginRequestEnvelope.Payload(
                    opt = "login",
                    pwd = encodedSecret
                )
            )
            json.encodeToString(envelope)
        } finally {
            Arrays.fill(secretChars, '\u0000')
        }

        if (PilotHttpOperationGuard.validateLoginEnvelopeAndExtractIdentity(requestJson) == null) {
            return PilotAuthProbeOutcome.Failed(AuthFailureReason.ConfigurationError, "Blocked non-login payload")
        }

        val perCallClient = if (admissionTicket != null) {
            val effectiveTimeoutMs = minOf(
                client.callTimeoutMillis.takeIf { it > 0 }?.toLong() ?: 15_000L,
                admissionTicket.httpCallTimeoutMs
            ).coerceIn(1L, 15_000L)
            client.newBuilder()
                .callTimeout(effectiveTimeoutMs, TimeUnit.MILLISECONDS)
                .connectTimeout(minOf(client.connectTimeoutMillis.toLong().coerceAtLeast(1L), effectiveTimeoutMs), TimeUnit.MILLISECONDS)
                .readTimeout(minOf(client.readTimeoutMillis.toLong().coerceAtLeast(1L), effectiveTimeoutMs), TimeUnit.MILLISECONDS)
                .writeTimeout(minOf(client.writeTimeoutMillis.toLong().coerceAtLeast(1L), effectiveTimeoutMs), TimeUnit.MILLISECONDS)
                .build()
        } else {
            client
        }

        val startedMs = authClock.elapsedRealtimeMs()
        return withContext(dispatchers.io) {
            try {
                val requestBuilder = Request.Builder()
                    .url(endpointUrl)
                    .post(requestJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
                if (admissionTicket != null) {
                    requestBuilder.tag(PilotAdmissionTicket::class.java, admissionTicket)
                }
                val request = requestBuilder.build()

                perCallClient.newCall(request).execute().use { response ->
                    val latency = (authClock.elapsedRealtimeMs() - startedMs).coerceAtLeast(0L)
                    logger.log(
                        DiagnosticEvent(
                            category = "PILOT_AUTH_RESPONSE",
                            opt = "login",
                            httpStatus = response.code,
                            latencyMs = latency,
                            safeHostPath = request.url.encodedPath
                        )
                    )
                    when {
                        response.code in 300..399 ->
                            PilotAuthProbeOutcome.Failed(AuthFailureReason.RedirectRejected, "Redirect blocked by pilot policy")
                        response.code !in 200..299 -> {
                            val rawErrBody = runCatching { readBoundedBody(response) }.getOrDefault("")
                            val parsedErr = rawErrBody.takeIf { it.isNotBlank() }
                                ?.let { runCatching { json.decodeFromString<LoginResponseProbe>(it) }.getOrNull() }
                            when {
                                parsedErr != null && hasChallengeIndicator(parsedErr) ->
                                    PilotAuthProbeOutcome.Failed(
                                        AuthFailureReason.ChallengeRequired,
                                        "Server requested verification challenge; automated bypass prohibited"
                                    )
                                response.code == 401 || response.code == 403 ->
                                    PilotAuthProbeOutcome.Failed(AuthFailureReason.InvalidCredentials, "Server denied credentials (${response.code})")
                                else ->
                                    PilotAuthProbeOutcome.Failed(
                                        AuthFailureReason.ServerRejected(response.code, null, "HTTP_${response.code}"),
                                        "Server rejected login (${response.code})"
                                    )
                            }
                        }
                        else -> evaluateProbeBody(readBoundedBody(response), credentials.account)
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: SSLHandshakeException) {
                PilotAuthProbeOutcome.Failed(AuthFailureReason.UntrustedEndpoint, "TLS handshake failed", isTlsFailure = true)
            } catch (_: SocketTimeoutException) {
                PilotAuthProbeOutcome.Failed(AuthFailureReason.Timeout, "Authentication request timed out")
            } catch (ioe: IOException) {
                if (ioe is java.io.InterruptedIOException &&
                    ioe.message?.contains("timeout", ignoreCase = true) == true
                ) {
                    PilotAuthProbeOutcome.Failed(AuthFailureReason.Timeout, "Authentication request timed out")
                } else {
                    PilotAuthProbeOutcome.Failed(AuthFailureReason.NetworkUnavailable, "Authentication network error")
                }
            } catch (_: Throwable) {
                PilotAuthProbeOutcome.Failed(AuthFailureReason.MalformedResponse, "Unexpected auth probe failure")
            }
        }
    }

    private fun hasChallengeIndicator(parsed: LoginResponseProbe): Boolean {
        val msgLower = parsed.msg?.lowercase().orEmpty()
        return parsed.captcha == true ||
            parsed.challenge == true ||
            msgLower.contains("captcha") ||
            msgLower.contains("challenge") ||
            msgLower.contains("get_image_captcha") ||
            msgLower.contains("get_verify_code_captcha")
    }

    private fun evaluateProbeBody(rawBody: String, account: String): PilotAuthProbeOutcome {
        if (rawBody.isBlank()) {
            return PilotAuthProbeOutcome.Failed(AuthFailureReason.MalformedResponse, "Empty auth response")
        }
        val parsed = runCatching { json.decodeFromString<LoginResponseProbe>(rawBody) }.getOrNull()
            ?: return PilotAuthProbeOutcome.Failed(AuthFailureReason.MalformedResponse, "Malformed auth JSON")

        if (hasChallengeIndicator(parsed)) {
            return PilotAuthProbeOutcome.Failed(
                AuthFailureReason.ChallengeRequired,
                "Server requested verification challenge; automated bypass prohibited"
            )
        }

        val code = parsed.code ?: return PilotAuthProbeOutcome.Failed(AuthFailureReason.MalformedResponse, "Missing response code")
        if (code != 1) {
            return PilotAuthProbeOutcome.Failed(
                AuthFailureReason.ServerRejected(200, code, "SERVER_CODE_$code"),
                "Observed server auth rejection (code=$code; UTF-8 non-MD5)"
            )
        }

        val data = parsed.data ?: return PilotAuthProbeOutcome.Failed(AuthFailureReason.MalformedResponse, "Missing identity data")
        val jwt = data.jwtToken?.takeIf { it.isNotBlank() }
            ?: return PilotAuthProbeOutcome.Failed(AuthFailureReason.MalformedResponse, "Missing jwt_token")
        val apiUrl = data.apiUrl?.takeIf { it.isNotBlank() }
            ?: return PilotAuthProbeOutcome.Failed(AuthFailureReason.MalformedResponse, "Missing api_url")
        val wssUrl = data.wssUrl?.takeIf { it.isNotBlank() }
            ?: return PilotAuthProbeOutcome.Failed(AuthFailureReason.MalformedResponse, "Missing wss_url")
        val regionName = data.regionName?.takeIf { it.isNotBlank() }
            ?: return PilotAuthProbeOutcome.Failed(AuthFailureReason.MalformedResponse, "Missing region_name")
        if (data.expiredTime <= 0L || data.expiredTime > Long.MAX_VALUE / 1_000L) {
            return PilotAuthProbeOutcome.Failed(AuthFailureReason.MalformedResponse, "Invalid expired_time")
        }

        // Check explicit trust policy first; if unapproved, evaluate via pilot quarantine policy
        val directlyTrusted = trustPolicy.authorize(apiUrl) is EndpointTrustDecision.Trusted &&
            trustPolicy.authorize(wssUrl) is EndpointTrustDecision.Trusted
        if (!directlyTrusted) {
            val pilotTrust = pilotEndpointTrustPolicy
            if (pilotTrust != null) {
                when (val dyn = pilotTrust.evaluateDynamicEndpoints(apiUrl, wssUrl)) {
                    is DynamicOriginEvaluation.Rejected -> {
                        return PilotAuthProbeOutcome.Failed(AuthFailureReason.UntrustedEndpoint, "Dynamic endpoint rejected (${dyn.safeCategory})")
                    }
                    is DynamicOriginEvaluation.Quarantined -> {
                        val apiOriginStr = "${dyn.apiOrigin.scheme}://${dyn.apiOrigin.host}:${dyn.apiOrigin.port}"
                        val wssOriginStr = "${dyn.wssOrigin.scheme}://${dyn.wssOrigin.host}:${dyn.wssOrigin.port}"
                        return PilotAuthProbeOutcome.QuarantinedDynamicOrigins(
                            ObservedOriginSummary(
                                apiOrigin = apiOriginStr,
                                wssOrigin = wssOriginStr,
                                provenanceVerified = false,
                                quarantineReason = dyn.reason
                            )
                        )
                    }
                    is DynamicOriginEvaluation.Approved -> Unit
                }
            } else {
                return PilotAuthProbeOutcome.Failed(AuthFailureReason.UntrustedEndpoint, "Returned endpoint failed trust policy")
            }
        }

        val trimmedAccount = account.trim()
        val atIdx = trimmedAccount.indexOf('@')
        val alias = when {
            trimmedAccount.isEmpty() -> "***"
            atIdx > 1 -> "${trimmedAccount.first()}***${trimmedAccount.substring(atIdx)}"
            else -> "${trimmedAccount.first()}***"
        }

        return PilotAuthProbeOutcome.Authenticated(
            SessionCredentials(
                jwtToken = jwt,
                apiUrl = apiUrl,
                wssUrl = wssUrl,
                regionName = regionName,
                expiresInSeconds = data.expiredTime,
                issuedAtElapsedMs = authClock.elapsedRealtimeMs(),
                priorElapsedMs = 0L,
                accountAliasRedacted = alias
            )
        )
    }

    private fun readBoundedBody(response: okhttp3.Response): String {
        val peek = response.peekBody(MAX_RESPONSE_BYTES + 1L)
        val bytes = peek.bytes()
        if (bytes.size > MAX_RESPONSE_BYTES) {
            throw IllegalArgumentException("Response body exceeds bounded limit")
        }
        return bytes.toString(Charsets.UTF_8)
    }

    companion object {
        private const val MAX_RESPONSE_BYTES = 1_048_576
    }
}

/**
 * Capability-restricted inventory gateway permitting ONLY `"user_thing_list_get"` (`SEC-402`, `FIX-401`).
 */
class PilotCapabilityRestrictedInventoryGateway(
    private val delegate: OkHttpDeviceInventoryGateway,
    private val admissionGate: PilotAuthorizationGate? = null,
    private val authClock: AuthMonotonicClock = AndroidAuthMonotonicClock,
    private val pilotEndpointTrustPolicy: AuthorizedPilotEndpointTrustPolicy? = null
) : DeviceInventoryGateway {

    override suspend fun fetchThings(session: SessionCredentials): InventoryFetchResult =
        executeValidatedInventoryCall(session, """{"opt":"user_thing_list_get"}""")

    suspend fun executeRawPayload(session: SessionCredentials, rawJson: String): InventoryFetchResult =
        executeValidatedInventoryCall(session, rawJson)

    private suspend fun executeValidatedInventoryCall(
        session: SessionCredentials,
        rawJson: String
    ): InventoryFetchResult {
        if (!PilotHttpOperationGuard.validateOperationPayload("user_thing_list_get", rawJson)) {
            return InventoryFetchResult.Failure(ConnectivityError.AuthorizationDenied)
        }
        if (session.jwtToken.isBlank() || session.regionName.isBlank()) {
            return InventoryFetchResult.Failure(ConnectivityError.Unauthenticated)
        }
        val ticket = admitInventoryCall(session.apiUrl)
            ?: if (admissionGate != null) {
                return InventoryFetchResult.Failure(ConnectivityError.AuthorizationDenied)
            } else {
                null
            }
        return if (ticket != null) {
            withContext(PilotAdmissionContextElement(ticket)) {
                delegate.fetchThings(session)
            }
        } else {
            delegate.fetchThings(session)
        }
    }

    private suspend fun admitInventoryCall(apiUrl: String): PilotAdmissionTicket? {
        val gate = admissionGate ?: return null
        val preAdmitted = coroutineContext[PilotAdmissionContextElement]?.ticket
        val nowMs = authClock.elapsedRealtimeMs()
        val validator: (com.weback.robot.domain.pilot.PilotAuthorizationContext, String) -> Boolean =
            { ctx, url ->
                pilotEndpointTrustPolicy?.isUrlAuthorizedForOperation(ctx, PilotOperation.USER_THING_LIST_GET, url)
                    ?: true
            }
        return if (preAdmitted != null && preAdmitted.operation == PilotOperation.USER_THING_LIST_GET) {
            when (gate.verifyTicket(preAdmitted, nowMs, apiUrl, validator)) {
                is GateCheckResult.Allowed -> preAdmitted
                is GateCheckResult.Denied -> null
            }
        } else {
            when (
                val acquired = gate.acquireAdmission(
                    operation = PilotOperation.USER_THING_LIST_GET,
                    nowElapsedMs = nowMs,
                    requestUrl = apiUrl,
                    endpointValidator = validator
                )
            ) {
                is AdmissionResult.Admitted -> acquired.ticket
                is AdmissionResult.Denied -> null
            }
        }
    }
}

/**
 * Capability-restricted WebSocket transport boundary (`SEC-402`).
 * Blocks ALL outbound application-level text and binary frames while preserving RFC 6455
 * control frames (Ping/Pong/Close) handled by OkHttp internally.
 */
class PilotReadOnlyWebSocketTransport(
    private val delegate: OkHttpWebSocketTransport,
    private val onUnexpectedOutboundAttempt: (String) -> Unit = {}
) : PilotReadOnlyTelemetryTransport, RealtimeSessionTransport {

    override val connectionState: StateFlow<ConnectionState> = delegate.connectionState
    override val robotState: StateFlow<RobotState> = delegate.robotState

    override fun connect(session: SessionCredentials, epoch: Long) {
        delegate.connect(session, epoch)
    }

    override fun selectDevice(item: DeviceInventoryItem?, epoch: Long) {
        delegate.selectDevice(item, epoch)
    }

    override fun invalidateForEpoch(expectedEpoch: Long, reason: ConnectivityError) {
        delegate.invalidateForEpoch(expectedEpoch, reason)
    }

    override fun forceDisconnect(reason: ConnectivityError, expectedEpoch: Long?) {
        delegate.forceInvalidate(reason, expectedEpoch)
    }

    override fun currentGeneration(): Long = delegate.currentGeneration()

    override fun sendOutbound(payload: String, epoch: Long): Boolean {
        onUnexpectedOutboundAttempt("TEXT_FRAME_BLOCKED")
        return false
    }

    @Suppress("UNUSED_PARAMETER")
    fun sendBinaryOutbound(bytes: ByteArray, epoch: Long): Boolean {
        onUnexpectedOutboundAttempt("BINARY_FRAME_BLOCKED")
        return false
    }

    override fun close() {
        delegate.close()
    }
}

/**
 * In-process read-only fixture telemetry transport used ONLY by the offline mock pilot workflow
 * (`FIX-404`), never performing live network I/O and blocking all outbound command sends.
 */
class PilotReadOnlyFixtureTransport(
    private val delegate: OfflineFixtureRealtimeTransport,
    private val onUnexpectedOutboundAttempt: (String) -> Unit = {}
) : PilotReadOnlyTelemetryTransport, RealtimeSessionTransport {

    override val connectionState: StateFlow<ConnectionState> = delegate.connectionState
    override val robotState: StateFlow<RobotState> = delegate.robotState

    override fun connect(session: SessionCredentials, epoch: Long) {
        delegate.connect(session, epoch)
    }

    override fun selectDevice(item: DeviceInventoryItem?, epoch: Long) {
        delegate.selectDevice(item, epoch)
    }

    override fun invalidateForEpoch(expectedEpoch: Long, reason: ConnectivityError) {
        delegate.invalidateForEpoch(expectedEpoch, reason)
    }

    override fun forceDisconnect(reason: ConnectivityError, expectedEpoch: Long?) {
        delegate.forceInvalidate(reason, expectedEpoch)
    }

    override fun currentGeneration(): Long = delegate.currentGeneration()

    override fun sendOutbound(payload: String, epoch: Long): Boolean {
        onUnexpectedOutboundAttempt("TEXT_FRAME_BLOCKED")
        return false
    }

    @Suppress("UNUSED_PARAMETER")
    fun sendBinaryOutbound(bytes: ByteArray, epoch: Long): Boolean {
        onUnexpectedOutboundAttempt("BINARY_FRAME_BLOCKED")
        return false
    }

    override fun close() {
        delegate.close()
    }
}
