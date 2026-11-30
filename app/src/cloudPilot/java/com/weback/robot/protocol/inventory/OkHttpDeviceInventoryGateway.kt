package com.weback.robot.protocol.inventory

import com.weback.robot.core.AndroidAuthMonotonicClock
import com.weback.robot.core.AuthMonotonicClock
import com.weback.robot.core.DefaultDispatcherProvider
import com.weback.robot.core.DispatcherProvider
import com.weback.robot.domain.auth.LifetimeEvaluation
import com.weback.robot.domain.auth.TokenExpiryPolicy
import com.weback.robot.domain.device.DeviceCapabilityClassifier
import com.weback.robot.domain.model.ConnectivityError
import com.weback.robot.domain.model.DeviceInventoryItem
import com.weback.robot.domain.model.InventoryObservation
import com.weback.robot.domain.model.RobotMode
import com.weback.robot.domain.model.RobotState
import com.weback.robot.domain.model.SessionCredentials
import com.weback.robot.domain.pilot.PilotAdmissionTicket
import com.weback.robot.protocol.pilot.StrictJsonKeyUniquenessValidator
import com.weback.robot.protocol.pilot.PilotAdmissionContextElement
import com.weback.robot.security.DiagnosticEvent
import com.weback.robot.security.DiagnosticLogger
import com.weback.robot.security.EndpointTrustDecision
import com.weback.robot.security.EndpointTrustPolicy
import com.weback.robot.security.NoOpDiagnosticLogger
import com.weback.robot.security.OkHttpSecurityGuard
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext
import com.weback.robot.security.useSessionResponse
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.SocketTimeoutException
import java.nio.charset.CharacterCodingException

class OkHttpDeviceInventoryGateway(
    private val trustPolicy: EndpointTrustPolicy,
    private val authClock: AuthMonotonicClock = AndroidAuthMonotonicClock,
    private val dispatchers: DispatcherProvider = DefaultDispatcherProvider(),
    private val logger: DiagnosticLogger = NoOpDiagnosticLogger,
    private val client: OkHttpClient = OkHttpSecurityGuard.buildHardenedClient(trustPolicy)
) : DeviceInventoryGateway {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Serializable
    private data class InventoryRequest(
        val opt: String = "user_thing_list_get"
    )

    @Serializable
    private data class InventoryResponseEnvelope(
        val code: Int,
        val data: InventoryData? = null
    ) {
        @Serializable
        data class InventoryData(
            @SerialName("thing_list") val thingList: List<ThingDto>? = null
        )

        @Serializable
        data class ThingDto(
            @SerialName("thing_name") val thingName: String? = null,
            @SerialName("sub_type") val subType: String? = null,
            @SerialName("thing_nickname") val thingNickname: String? = null,
            @SerialName("is_admin") val isAdmin: Boolean = false,
            @SerialName("brand_icon") val brandIcon: String? = null,
            @SerialName("thing_status") val thingStatus: ThingStatusDto? = null
        )

        @Serializable
        data class ThingStatusDto(
            val connected: Boolean? = null,
            @SerialName("working_status") val workingStatus: String? = null,
            @SerialName("battery_level")
            @Serializable(with = BatteryLevelSerializer::class) val batteryLevel: Int? = null,
            @SerialName("error_info") val errorInfo: Int? = null
        )
    }

    override suspend fun fetchThings(session: SessionCredentials): InventoryFetchResult {
        // Immediate pre-send expiry & endpoint trust enforcement (IC-301 / SEC-301)
        if (TokenExpiryPolicy.evaluateInProcess(session, authClock.elapsedRealtimeMs()) == LifetimeEvaluation.EXPIRED_OR_INVALID) {
            return InventoryFetchResult.Failure(ConnectivityError.TokenExpired)
        }
        if (trustPolicy.authorize(session.apiUrl) !is EndpointTrustDecision.Trusted) {
            return InventoryFetchResult.Failure(ConnectivityError.UntrustedEndpoint)
        }

        val bodyText = json.encodeToString(InventoryRequest())
        val startedMs = authClock.elapsedRealtimeMs()
        val pilotTicket = coroutineContext[PilotAdmissionContextElement]?.ticket
        val effectiveClient = if (pilotTicket != null) {
            val perCallTimeout = minOf(
                client.callTimeoutMillis.takeIf { it > 0 }?.toLong() ?: 15_000L,
                pilotTicket.httpCallTimeoutMs
            ).coerceIn(1L, 15_000L)
            client.newBuilder()
                .callTimeout(perCallTimeout, TimeUnit.MILLISECONDS)
                .connectTimeout(minOf(client.connectTimeoutMillis.toLong().coerceAtLeast(1L), perCallTimeout), TimeUnit.MILLISECONDS)
                .readTimeout(minOf(client.readTimeoutMillis.toLong().coerceAtLeast(1L), perCallTimeout), TimeUnit.MILLISECONDS)
                .writeTimeout(minOf(client.writeTimeoutMillis.toLong().coerceAtLeast(1L), perCallTimeout), TimeUnit.MILLISECONDS)
                .build()
        } else {
            client
        }

        return withContext(dispatchers.io) {
            try {
                val requestBuilder = Request.Builder()
                    .url(session.apiUrl)
                    .addHeader("token", session.jwtToken)
                    .addHeader("region", session.regionName)
                    .post(bodyText.toRequestBody("application/json; charset=utf-8".toMediaType()))
                if (pilotTicket != null) {
                    requestBuilder.tag(PilotAdmissionTicket::class.java, pilotTicket)
                }
                val request = requestBuilder.build()

                effectiveClient.newCall(request).useSessionResponse { response ->
                    val latency = (authClock.elapsedRealtimeMs() - startedMs).coerceAtLeast(0L)
                    logger.log(
                        DiagnosticEvent(
                            category = "INVENTORY_RESPONSE",
                            opt = "user_thing_list_get",
                            httpStatus = response.code,
                            latencyMs = latency,
                            safeHostPath = request.url.encodedPath
                        )
                    )

                    // Post-response expiry check in case token expired while HTTP request was in flight
                    if (TokenExpiryPolicy.evaluateInProcess(session, authClock.elapsedRealtimeMs()) == LifetimeEvaluation.EXPIRED_OR_INVALID) {
                        return@withContext InventoryFetchResult.Failure(ConnectivityError.TokenExpired)
                    }

                    when {
                        response.code in 300..399 ->
                            InventoryFetchResult.Failure(ConnectivityError.RedirectRejected)
                        response.code == 401 ->
                            InventoryFetchResult.Failure(ConnectivityError.TokenExpired)
                        response.code == 403 ->
                            InventoryFetchResult.Failure(ConnectivityError.AuthorizationDenied)
                        response.code !in 200..299 ->
                            InventoryFetchResult.Failure(ConnectivityError.HandshakeRejected(response.code))
                        else -> {
                            val body = readBoundedBody(response)
                            parseBody(body, authClock.elapsedRealtimeMs())
                        }
                    }
                }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (_: SocketTimeoutException) {
                InventoryFetchResult.Failure(ConnectivityError.TransportTimeout)
            } catch (_: IOException) {
                InventoryFetchResult.Failure(ConnectivityError.NetworkUnavailable)
            } catch (_: Throwable) {
                InventoryFetchResult.Failure(ConnectivityError.MalformedPayload)
            }
        }
    }

    private fun readBoundedBody(response: okhttp3.Response): String {
        val peek = response.peekBody(MAX_RESPONSE_BYTES + 1L)
        val bytes = peek.bytes()
        if (bytes.size > MAX_RESPONSE_BYTES) {
            throw IllegalArgumentException("Inventory response exceeds bounded limit")
        }
        return try {
            bytes.decodeToString(throwOnInvalidSequence = true)
        } catch (e: CharacterCodingException) {
            throw SerializationException("Malformed inventory UTF-8", e)
        }
    }

    private fun parseBody(rawBody: String, receivedAtElapsedMs: Long): InventoryFetchResult {
        if (hasRawStringControl(rawBody)) return InventoryFetchResult.Failure(ConnectivityError.MalformedPayload)
        val parsed = try {
            json.decodeFromString<InventoryResponseEnvelope>(rawBody)
        } catch (_: Throwable) {
            return InventoryFetchResult.Failure(ConnectivityError.MalformedPayload)
        }

        if (parsed.code != 1 || parsed.data?.thingList == null) {
            return InventoryFetchResult.Failure(ConnectivityError.MalformedPayload)
        }

        val items = mutableListOf<DeviceInventoryItem>()
        for (dto in parsed.data.thingList) {
            val thingName = dto.thingName?.takeIf { it.isNotBlank() }
                ?: return InventoryFetchResult.Failure(ConnectivityError.MalformedPayload)
            val subType = dto.subType.orEmpty()
            val nickname = dto.thingNickname?.takeIf { it.isNotBlank() } ?: thingName
            val capability = DeviceCapabilityClassifier.classify(subType)
            val battery = dto.thingStatus?.batteryLevel
            val observation = dto.thingStatus?.let { status ->
                InventoryObservation(
                    batteryPercentage = battery?.takeIf { it in 0..100 },
                    mode = observedMode(status.workingStatus),
                    errorCode = status.errorInfo
                )
            }
            val initialState = dto.thingStatus?.let { status ->
                RobotState(
                    name = nickname,
                    batteryPercentage = (battery ?: 100).coerceIn(0, 100),
                    mode = observation?.mode ?: RobotMode.IDLE,
                    isDustbinClean = true,
                    errorCode = status.errorInfo ?: 0
                )
            }
            items.add(
                DeviceInventoryItem(
                    thingName = thingName,
                    subType = subType,
                    nickname = nickname,
                    isAdmin = dto.isAdmin,
                    brandIcon = dto.brandIcon,
                    capability = capability,
                    initialState = initialState,
                    observation = observation
                )
            )
        }
        return InventoryFetchResult.Success(items, receivedAtElapsedMs)
    }

    // Decode each occurrence before a later member can overwrite the DTO property.
    private object BatteryLevelSerializer : KSerializer<Int?> {
        private val integer = Int.serializer().nullable
        override val descriptor = integer.descriptor

        override fun serialize(encoder: Encoder, value: Int?) = integer.serialize(encoder, value)

        override fun deserialize(decoder: Decoder): Int? {
            val element = (decoder as JsonDecoder).decodeJsonElement()
            if (element == JsonNull) return null
            val token = element as? JsonPrimitive ?: throw SerializationException("Malformed inventory battery field")
            if (token.isString) return null
            val number = token.content
            if (number.firstOrNull() !in '0'..'9' && !number.startsWith('-') ||
                !StrictJsonKeyUniquenessValidator.hasUniqueObjectKeys(number)
            ) throw SerializationException("Malformed inventory battery number")

            number.toIntOrNull()?.let { return it }
            // A validated zero significand stays zero even when the exponent cannot fit in BigDecimal.
            val significand = number.asSequence().takeWhile { it != 'e' && it != 'E' }
            if (significand.none { it in '1'..'9' }) return 0
            return try {
                java.math.BigDecimal(number).intValueExact()
            } catch (_: ArithmeticException) {
                null
            } catch (_: NumberFormatException) {
                // The exponent of a syntactically valid number may exceed BigDecimal's scale range.
                null
            }
        }
    }

    companion object {
        private const val MAX_RESPONSE_BYTES = 2_097_152

        // The JSON decoder unescapes strings before exposing JsonPrimitive. Check raw controls
        // while escapes and structural whitespace are still distinguishable.
        private fun hasRawStringControl(body: String): Boolean {
            var inString = false
            var escaped = false
            for (c in body) {
                if (inString && c < ' ') return true
                when {
                    escaped -> escaped = false
                    inString && c == '\\' -> escaped = true
                    c == '"' -> inString = !inString
                }
            }
            return false
        }

        internal fun observedMode(rawStatus: String?): RobotMode? = when (rawStatus?.trim()?.lowercase()) {
            "autoclean", "clean", "cleaning", "spotclean", "edgeclean", "mopping" -> RobotMode.CLEAN
            "pause", "paused" -> RobotMode.PAUSED
            "back", "docking", "returning", "returning_dock" -> RobotMode.RETURNING_DOCK
            "charging", "charge" -> RobotMode.CHARGING
            "dock", "standby_dock" -> RobotMode.DOCK
            "sleep", "dormant" -> RobotMode.DORMANT
            "fault", "error" -> RobotMode.FAULT
            else -> null
        }
    }
}
