package com.weback.robot.protocol.pilot

import com.weback.robot.core.AuthMonotonicClock
import com.weback.robot.domain.model.AccountRegionType
import com.weback.robot.domain.model.AuthCredentials
import com.weback.robot.domain.model.AuthFailureReason
import com.weback.robot.domain.model.AuthResult
import com.weback.robot.domain.model.ConnectivityError
import com.weback.robot.domain.model.SessionCredentials
import com.weback.robot.domain.pilot.ExpectedCandidateIdentity
import com.weback.robot.domain.pilot.GateActivationResult
import com.weback.robot.domain.pilot.PilotAccountScope
import com.weback.robot.domain.pilot.PilotAccountScopeType
import com.weback.robot.domain.pilot.PilotAuthorizationContext
import com.weback.robot.domain.pilot.PilotAuthorizationGate
import com.weback.robot.domain.pilot.PilotClock
import com.weback.robot.domain.pilot.PilotEndpointConfig
import com.weback.robot.domain.pilot.PilotEnvironment
import com.weback.robot.domain.pilot.PilotExternalApproval
import com.weback.robot.domain.pilot.PilotOperation
import com.weback.robot.domain.pilot.PilotRequestBudgets
import com.weback.robot.domain.pilot.PilotTargetDevice
import com.weback.robot.protocol.auth.AuthEnvelopeConfig
import com.weback.robot.protocol.auth.DisabledPasswordlessRefreshStrategy
import com.weback.robot.protocol.auth.RegionEndpointRouter
import com.weback.robot.protocol.auth.RegionResolution
import com.weback.robot.protocol.inventory.InventoryFetchResult
import com.weback.robot.protocol.inventory.OkHttpDeviceInventoryGateway
import com.weback.robot.security.AuthorizedPilotEndpointTrustPolicy
import com.weback.robot.security.InMemoryDiagnosticLogger
import com.weback.robot.security.PasswordDigestStrategy
import com.weback.robot.security.PilotActiveCallRegistry
import com.weback.robot.security.PilotClientFactory
import com.weback.robot.security.TestLoopbackTrustPolicy
import com.weback.robot.security.UriValidator
import com.weback.robot.testutils.TestDispatcherProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.net.Proxy
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalCoroutinesApi::class)
class Fct004CProtocolEnvelopeTest {

    private val candidateIdentity = ExpectedCandidateIdentity(
        candidateCommitSha = "b0ce6ff1b3f65da67673d1e0cf7959b4266250ca",
        applicationId = "com.weback.robot.pilot",
        versionName = "0.1.0-alpha",
        apkSha256 = "c".repeat(64)
    )

    private fun buildZeroWsPilotContext(
        authId: String,
        originHttp: String,
        pinnedApiOrigin: String? = null,
        pinnedWssOrigin: String? = null,
        httpCallTimeoutMs: Long = 15_000L,
        nowMs: Long = 10_000L
    ) = PilotAuthorizationContext(
        authorizationId = authId,
        candidateIdentity = candidateIdentity,
        accountScope = PilotAccountScope(
            scopeType = PilotAccountScopeType.DEDICATED_ISOLATED_TEST_ACCOUNT,
            regionCallingCode = "+1",
            authorizedAccountAlias = "p***@example.invalid",
            authorizedAccountIdentifier = "pilot-463@example.invalid"
        ),
        targetDevice = PilotTargetDevice(
            expectedSubTypeFamily = "LaserSlam",
            expectedTargetThingName = "laser_463_01",
            redactedTag = "LASER_463_01"
        ),
        permittedOperations = setOf(
            PilotOperation.LOGIN,
            PilotOperation.USER_THING_LIST_GET,
            PilotOperation.WS_TELEMETRY_OBSERVE
        ),
        endpointConfig = PilotEndpointConfig(
            approvedAuthOrigin = originHttp,
            approvedAuthPath = "/prod/oauth",
            pinnedApiOrigin = pinnedApiOrigin,
            pinnedWssOrigin = pinnedWssOrigin,
            requireProvenanceVerification = true
        ),
        readOnlyMode = true,
        physicalRobotCommandsPermitted = false,
        budgets = PilotRequestBudgets(
            maxLoginAttempts = 1,
            maxPasswordRetries = 0,
            maxCaptchaAutomation = 0,
            maxInventoryRequests = 1,
            maxInitialWsConnections = 1,
            maxWsReconnectAttempts = 0,
            httpCallTimeoutMs = httpCallTimeoutMs,
            observationWindowMs = 900_000L,
            maxPhysicalRobotCommands = 0
        ),
        authorizedAtElapsedMs = nowMs,
        observationDeadlineElapsedMs = nowMs + 900_000L,
        externalApproval = PilotExternalApproval("PO", "Lead", "REF-$authId"),
        uiConsentCheckedOnly = false,
        environment = PilotEnvironment.LIVE_PILOT
    )

    @Test
    fun testPilot463_authEnvelopeConfigAndCapturedLoginWireSchemaMatch617Evidence() = runTest {
        val defaultConfig = AuthEnvelopeConfig()
        assertEquals("6.1.7", defaultConfig.protocolApiVersion)
        assertEquals("WeBack", defaultConfig.appName)
        assertEquals("yugong_app", defaultConfig.clientId)
        assertEquals("en", defaultConfig.languageTag)

        // Reject clean-room version leak and blank or control-character envelope parameters
        listOf(
            { AuthEnvelopeConfig(protocolApiVersion = "0.1.0-alpha") },
            { AuthEnvelopeConfig(protocolApiVersion = "   ") },
            { AuthEnvelopeConfig(appName = "") },
            { AuthEnvelopeConfig(clientId = " ") },
            { AuthEnvelopeConfig(languageTag = "\t") },
            { AuthEnvelopeConfig(appName = "WeBack\n") }
        ).forEach { invalid ->
            val threw = runCatching { invalid() }.isFailure
            assertTrue("Expected AuthEnvelopeConfig to reject invalid parameter", threw)
        }

        val server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        try {
            val originHttp = "http://127.0.0.1:${server.port}"
            val loopbackPolicy = TestLoopbackTrustPolicy(
                setOf(
                    UriValidator.NormalizedOrigin("http", "127.0.0.1", server.port),
                    UriValidator.NormalizedOrigin("ws", "127.0.0.1", server.port)
                )
            )
            val dispatchers = TestDispatcherProvider(StandardTestDispatcher(testScheduler))
            val logs = mutableListOf<String>()
            val gateway = PilotCapabilityRestrictedAuthGateway(
                router = RegionEndpointRouter(globalOverrideUrl = "$originHttp/prod/oauth"),
                trustPolicy = loopbackPolicy,
                authClock = AuthMonotonicClock { 10_000L },
                logger = InMemoryDiagnosticLogger(logs),
                dispatchers = dispatchers,
                envelopeConfig = defaultConfig
            )

            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "code": 1,
                      "data": {
                        "api_url": "$originHttp/api",
                        "wss_url": "ws://127.0.0.1:${server.port}/ws",
                        "region_name": "us-east-1",
                        "jwt_token": "jwt-463-ok",
                        "expired_time": 3600
                      }
                    }
                    """.trimIndent()
                )
            )

            val utf8Password = "P@ssWörd€463!"
            val outcome = gateway.probeLogin(
                AuthCredentials(
                    regionCallingCode = "+1",
                    account = "pilot-463@example.invalid",
                    secret = utf8Password.toCharArray()
                )
            )
            assertTrue("Expected Authenticated outcome, got $outcome", outcome is PilotAuthProbeOutcome.Authenticated)
            assertEquals(1, server.requestCount)

            val req = server.takeRequest()
            assertEquals("POST", req.method)
            assertEquals("/prod/oauth", req.path)
            val rawBody = req.body.readUtf8()
            val parsed = Json.parseToJsonElement(rawBody).jsonObject
            assertEquals(setOf("header", "payload"), parsed.keys)

            val header = parsed["header"]!!.jsonObject
            assertEquals(
                setOf("api_version", "app_name", "calling_code", "account", "client_id", "language"),
                header.keys
            )
            assertEquals("6.1.7", header["api_version"]!!.jsonPrimitive.content)
            assertEquals("WeBack", header["app_name"]!!.jsonPrimitive.content)
            assertEquals("+1", header["calling_code"]!!.jsonPrimitive.content)
            assertEquals("pilot-463@example.invalid", header["account"]!!.jsonPrimitive.content)
            assertEquals("yugong_app", header["client_id"]!!.jsonPrimitive.content)
            assertEquals("en", header["language"]!!.jsonPrimitive.content)

            val payload = parsed["payload"]!!.jsonObject
            assertEquals(setOf("opt", "pwd"), payload.keys)
            assertEquals("login", payload["opt"]!!.jsonPrimitive.content)
            assertEquals(utf8Password, payload["pwd"]!!.jsonPrimitive.content)

            val joinedLogs = logs.joinToString("\n")
            assertFalse(joinedLogs.contains(utf8Password))
            assertFalse(joinedLogs.contains("jwt-463-ok"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun testPilot463_operationGuardRejectsExtraDuplicateWrongTypeBlankMissingAndUnknownOpsFailClosed() = runTest {
        val validLogin = """
            {
              "header": {
                "api_version": "6.1.7",
                "app_name": "WeBack",
                "calling_code": "+1",
                "account": "pilot-463@example.invalid",
                "client_id": "yugong_app",
                "language": "en"
              },
              "payload": {
                "opt": "login",
                "pwd": "Utf8Secret!463"
              }
            }
        """.trimIndent()
        val identity = PilotHttpOperationGuard.validateLoginEnvelopeAndExtractIdentity(validLogin)
        assertNotNull(identity)
        assertEquals("pilot-463@example.invalid", identity!!.account)
        assertEquals("+1", identity.callingCode)
        assertTrue(PilotHttpOperationGuard.validateOperationPayload("login", validLogin))
        assertTrue(PilotHttpOperationGuard.validateOperationPayload("user_thing_list_get", """{"opt":"user_thing_list_get"}"""))

        val invalidLoginEnvelopes = listOf(
            // Extra keys at root, header, or payload
            """{"header":{"api_version":"6.1.7","app_name":"WeBack","calling_code":"+1","account":"a@b.c","client_id":"yugong_app","language":"en"},"payload":{"opt":"login","pwd":"x"},"extra":true}""",
            """{"header":{"api_version":"6.1.7","app_name":"WeBack","calling_code":"+1","account":"a@b.c","client_id":"yugong_app","language":"en","extra":"v"},"payload":{"opt":"login","pwd":"x"}}""",
            """{"header":{"api_version":"6.1.7","app_name":"WeBack","calling_code":"+1","account":"a@b.c","client_id":"yugong_app","language":"en"},"payload":{"opt":"login","pwd":"x","extra":"v"}}""",
            // Duplicate keys (literal and \uXXXX-escaped)
            """{"header":{"api_version":"6.1.7","app_name":"WeBack","calling_code":"+1","account":"a@b.c","account":"evil@b.c","client_id":"yugong_app","language":"en"},"payload":{"opt":"login","pwd":"x"}}""",
            """{"header":{"api_version":"6.1.7","app_name":"WeBack","calling_code":"+1","account":"a@b.c","acc\u006funt":"evil@b.c","client_id":"yugong_app","language":"en"},"payload":{"opt":"login","pwd":"x"}}""",
            """{"header":{"api_version":"6.1.7","app_name":"WeBack","calling_code":"+1","account":"a@b.c","client_id":"yugong_app","language":"en"},"payload":{"opt":"login","opt":"send_to_device","pwd":"x"}}""",
            // Wrong field types
            """{"header":{"api_version":6.1,"app_name":"WeBack","calling_code":"+1","account":"a@b.c","client_id":"yugong_app","language":"en"},"payload":{"opt":"login","pwd":"x"}}""",
            """{"header":{"api_version":"6.1.7","app_name":true,"calling_code":"+1","account":"a@b.c","client_id":"yugong_app","language":"en"},"payload":{"opt":"login","pwd":"x"}}""",
            """{"header":{"api_version":"6.1.7","app_name":"WeBack","calling_code":1,"account":"a@b.c","client_id":"yugong_app","language":"en"},"payload":{"opt":"login","pwd":"x"}}""",
            """{"header":{"api_version":"6.1.7","app_name":"WeBack","calling_code":"+1","account":["a@b.c"],"client_id":"yugong_app","language":"en"},"payload":{"opt":"login","pwd":"x"}}""",
            """{"header":{"api_version":"6.1.7","app_name":"WeBack","calling_code":"+1","account":"a@b.c","client_id":"yugong_app","language":"en"},"payload":{"opt":"login","pwd":12345}}""",
            // Missing or blank header/payload fields
            """{"header":{"app_name":"WeBack","calling_code":"+1","account":"a@b.c","client_id":"yugong_app","language":"en"},"payload":{"opt":"login","pwd":"x"}}""",
            """{"header":{"api_version":"","app_name":"WeBack","calling_code":"+1","account":"a@b.c","client_id":"yugong_app","language":"en"},"payload":{"opt":"login","pwd":"x"}}""",
            """{"header":{"api_version":"6.1.7","app_name":"   ","calling_code":"+1","account":"a@b.c","client_id":"yugong_app","language":"en"},"payload":{"opt":"login","pwd":"x"}}""",
            """{"header":{"api_version":"6.1.7","app_name":"WeBack","calling_code":"+1","account":"a@b.c","client_id":"","language":"en"},"payload":{"opt":"login","pwd":"x"}}""",
            """{"header":{"api_version":"6.1.7","app_name":"WeBack","calling_code":"+1","account":"a@b.c","client_id":"yugong_app","language":""},"payload":{"opt":"login","pwd":"x"}}""",
            """{"header":{"api_version":"6.1.7","app_name":"WeBack","calling_code":"+1","account":"a@b.c","client_id":"yugong_app","language":"en"},"payload":{"opt":"login","pwd":"   "}}""",
            """{"header":{"api_version":"6.1.7","app_name":"WeBack","calling_code":"+1","account":"a@b.c","client_id":"yugong_app","language":"en"},"payload":{"opt":"login"}}""",
            // Clean-room version leak, unknown opt, invalid calling_code, malformed JSON
            """{"header":{"api_version":"0.1.0-alpha","app_name":"WeBack","calling_code":"+1","account":"a@b.c","client_id":"yugong_app","language":"en"},"payload":{"opt":"login","pwd":"x"}}""",
            """{"header":{"api_version":"6.1.7","app_name":"WeBack","calling_code":"+1","account":"a@b.c","client_id":"yugong_app","language":"en"},"payload":{"opt":"send_to_device","pwd":"x"}}""",
            """{"header":{"api_version":"6.1.7","app_name":"WeBack","calling_code":"us","account":"a@b.c","client_id":"yugong_app","language":"en"},"payload":{"opt":"login","pwd":"x"}}""",
            """{"header":{"api_version":"6.1.7","app_name":"WeBack","calling_code":"+1","account":"a@b.c","client_id":"yugong_app","language":"en"},"payload":{"opt":"login","pwd":"x"}} trailing"""
        )

        invalidLoginEnvelopes.forEach { badJson ->
            assertNull("Expected validateLoginEnvelopeAndExtractIdentity to reject: $badJson", PilotHttpOperationGuard.validateLoginEnvelopeAndExtractIdentity(badJson))
        }

        // Also validate wrong types / blank header values in validateOperationPayload("login", ...)
        assertFalse(PilotHttpOperationGuard.validateOperationPayload("login", """{"header":{"account":123},"payload":{"opt":"login","pwd":"x"}}"""))
        assertFalse(PilotHttpOperationGuard.validateOperationPayload("login", """{"header":{"app_name":""},"payload":{"opt":"login","pwd":"x"}}"""))
        assertFalse(PilotHttpOperationGuard.validateOperationPayload("login", """{"header":{},"payload":{"opt":"login","pwd":123}}"""))
        assertFalse(PilotHttpOperationGuard.validateOperationPayload("login", """{"header":{},"payload":{"opt":"login"}}"""))

        // Unknown ops & malformed inventory payloads fail closed
        assertFalse(PilotHttpOperationGuard.validateOperationPayload("send_to_device", """{"opt":"send_to_device"}"""))
        assertFalse(PilotHttpOperationGuard.validateOperationPayload("get_image_captcha", """{"opt":"get_image_captcha"}"""))
        assertFalse(PilotHttpOperationGuard.validateOperationPayload("user_thing_list_get", """{"opt":"user_thing_list_get","opt":"user_thing_list_get"}"""))
        assertFalse(PilotHttpOperationGuard.validateOperationPayload("user_thing_list_get", """{"opt":123}"""))
        assertFalse(PilotHttpOperationGuard.validateOperationPayload("user_thing_list_get", """{"opt":"user_thing_list_get","extra":"x"}"""))

        val server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        try {
            val originHttp = "http://127.0.0.1:${server.port}"
            val loopbackPolicy = TestLoopbackTrustPolicy(setOf(UriValidator.NormalizedOrigin("http", "127.0.0.1", server.port)))
            val dispatchers = TestDispatcherProvider(StandardTestDispatcher(testScheduler))
            val invGateway = PilotCapabilityRestrictedInventoryGateway(
                delegate = OkHttpDeviceInventoryGateway(loopbackPolicy, AuthMonotonicClock { 10_000L }, dispatchers)
            )
            val session = SessionCredentials(
                jwtToken = "jwt-ok",
                apiUrl = "$originHttp/api",
                wssUrl = "ws://127.0.0.1:${server.port}/ws",
                regionName = "us",
                expiresInSeconds = 3_600L,
                issuedAtElapsedMs = 10_000L
            )
            assertTrue(invGateway.executeRawPayload(session, """{"opt":"send_to_device"}""") is InventoryFetchResult.Failure)
            assertTrue(invGateway.executeRawPayload(session, """{"opt":"user_thing_list_get","extra":1}""") is InventoryFetchResult.Failure)
            assertTrue(invGateway.executeRawPayload(session, """{"opt":"user_thing_list_get","opt":"user_thing_list_get"}""") is InventoryFetchResult.Failure)
            assertEquals(0, server.requestCount)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun testPilot464_singleLoginBudgetMismatchZeroRequestsZeroRetriesZeroRefreshAndZeroMd5Fallback() = runTest {
        val server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        try {
            val nowMs = 10_000L
            val authClock = AuthMonotonicClock { nowMs }
            val dispatchers = TestDispatcherProvider(StandardTestDispatcher(testScheduler))
            val originHttp = "http://127.0.0.1:${server.port}"
            val loopbackPolicy = TestLoopbackTrustPolicy(
                setOf(UriValidator.NormalizedOrigin("http", "127.0.0.1", server.port))
            )
            val gate = PilotAuthorizationGate(
                allowedAuthOrigins = setOf(originHttp),
                clock = PilotClock { authClock.elapsedRealtimeMs() }
            )
            val pilotTrust = AuthorizedPilotEndpointTrustPolicy(
                endpointConfig = PilotEndpointConfig(
                    approvedAuthOrigin = originHttp,
                    approvedAuthPath = "/prod/oauth",
                    pinnedApiOrigin = "https://127.0.0.1:${server.port}",
                    pinnedWssOrigin = "wss://127.0.0.1:${server.port}"
                ),
                allowedAuthOrigins = setOf(originHttp),
                allowLoopbackForHermeticTests = true
            )
            val client = PilotClientFactory.buildPilotOkHttpClient(
                trustPolicy = pilotTrust,
                activeCallRegistry = PilotActiveCallRegistry(),
                admissionGate = gate,
                authClock = authClock
            )
            val router = RegionEndpointRouter(
                cnOverrideUrl = "$originHttp/prod/oauth",
                globalOverrideUrl = "$originHttp/prod/oauth"
            )

            // Reject any PasswordDigestStrategy other than Utf8TlsDefault (zero MD5 fallback)
            val md5LikeStrategy = object : PasswordDigestStrategy {
                override val strategyName: String = "MD5_FORBIDDEN"
                override fun encodeForTlsPayload(secretChars: CharArray): String = "0".repeat(32)
            }
            val rejectedCustomDigest = runCatching {
                PilotCapabilityRestrictedAuthGateway(
                    router = router,
                    trustPolicy = loopbackPolicy,
                    authClock = authClock,
                    dispatchers = dispatchers,
                    digestStrategy = md5LikeStrategy
                )
            }.isFailure
            assertTrue("Expected PilotCapabilityRestrictedAuthGateway to reject non-Utf8TlsDefault strategy", rejectedCustomDigest)

            val pilotAuth = PilotCapabilityRestrictedAuthGateway(
                router = router,
                trustPolicy = loopbackPolicy,
                authClock = authClock,
                dispatchers = dispatchers,
                baseClient = client,
                pilotEndpointTrustPolicy = pilotTrust,
                admissionGate = gate
            )

            // Activate strict zero-WS FCT-004C context (0 WS initial, 0 WS reconnect, 0 robot commands)
            val ctx1 = buildZeroWsPilotContext("FCT004C-464-RUN1", originHttp, "https://127.0.0.1:${server.port}", "wss://127.0.0.1:${server.port}", nowMs = nowMs)
            assertTrue(gate.activate(ctx1, candidateIdentity, nowMs) is GateActivationResult.Activated)

            // 1. Mismatched account -> 0 HTTP requests
            val wrongAccount = pilotAuth.probeLogin(AuthCredentials("+1", "wrong@example.invalid", "Secret1!".toCharArray()))
            assertTrue(wrongAccount is PilotAuthProbeOutcome.Failed)
            assertEquals(AuthFailureReason.ConfigurationError, (wrongAccount as PilotAuthProbeOutcome.Failed).reason)
            assertEquals(0, server.requestCount)

            // 2. Mismatched calling code -> 0 HTTP requests
            val wrongCallingCode = pilotAuth.probeLogin(AuthCredentials("+86", "pilot-463@example.invalid", "Secret1!".toCharArray()))
            assertTrue(wrongCallingCode is PilotAuthProbeOutcome.Failed)
            assertEquals(AuthFailureReason.ConfigurationError, (wrongCallingCode as PilotAuthProbeOutcome.Failed).reason)
            assertEquals(0, server.requestCount)

            // 3. Single login attempt fails with HTTP 500 -> 1 request (0 retries), 2nd attempt in same run blocked by budget (0 more requests)
            server.enqueue(MockResponse().setResponseCode(500).setBody("""{"code":500,"msg":"internal error"}"""))
            val firstAttempt = pilotAuth.probeLogin(AuthCredentials("+1", "pilot-463@example.invalid", "Secret1!".toCharArray()))
            assertTrue(firstAttempt is PilotAuthProbeOutcome.Failed)
            assertTrue((firstAttempt as PilotAuthProbeOutcome.Failed).reason is AuthFailureReason.ServerRejected)
            assertEquals(1, server.requestCount)

            val secondAttempt = pilotAuth.probeLogin(AuthCredentials("+1", "pilot-463@example.invalid", "Secret1!".toCharArray()))
            assertTrue(secondAttempt is PilotAuthProbeOutcome.Failed)
            assertEquals(1, server.requestCount)

            // 4. DisabledPasswordlessRefreshStrategy must remain disabled and issue 0 network requests
            assertFalse(DisabledPasswordlessRefreshStrategy.isEnabled)
            val refreshRes = DisabledPasswordlessRefreshStrategy.refresh(
                SessionCredentials("jwt", "$originHttp/api", "ws://127.0.0.1:${server.port}/ws", "us", 3600L, nowMs)
            )
            assertTrue(refreshRes is AuthResult.Failure)
            assertEquals(AuthFailureReason.TokenExpiredOrRevoked, (refreshRes as AuthResult.Failure).reason)
            assertEquals(1, server.requestCount)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun testPilot464_enforcesMax15sTimeoutAndAbortsImmediatelyFailClosedOnChallengeIndicators() = runTest {
        val server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        try {
            val nowMs = 10_000L
            val authClock = AuthMonotonicClock { nowMs }
            val dispatchers = TestDispatcherProvider(StandardTestDispatcher(testScheduler))
            val originHttp = "http://127.0.0.1:${server.port}"
            val loopbackPolicy = TestLoopbackTrustPolicy(
                setOf(UriValidator.NormalizedOrigin("http", "127.0.0.1", server.port))
            )
            val router = RegionEndpointRouter(globalOverrideUrl = "$originHttp/prod/oauth")

            // Even if baseClient attempts 60s timeout or redirects/retries/system proxy, gateway clamps <= 15s and hardens TLS/proxy flags
            val looseBaseClient = OkHttpClient.Builder()
                .callTimeout(60_000, TimeUnit.MILLISECONDS)
                .connectTimeout(60_000, TimeUnit.MILLISECONDS)
                .readTimeout(60_000, TimeUnit.MILLISECONDS)
                .writeTimeout(60_000, TimeUnit.MILLISECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .retryOnConnectionFailure(true)
                .build()

            val inspectedGateway = PilotCapabilityRestrictedAuthGateway(
                router = router,
                trustPolicy = loopbackPolicy,
                authClock = authClock,
                dispatchers = dispatchers,
                baseClient = looseBaseClient
            )
            val hardenedClient = inspectedGateway.configuredClientForInspection()
            assertFalse(hardenedClient.followRedirects)
            assertFalse(hardenedClient.followSslRedirects)
            assertFalse(hardenedClient.retryOnConnectionFailure)
            assertEquals(Proxy.NO_PROXY, hardenedClient.proxy)
            assertTrue(hardenedClient.callTimeoutMillis in 1..15_000)
            assertTrue(hardenedClient.connectTimeoutMillis in 1..15_000)
            assertTrue(hardenedClient.readTimeoutMillis in 1..15_000)
            assertTrue(hardenedClient.writeTimeoutMillis in 1..15_000)

            // Timeout test with 200ms bounded ticket timeout against 2s delayed server response -> Timeout, 0 retries
            val gate = PilotAuthorizationGate(
                allowedAuthOrigins = setOf(originHttp),
                clock = PilotClock { authClock.elapsedRealtimeMs() }
            )
            val pilotTrust = AuthorizedPilotEndpointTrustPolicy(
                endpointConfig = PilotEndpointConfig(originHttp),
                allowedAuthOrigins = setOf(originHttp),
                allowLoopbackForHermeticTests = true
            )
            val admittedClient = PilotClientFactory.buildPilotOkHttpClient(
                trustPolicy = pilotTrust,
                admissionGate = gate,
                authClock = authClock
            )
            val boundedGateway = PilotCapabilityRestrictedAuthGateway(
                router = router,
                trustPolicy = loopbackPolicy,
                authClock = authClock,
                dispatchers = dispatchers,
                baseClient = admittedClient,
                pilotEndpointTrustPolicy = pilotTrust,
                admissionGate = gate
            )
            val timeoutCtx = buildZeroWsPilotContext("FCT004C-464-TIMEOUT", originHttp, httpCallTimeoutMs = 200L, nowMs = nowMs)
            assertTrue(gate.activate(timeoutCtx, candidateIdentity, nowMs) is GateActivationResult.Activated)
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBodyDelay(2, TimeUnit.SECONDS)
                    .setBody("""{"code":1,"data":{"api_url":"$originHttp/api","wss_url":"ws://127.0.0.1:${server.port}/ws","region_name":"us","jwt_token":"late","expired_time":3600}}""")
            )
            val timeoutRes = boundedGateway.probeLogin(AuthCredentials("+1", "pilot-463@example.invalid", "Secret1!".toCharArray()))
            assertTrue(timeoutRes is PilotAuthProbeOutcome.Failed)
            assertEquals(AuthFailureReason.Timeout, (timeoutRes as PilotAuthProbeOutcome.Failed).reason)
            assertEquals(1, server.requestCount)

            // Challenge / CAPTCHA responses abort immediately fail-closed with ChallengeRequired and 0 retries
            val challengeBodies = listOf(
                200 to """{"code":4001,"msg":"get_image_captcha_required","captcha":true}""",
                200 to """{"code":1,"captcha":true,"data":{"api_url":"$originHttp/api","wss_url":"ws://127.0.0.1:${server.port}/ws","region_name":"us","jwt_token":"blocked","expired_time":3600}}""",
                200 to """{"code":4002,"msg":"Verification challenge required"}""",
                403 to """{"code":403,"msg":"captcha verification required","captcha":true}"""
            )
            for ((httpCode, body) in challengeBodies) {
                val beforeCount = server.requestCount
                server.enqueue(MockResponse().setResponseCode(httpCode).setBody(body))
                val res = inspectedGateway.probeLogin(AuthCredentials("+1", "pilot-463@example.invalid", "Secret1!".toCharArray()))
                assertTrue("Expected Failed for $body", res is PilotAuthProbeOutcome.Failed)
                assertEquals(AuthFailureReason.ChallengeRequired, (res as PilotAuthProbeOutcome.Failed).reason)
                assertEquals("Challenge must trigger 0 automatic retries", beforeCount + 1, server.requestCount)
            }
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun testPilot465_routingCleartextDenialDynamicOriginQuarantineAndSingleInventorySemantics() = runTest {
        // 1. Canonical CN/Global /prod/oauth routing
        val canonicalRouter = RegionEndpointRouter()
        val cn1 = canonicalRouter.resolve("+86") as RegionResolution.Resolved
        assertEquals("https://user.grit-cloud.cn/prod/oauth", cn1.endpointUrl)
        assertEquals(AccountRegionType.CN, cn1.regionType)
        val cn2 = canonicalRouter.resolve("0086") as RegionResolution.Resolved
        assertEquals("https://user.grit-cloud.cn/prod/oauth", cn2.endpointUrl)
        val global = canonicalRouter.resolve("+1") as RegionResolution.Resolved
        assertEquals("https://user.grit-cloud.com/prod/oauth", global.endpointUrl)
        assertEquals(AccountRegionType.GLOBAL, global.regionType)
        assertTrue(canonicalRouter.resolve("invalid") is RegionResolution.Rejected)

        val server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        try {
            val nowMs = 10_000L
            val authClock = AuthMonotonicClock { nowMs }
            val dispatchers = TestDispatcherProvider(StandardTestDispatcher(testScheduler))
            val originHttp = "http://127.0.0.1:${server.port}"

            // 2. Cleartext HTTP endpoint denied fail-closed under production pilot trust policy (0 requests)
            val strictProdPolicy = AuthorizedPilotEndpointTrustPolicy(
                endpointConfig = PilotEndpointConfig(
                    approvedAuthOrigin = "https://user.grit-cloud.com:443",
                    approvedAuthPath = "/prod/oauth"
                ),
                allowLoopbackForHermeticTests = false
            )
            val cleartextGateway = PilotCapabilityRestrictedAuthGateway(
                router = RegionEndpointRouter(globalOverrideUrl = "http://user.grit-cloud.com/prod/oauth"),
                trustPolicy = strictProdPolicy,
                authClock = authClock,
                dispatchers = dispatchers,
                pilotEndpointTrustPolicy = strictProdPolicy
            )
            val cleartextOutcome = cleartextGateway.probeLogin(
                AuthCredentials("+1", "pilot-463@example.invalid", "Secret1!".toCharArray())
            )
            assertTrue(cleartextOutcome is PilotAuthProbeOutcome.Failed)
            assertEquals(AuthFailureReason.UntrustedEndpoint, (cleartextOutcome as PilotAuthProbeOutcome.Failed).reason)
            assertEquals(0, server.requestCount)

            // 3. Conservative dynamic-origin quarantine: unapproved origins -> QuarantinedDynamicOrigins (via signIn -> UntrustedEndpoint + ObservedOriginSummary)
            val loopbackPolicy = TestLoopbackTrustPolicy(
                setOf(
                    UriValidator.NormalizedOrigin("http", "127.0.0.1", server.port),
                    UriValidator.NormalizedOrigin("ws", "127.0.0.1", server.port)
                )
            )
            val gate = PilotAuthorizationGate(
                allowedAuthOrigins = setOf(originHttp),
                clock = PilotClock { authClock.elapsedRealtimeMs() }
            )
            val pilotTrust = AuthorizedPilotEndpointTrustPolicy(
                endpointConfig = PilotEndpointConfig(approvedAuthOrigin = originHttp),
                allowedAuthOrigins = setOf(originHttp),
                allowLoopbackForHermeticTests = true
            )
            val pilotClient = PilotClientFactory.buildPilotOkHttpClient(
                trustPolicy = pilotTrust,
                admissionGate = gate,
                authClock = authClock
            )
            val router = RegionEndpointRouter(globalOverrideUrl = "$originHttp/prod/oauth")
            val pilotAuth = PilotCapabilityRestrictedAuthGateway(
                router = router,
                trustPolicy = loopbackPolicy,
                authClock = authClock,
                dispatchers = dispatchers,
                baseClient = pilotClient,
                pilotEndpointTrustPolicy = pilotTrust,
                admissionGate = gate
            )

            val unpinnedCtx = buildZeroWsPilotContext("FCT004C-465-QUARANTINE", originHttp, nowMs = nowMs)
            assertTrue(gate.activate(unpinnedCtx, candidateIdentity, nowMs) is GateActivationResult.Activated)
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "code": 1,
                      "data": {
                        "api_url": "https://dynamic-unpinned-api.example.invalid/api",
                        "wss_url": "wss://dynamic-unpinned-wss.example.invalid/ws",
                        "region_name": "us-east-1",
                        "jwt_token": "quarantined-jwt-must-not-escape",
                        "expired_time": 3600
                      }
                    }
                    """.trimIndent()
                )
            )
            val signInQuarantined = pilotAuth.signIn(
                AuthCredentials("+1", "pilot-463@example.invalid", "Secret1!".toCharArray())
            )
            assertTrue(signInQuarantined is AuthResult.Failure)
            assertEquals(AuthFailureReason.UntrustedEndpoint, (signInQuarantined as AuthResult.Failure).reason)
            val observed = pilotAuth.consumeLastQuarantinedObservation()
            assertNotNull(observed)
            assertEquals("https://dynamic-unpinned-api.example.invalid:443", observed!!.apiOrigin)
            assertEquals("wss://dynamic-unpinned-wss.example.invalid:443", observed.wssOrigin)
            assertFalse(observed.provenanceVerified)
            assertEquals(1, server.requestCount)
            server.takeRequest() // consume quarantined login request

            // 4. Pre-approved origins -> Authenticated, and PilotCapabilityRestrictedInventoryGateway enforces single user_thing_list_get request
            gate.revoke()
            val pinnedCtx = buildZeroWsPilotContext(
                authId = "FCT004C-465-PREAPPROVED",
                originHttp = originHttp,
                pinnedApiOrigin = "https://127.0.0.1:${server.port}",
                pinnedWssOrigin = "wss://127.0.0.1:${server.port}",
                nowMs = nowMs
            )
            pilotTrust.updateEndpointConfig(pinnedCtx.endpointConfig)
            assertTrue(gate.activate(pinnedCtx, candidateIdentity, nowMs) is GateActivationResult.Activated)

            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "code": 1,
                      "data": {
                        "api_url": "$originHttp/api",
                        "wss_url": "ws://127.0.0.1:${server.port}/ws",
                        "region_name": "us-east-1",
                        "jwt_token": "preapproved-jwt-465",
                        "expired_time": 3600
                      }
                    }
                    """.trimIndent()
                )
            )
            val authSuccess = pilotAuth.signIn(
                AuthCredentials("+1", "pilot-463@example.invalid", "Secret1!".toCharArray())
            )
            assertTrue("Expected AuthResult.Success, got $authSuccess", authSuccess is AuthResult.Success)
            val session = (authSuccess as AuthResult.Success).session
            server.takeRequest() // consume login request

            val pilotInv = PilotCapabilityRestrictedInventoryGateway(
                delegate = OkHttpDeviceInventoryGateway(loopbackPolicy, authClock, dispatchers, client = pilotClient),
                admissionGate = gate,
                authClock = authClock,
                pilotEndpointTrustPolicy = pilotTrust
            )
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{"code":1,"data":{"thing_list":[{"thing_name":"laser_463_01","sub_type":"xs-x8-eu","thing_nickname":"Target","is_admin":true}]}}"""
                )
            )
            val inv1 = pilotInv.fetchThings(session)
            assertTrue("Expected InventoryFetchResult.Success, got $inv1", inv1 is InventoryFetchResult.Success)
            val invReq = server.takeRequest()
            assertEquals("POST", invReq.method)
            assertEquals("preapproved-jwt-465", invReq.getHeader("token"))
            assertEquals("us-east-1", invReq.getHeader("region"))
            assertEquals("""{"opt":"user_thing_list_get"}""", invReq.body.readUtf8())

            // Second inventory call in same run must be rejected by single-request budget with 0 extra HTTP calls
            val countBeforeSecondInv = server.requestCount
            val inv2 = pilotInv.fetchThings(session)
            assertTrue(inv2 is InventoryFetchResult.Failure)
            assertEquals(ConnectivityError.AuthorizationDenied, (inv2 as InventoryFetchResult.Failure).error)
            assertEquals(countBeforeSecondInv, server.requestCount)
        } finally {
            server.shutdown()
        }
    }
}
