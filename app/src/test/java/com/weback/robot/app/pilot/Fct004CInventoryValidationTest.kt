package com.weback.robot.app.pilot

import com.weback.robot.app.session.DeviceInventoryRepository
import com.weback.robot.app.session.SessionCoordinator
import com.weback.robot.core.AuthMonotonicClock
import com.weback.robot.core.BootSessionTimeProvider
import com.weback.robot.core.BootTimeSnapshot
import com.weback.robot.domain.model.AuthCredentials
import com.weback.robot.domain.model.AuthResult
import com.weback.robot.domain.model.CommandResult
import com.weback.robot.domain.model.ConnectionState
import com.weback.robot.domain.model.ControlCompatibility
import com.weback.robot.domain.model.DeviceCapabilityCategory
import com.weback.robot.domain.model.PersistedSessionRecord
import com.weback.robot.domain.model.RobotCommand
import com.weback.robot.domain.model.SessionState
import com.weback.robot.domain.pilot.ExpectedCandidateIdentity
import com.weback.robot.domain.pilot.GateActivationResult
import com.weback.robot.domain.pilot.PilotAbortReason
import com.weback.robot.domain.pilot.PilotAccountScope
import com.weback.robot.domain.pilot.PilotAccountScopeType
import com.weback.robot.domain.pilot.PilotAuthorizationContext
import com.weback.robot.domain.pilot.PilotAuthorizationGate
import com.weback.robot.domain.pilot.PilotClock
import com.weback.robot.domain.pilot.PilotEndpointConfig
import com.weback.robot.domain.pilot.PilotEnvironment
import com.weback.robot.domain.pilot.PilotExternalApproval
import com.weback.robot.domain.pilot.PilotModeState
import com.weback.robot.domain.pilot.PilotOperation
import com.weback.robot.domain.pilot.PilotRequestBudgets
import com.weback.robot.domain.pilot.PilotTargetDevice
import com.weback.robot.protocol.SimulatorRobotTransport
import com.weback.robot.protocol.auth.RegionEndpointRouter
import com.weback.robot.protocol.inventory.OkHttpDeviceInventoryGateway
import com.weback.robot.protocol.pilot.PilotCapabilityRestrictedAuthGateway
import com.weback.robot.protocol.pilot.PilotCapabilityRestrictedInventoryGateway
import com.weback.robot.protocol.ws.ConnectionConfig
import com.weback.robot.protocol.ws.OkHttpWebSocketTransport
import com.weback.robot.security.AuthorizedPilotEndpointTrustPolicy
import com.weback.robot.security.PilotActiveCallRegistry
import com.weback.robot.security.PilotClientFactory
import com.weback.robot.security.TestLoopbackTrustPolicy
import com.weback.robot.security.TokenClearResult
import com.weback.robot.security.TokenLoadResult
import com.weback.robot.security.TokenSaveResult
import com.weback.robot.security.TokenStore
import com.weback.robot.security.UriValidator
import com.weback.robot.testutils.TestDispatcherProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

/**
 * TEST-PILOT-466 (REQ-PILOT-466 / AC-466.1, AC-466.2):
 * Verifies single `user_thing_list_get` inventory request budget, zero WebSocket connections/frames,
 * zero robot commands, exact `thing_name` + `LaserSlam` validation exposing minimum target data only,
 * and fail-closed cleanup on missing, mismatched, unsupported, duplicate, or malformed targets.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class Fct004CInventoryValidationTest {

    private val runtimeIdentity = ExpectedCandidateIdentity(
        candidateCommitSha = "ed8b8c584fd45d9750be33945579ecbbbd93be20",
        applicationId = "com.weback.robot.pilot",
        versionName = "0.1.0-alpha",
        apkSha256 = "d".repeat(64)
    )

    private fun buildContext(
        authId: String,
        originHttp: String,
        port: Int,
        targetThingName: String = "laser_target_01",
        nowMs: Long = 10_000L
    ): PilotAuthorizationContext {
        val budgets = PilotRequestBudgets.zeroWebSocketPilot()
        return PilotAuthorizationContext(
            authorizationId = authId,
            candidateIdentity = runtimeIdentity,
            accountScope = PilotAccountScope(
                scopeType = PilotAccountScopeType.DEDICATED_ISOLATED_TEST_ACCOUNT,
                regionCallingCode = "+1",
                authorizedAccountAlias = "p***@example.invalid",
                authorizedAccountIdentifier = "pilot-466@example.invalid"
            ),
            targetDevice = PilotTargetDevice("LaserSlam", targetThingName, "LASER_TARGET_466"),
            permittedOperations = setOf(
                PilotOperation.LOGIN,
                PilotOperation.USER_THING_LIST_GET
            ),
            endpointConfig = PilotEndpointConfig(
                approvedAuthOrigin = originHttp,
                approvedAuthPath = "/prod/oauth",
                pinnedApiOrigin = "https://127.0.0.1:$port",
                pinnedWssOrigin = "wss://127.0.0.1:$port",
                requireProvenanceVerification = true
            ),
            readOnlyMode = true,
            physicalRobotCommandsPermitted = false,
            budgets = budgets,
            authorizedAtElapsedMs = nowMs,
            observationDeadlineElapsedMs = nowMs + budgets.observationWindowMs,
            externalApproval = PilotExternalApproval("PO-Human", "Lead-Human", "REF-$authId"),
            environment = PilotEnvironment.LIVE_PILOT
        )
    }

    private data class Harness(
        val server: MockWebServer,
        val originHttp: String,
        val gate: PilotAuthorizationGate,
        val tokenStore: TokenStore,
        val coordinator: SessionCoordinator,
        val wsDelegate: OkHttpWebSocketTransport,
        val controller: PilotSessionController
    )

    private fun createHarness(
        testScheduler: kotlinx.coroutines.test.TestCoroutineScheduler
    ): Harness {
        val server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        val nowMs = 10_000L
        val authClock = AuthMonotonicClock { nowMs }
        val timeProvider = BootSessionTimeProvider { BootTimeSnapshot("boot_1", nowMs, 1_700_000_000_000L) }
        val dispatchers = TestDispatcherProvider(StandardTestDispatcher(testScheduler))
        val originHttp = "http://127.0.0.1:${server.port}"
        val loopbackPolicy = TestLoopbackTrustPolicy(
            setOf(
                UriValidator.NormalizedOrigin("http", "127.0.0.1", server.port),
                UriValidator.NormalizedOrigin("ws", "127.0.0.1", server.port)
            )
        )
        var persisted: PersistedSessionRecord? = null
        val tokenStore = object : TokenStore {
            override suspend fun save(record: PersistedSessionRecord): TokenSaveResult {
                persisted = record
                return TokenSaveResult.Success
            }

            override suspend fun load(): TokenLoadResult =
                persisted?.let { TokenLoadResult.Loaded(it) } ?: TokenLoadResult.Empty

            override suspend fun clear(): TokenClearResult {
                persisted = null
                return TokenClearResult.Success
            }
        }
        val gate = PilotAuthorizationGate(
            allowedAuthOrigins = setOf(originHttp),
            clock = PilotClock { authClock.elapsedRealtimeMs() }
        )
        val pilotTrust = AuthorizedPilotEndpointTrustPolicy(
            endpointConfig = PilotEndpointConfig(
                approvedAuthOrigin = originHttp,
                pinnedApiOrigin = "https://127.0.0.1:${server.port}",
                pinnedWssOrigin = "wss://127.0.0.1:${server.port}"
            ),
            allowedAuthOrigins = setOf(originHttp),
            allowLoopbackForHermeticTests = true
        )
        val activeCalls = PilotActiveCallRegistry()
        val pilotClient = PilotClientFactory.buildPilotOkHttpClient(
            trustPolicy = pilotTrust,
            activeCallRegistry = activeCalls,
            admissionGate = gate,
            authClock = authClock
        )
        val pilotAuth = PilotCapabilityRestrictedAuthGateway(
            router = RegionEndpointRouter(globalOverrideUrl = "$originHttp/prod/oauth"),
            trustPolicy = loopbackPolicy,
            authClock = authClock,
            dispatchers = dispatchers,
            baseClient = pilotClient,
            pilotEndpointTrustPolicy = pilotTrust,
            admissionGate = gate
        )
        val pilotInv = PilotCapabilityRestrictedInventoryGateway(
            delegate = OkHttpDeviceInventoryGateway(loopbackPolicy, authClock, dispatchers, client = pilotClient),
            admissionGate = gate,
            authClock = authClock,
            pilotEndpointTrustPolicy = pilotTrust
        )
        val coordinator = SessionCoordinator(pilotAuth, tokenStore, timeProvider)
        val invRepo = DeviceInventoryRepository(coordinator, pilotInv)
        val wsDelegate = OkHttpWebSocketTransport(loopbackPolicy, authClock, dispatchers, ConnectionConfig(), client = pilotClient)
        val controller = PilotSessionController(
            gate = gate,
            expectedRuntimeIdentity = runtimeIdentity,
            trustPolicy = pilotTrust,
            sessionCoordinator = coordinator,
            inventoryRepository = invRepo,
            pilotAuthGateway = pilotAuth,
            pilotWsDelegate = wsDelegate,
            simulatorTransport = SimulatorRobotTransport(dispatcherProvider = dispatchers),
            authClock = authClock,
            dispatchers = dispatchers,
            activeCallRegistry = activeCalls
        )
        return Harness(server, originHttp, gate, tokenStore, coordinator, wsDelegate, controller)
    }

    @Test
    fun ac466_singleReadOnlyInventoryValidatesExactLaserTargetWithZeroWebSocketsAndZeroCommands() = runTest {
        val h = createHarness(testScheduler)
        try {
            val ctx = buildContext("FCT004C-466-VALID", h.originHttp, h.server.port)
            assertTrue(h.controller.activatePilot(ctx) is GateActivationResult.Activated)

            h.server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{"code":1,"data":{"api_url":"${h.originHttp}/api","wss_url":"ws://127.0.0.1:${h.server.port}/ws","region_name":"us","jwt_token":"jwt-inv-1","expired_time":3600}}"""
                )
            )
            assertTrue(
                h.controller.submitCredentials(
                    AuthCredentials("+1", "pilot-466@example.invalid", "SecretPass1!".toCharArray())
                ) is AuthResult.Success
            )

            // Response includes non-laser gyro, another laser robot, and exact target with raw thingName as nickname
            h.server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{"code":1,"data":{"thing_list":[
                        {"thing_name":"gyro_other","sub_type":"q1-gyro","thing_nickname":"Gyro","is_admin":true},
                        {"thing_name":"laser_other","sub_type":"xs-x8-eu","thing_nickname":"OtherLaser","is_admin":true},
                        {"thing_name":"laser_target_01","sub_type":"xs-x8-eu","thing_nickname":"laser_target_01","is_admin":true}
                    ]}}"""
                )
            )

            val summary = h.controller.fetchAndValidateTargetInventory()
            assertNotNull(summary)
            assertEquals("LASER_TARGET_466", summary!!.thingNameRedacted)
            assertEquals("LASER_TARGET_466", summary.nickname)
            assertEquals("xs-x8-eu-", summary.normalizedSubType)
            assertEquals(DeviceCapabilityCategory.LASER_SLAM, summary.category)
            assertEquals(ControlCompatibility.MvpSupportedShadowWs, summary.compatibility)
            assertTrue(summary.isAdmin)
            assertEquals(summary, h.controller.targetInventorySummary.value)

            // Verify MockWebServer saw exactly 1 login + 1 user_thing_list_get POST, zero WS upgrades
            assertEquals(2, h.server.requestCount)
            val loginReq = h.server.takeRequest()
            assertEquals("/prod/oauth", loginReq.path)
            val invReq = h.server.takeRequest()
            assertEquals("/api", invReq.path)
            assertEquals("""{"opt":"user_thing_list_get"}""", invReq.body.readUtf8())
            assertEquals("jwt-inv-1", invReq.getHeader("token"))
            assertEquals("us", invReq.getHeader("region"))
            assertNull(invReq.getHeader("Upgrade"))

            // Zero WebSocket connection & zero physical robot commands
            assertTrue(h.controller.connectionState.value is ConnectionState.Disconnected)
            assertFalse(h.controller.selectAndObserveDevice("laser_target_01"))
            testScheduler.runCurrent()
            assertEquals("selectAndObserveDevice in zero-WS mode must send 0 WS requests", 2, h.server.requestCount)
            assertFalse(h.gate.isAuthorized)

            // Re-activate fresh run for second inventory + command guard check
            val ctx2 = buildContext("FCT004C-466-NO-WS", h.originHttp, h.server.port)
            assertTrue(h.controller.activatePilot(ctx2) is GateActivationResult.Activated)
            h.server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{"code":1,"data":{"api_url":"${h.originHttp}/api","wss_url":"ws://127.0.0.1:${h.server.port}/ws","region_name":"us","jwt_token":"jwt-inv-2","expired_time":3600}}"""
                )
            )
            assertTrue(
                h.controller.submitCredentials(
                    AuthCredentials("+1", "pilot-466@example.invalid", "SecretPass1!".toCharArray())
                ) is AuthResult.Success
            )
            h.server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{"code":1,"data":{"thing_list":[{"thing_name":"laser_target_01","sub_type":"xs-x8-eu","thing_nickname":"LivingLaser","is_admin":true}]}}"""
                )
            )
            val summary2 = h.controller.fetchAndValidateTargetInventory()
            assertEquals("LivingLaser", summary2?.nickname)
            assertEquals(4, h.server.requestCount)

            // Second inventory query in same run must fail budget with 0 HTTP calls
            assertNull(h.controller.fetchAndValidateTargetInventory())
            assertEquals(4, h.server.requestCount)
            assertEquals(PilotAbortReason.BudgetExhausted, h.controller.lastAbortReason.value)
            assertNull(h.controller.targetInventorySummary.value)

            // Physical robot command guard rejects and triggers fail-closed cleanup
            val ctx3 = buildContext("FCT004C-466-CMD-GUARD", h.originHttp, h.server.port)
            assertTrue(h.controller.activatePilot(ctx3) is GateActivationResult.Activated)
            assertTrue(h.controller.dispatchPhysicalCommandInPilot(RobotCommand.CLEAN) is CommandResult.Rejected)
            testScheduler.runCurrent()
            assertFalse(h.gate.isAuthorized)
            assertEquals(PilotAbortReason.UnexpectedOutboundCommandAttempt, h.controller.lastAbortReason.value)

            h.controller.close()
            h.wsDelegate.close()
        } finally {
            h.server.shutdown()
        }
    }

    @Test
    fun ac466_missingMismatchedUnsupportedDuplicateAndMalformedTargetsFailClosedWithCleanup() = runTest {
        val h = createHarness(testScheduler)
        try {
            data class FailureScenario(
                val authId: String,
                val responseBody: String,
                val expectedAbort: PilotAbortReason
            )

            val scenarios = listOf(
                FailureScenario(
                    authId = "FCT004C-466-EMPTY",
                    responseBody = """{"code":1,"data":{"thing_list":[]}}""",
                    expectedAbort = PilotAbortReason.TargetValidationFailed
                ),
                FailureScenario(
                    authId = "FCT004C-466-MISMATCH",
                    responseBody = """{"code":1,"data":{"thing_list":[{"thing_name":"laser_wrong","sub_type":"xs-x8-eu","thing_nickname":"Wrong","is_admin":true}]}}""",
                    expectedAbort = PilotAbortReason.TargetValidationFailed
                ),
                FailureScenario(
                    authId = "FCT004C-466-UNSUPPORTED-GYRO",
                    responseBody = """{"code":1,"data":{"thing_list":[{"thing_name":"laser_target_01","sub_type":"q1-gyro","thing_nickname":"GyroAsLaser","is_admin":true}]}}""",
                    expectedAbort = PilotAbortReason.TargetValidationFailed
                ),
                FailureScenario(
                    authId = "FCT004C-466-DUPLICATE",
                    responseBody = """{"code":1,"data":{"thing_list":[{"thing_name":"laser_target_01","sub_type":"xs-x8-eu","thing_nickname":"A","is_admin":true},{"thing_name":"laser_target_01","sub_type":"xs-x8-eu","thing_nickname":"B","is_admin":true}]}}""",
                    expectedAbort = PilotAbortReason.TargetValidationFailed
                ),
                FailureScenario(
                    authId = "FCT004C-466-MALFORMED",
                    responseBody = """{"code":1,"data":{"thing_list":[{"sub_type":"xs-x8-eu"}]}}""",
                    expectedAbort = PilotAbortReason.ProtocolMismatchAbort
                )
            )

            for (scenario in scenarios) {
                val ctx = buildContext(scenario.authId, h.originHttp, h.server.port)
                assertTrue(h.controller.activatePilot(ctx) is GateActivationResult.Activated)
                h.server.enqueue(
                    MockResponse().setResponseCode(200).setBody(
                        """{"code":1,"data":{"api_url":"${h.originHttp}/api","wss_url":"ws://127.0.0.1:${h.server.port}/ws","region_name":"us","jwt_token":"jwt-fail","expired_time":3600}}"""
                    )
                )
                assertTrue(
                    h.controller.submitCredentials(
                        AuthCredentials("+1", "pilot-466@example.invalid", "SecretPass1!".toCharArray())
                    ) is AuthResult.Success
                )
                h.server.enqueue(MockResponse().setResponseCode(200).setBody(scenario.responseBody))

                val result = h.controller.fetchAndValidateTargetInventory()
                assertNull("Scenario ${scenario.authId} must return null", result)
                assertNull(h.controller.targetInventorySummary.value)
                assertFalse("Gate must be revoked on ${scenario.authId}", h.gate.isAuthorized)
                assertEquals(PilotModeState.OfflineDefault, h.controller.pilotModeState.value)
                assertEquals(scenario.expectedAbort, h.controller.lastAbortReason.value)
                assertEquals(SessionState.SignedOut, h.coordinator.sessionState.value)
                assertTrue(h.tokenStore.load() is TokenLoadResult.Empty)
                assertTrue(h.controller.connectionState.value is ConnectionState.Disconnected)
            }

            // Calling fetchAndValidateTargetInventory before login sends 0 inventory requests & fails closed
            val reqBeforeUnauth = h.server.requestCount
            val unauthCtx = buildContext("FCT004C-466-PRELOGIN", h.originHttp, h.server.port)
            assertTrue(h.controller.activatePilot(unauthCtx) is GateActivationResult.Activated)
            assertNull(h.controller.fetchAndValidateTargetInventory())
            assertEquals(reqBeforeUnauth, h.server.requestCount)
            assertFalse(h.gate.isAuthorized)
            assertEquals(PilotModeState.OfflineDefault, h.controller.pilotModeState.value)

            h.controller.close()
            h.wsDelegate.close()
        } finally {
            h.server.shutdown()
        }
    }
}
