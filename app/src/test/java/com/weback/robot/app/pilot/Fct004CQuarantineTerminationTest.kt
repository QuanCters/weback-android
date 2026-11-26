package com.weback.robot.app.pilot

import com.weback.robot.app.session.DeviceInventoryRepository
import com.weback.robot.app.session.SessionCoordinator
import com.weback.robot.core.AuthMonotonicClock
import com.weback.robot.core.BootSessionTimeProvider
import com.weback.robot.core.BootTimeSnapshot
import com.weback.robot.domain.model.AccountRegionType
import com.weback.robot.domain.model.AuthCredentials
import com.weback.robot.domain.model.AuthFailureReason
import com.weback.robot.domain.model.AuthResult
import com.weback.robot.domain.model.PersistedSessionRecord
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
import com.weback.robot.protocol.auth.RegionResolution
import com.weback.robot.protocol.inventory.OkHttpDeviceInventoryGateway
import com.weback.robot.protocol.pilot.PilotCapabilityRestrictedAuthGateway
import com.weback.robot.protocol.pilot.PilotCapabilityRestrictedInventoryGateway
import com.weback.robot.protocol.ws.ConnectionConfig
import com.weback.robot.protocol.ws.OkHttpWebSocketTransport
import com.weback.robot.security.AuthorizedPilotEndpointTrustPolicy
import com.weback.robot.security.DynamicOriginConfirmationResult
import com.weback.robot.security.EndpointTrustDecision
import com.weback.robot.security.OriginProvenanceResult
import com.weback.robot.security.OriginProvenanceVerifier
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
import java.net.Proxy

/**
 * TEST-PILOT-465 (REQ-PILOT-465 / AC-465.1, AC-465.2):
 * Verifies `/prod/oauth` region routing + TLS hygiene and conservative quarantine termination
 * in FCT-004C zero-WebSocket live pilot mode.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class Fct004CQuarantineTerminationTest {

    private val runtimeIdentity = ExpectedCandidateIdentity(
        candidateCommitSha = "ed8b8c584fd45d9750be33945579ecbbbd93be20",
        applicationId = "com.weback.robot.pilot",
        versionName = "0.1.0-alpha",
        apkSha256 = "c".repeat(64)
    )

    private fun buildZeroWsContext(
        authId: String,
        originHttp: String,
        pinnedApiOrigin: String? = null,
        pinnedWssOrigin: String? = null,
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
                authorizedAccountIdentifier = "pilot-465@example.invalid"
            ),
            targetDevice = PilotTargetDevice("LaserSlam", "laser_target_01", "LASER_465"),
            permittedOperations = setOf(
                PilotOperation.LOGIN,
                PilotOperation.USER_THING_LIST_GET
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
            budgets = budgets,
            authorizedAtElapsedMs = nowMs,
            observationDeadlineElapsedMs = nowMs + budgets.observationWindowMs,
            externalApproval = PilotExternalApproval("PO-Human", "Lead-Human", "REF-$authId"),
            environment = PilotEnvironment.LIVE_PILOT
        )
    }

    @Test
    fun ac465_1_canonicalRegionRoutingAndTlsHygieneDenyCleartextAndRedirects() {
        val router = RegionEndpointRouter()
        val cn1 = router.resolve("+86") as RegionResolution.Resolved
        val cn2 = router.resolve("0086") as RegionResolution.Resolved
        val global = router.resolve("+1") as RegionResolution.Resolved
        assertEquals(AccountRegionType.CN, cn1.regionType)
        assertEquals("https://user.grit-cloud.cn/prod/oauth", cn1.endpointUrl)
        assertEquals(AccountRegionType.CN, cn2.regionType)
        assertEquals("https://user.grit-cloud.cn/prod/oauth", cn2.endpointUrl)
        assertEquals(AccountRegionType.GLOBAL, global.regionType)
        assertEquals("https://user.grit-cloud.com/prod/oauth", global.endpointUrl)

        val prodTrust = AuthorizedPilotEndpointTrustPolicy(
            PilotEndpointConfig(approvedAuthOrigin = "https://user.grit-cloud.com:443")
        )
        assertTrue(prodTrust.authorizeAuthEndpoint("https://user.grit-cloud.com/prod/oauth") is EndpointTrustDecision.Trusted)
        assertTrue(prodTrust.authorizeAuthEndpoint("http://user.grit-cloud.com/prod/oauth") is EndpointTrustDecision.Untrusted)
        assertTrue(prodTrust.authorizeAuthEndpoint("https://user.grit-cloud.com/other") is EndpointTrustDecision.Untrusted)

        val client = PilotClientFactory.buildPilotOkHttpClient(prodTrust)
        assertFalse(client.followRedirects)
        assertFalse(client.followSslRedirects)
        assertFalse(client.retryOnConnectionFailure)
        assertEquals(Proxy.NO_PROXY, client.proxy)
    }

    @Test
    fun ac465_2_unknownDynamicOriginsQuarantineTerminatesRunWithZeroTokenWritesAndRequiresNewAuth() = runTest {
        val server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        try {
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
            var saveCount = 0
            var clearCount = 0
            var persisted: PersistedSessionRecord? = null
            val tokenStore = object : TokenStore {
                override suspend fun save(record: PersistedSessionRecord): TokenSaveResult {
                    saveCount++
                    persisted = record
                    return TokenSaveResult.Success
                }

                override suspend fun load(): TokenLoadResult =
                    persisted?.let { TokenLoadResult.Loaded(it) } ?: TokenLoadResult.Empty

                override suspend fun clear(): TokenClearResult {
                    clearCount++
                    persisted = null
                    return TokenClearResult.Success
                }
            }

            val gate = PilotAuthorizationGate(
                allowedAuthOrigins = setOf(originHttp),
                clock = PilotClock { authClock.elapsedRealtimeMs() }
            )
            val pilotTrust = AuthorizedPilotEndpointTrustPolicy(
                endpointConfig = PilotEndpointConfig(approvedAuthOrigin = originHttp),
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
                activeCallRegistry = activeCalls,
                scope = backgroundScope
            )

            // 1. Activate zero-WS FCT-004C context WITHOUT pre-approved dynamic origins
            val quarantinedCtx = buildZeroWsContext(
                authId = "FCT004C-465-QUARANTINE-1",
                originHttp = originHttp,
                pinnedApiOrigin = null,
                pinnedWssOrigin = null,
                nowMs = nowMs
            )
            assertTrue(controller.activatePilot(quarantinedCtx) is GateActivationResult.Activated)

            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{"code":1,"data":{"api_url":"https://dyn-api.example.invalid/api","wss_url":"wss://dyn-wss.example.invalid/ws","region_name":"us","jwt_token":"jwt-untrusted-secret-465","expired_time":3600}}"""
                )
            )
            val authRes = controller.submitCredentials(
                AuthCredentials("+1", "pilot-465@example.invalid", "SecretPass1!".toCharArray())
            )
            assertTrue(authRes is AuthResult.Failure)
            assertEquals(AuthFailureReason.UntrustedEndpoint, (authRes as AuthResult.Failure).reason)

            // Zero TokenStore writes, zero inventory requests, zero auto-retries
            assertEquals("Quarantined auth must produce 0 TokenStore writes", 0, saveCount)
            assertTrue(tokenStore.load() is TokenLoadResult.Empty)
            assertEquals("Quarantined auth must make only 1 HTTP request (login only)", 1, server.requestCount)
            assertEquals(SessionState.SignedOut, coordinator.sessionState.value)

            // Authorization revoked and reset to OFFLINE_DEFAULT with sanitized ObservedOriginSummary retained
            assertFalse("Gate must be revoked on quarantine termination", gate.isAuthorized)
            assertEquals(PilotModeState.OfflineDefault, controller.pilotModeState.value)
            assertEquals(PilotAbortReason.UntrustedOriginRejected, controller.lastAbortReason.value)
            val observed = controller.lastQuarantinedObservation.value
            assertNotNull("Sanitized ObservedOriginSummary must be retained", observed)
            assertEquals("https://dyn-api.example.invalid:443", observed!!.apiOrigin)
            assertEquals("wss://dyn-wss.example.invalid:443", observed.wssOrigin)
            assertFalse(observed.provenanceVerified)
            assertNull(controller.targetInventorySummary.value)

            val report = controller.exportSanitizedReport(listOf("quarantine check"))
            assertTrue(report.contains("https://dyn-api.example.invalid:443"))
            assertTrue(report.contains("wss://dyn-wss.example.invalid:443"))
            assertTrue(report.contains("UNTRUSTED_ORIGIN_REJECTED"))
            assertFalse(report.contains("jwt-untrusted-secret-465"))
            assertFalse(report.contains("pilot-465@example.invalid"))
            assertFalse(report.contains("laser_target_01"))

            // UI confirmation cannot bypass quarantine or act as provenance proof
            val confirmRes = controller.confirmQuarantinedOrigins(
                apiUrl = "https://dyn-api.example.invalid:443",
                wssUrl = "wss://dyn-wss.example.invalid:443",
                humanConfirmed = true,
                provenanceVerifier = OriginProvenanceVerifier { _, _ -> OriginProvenanceResult.Verified("UI_OVERRIDE") }
            )
            assertTrue(confirmRes is DynamicOriginConfirmationResult.Rejected)

            // Later login/inventory attempts fail closed with 0 HTTP calls, and replaying old authId is rejected
            val retryLogin = controller.submitCredentials(
                AuthCredentials("+1", "pilot-465@example.invalid", "SecretPass1!".toCharArray())
            )
            assertTrue(retryLogin is AuthResult.Failure)
            assertNull(controller.fetchAndValidateTargetInventory())
            assertEquals("Post-quarantine calls must send 0 HTTP requests", 1, server.requestCount)
            assertTrue(controller.activatePilot(quarantinedCtx) is GateActivationResult.Rejected)

            // 2. A separate newly approved authorization with pre-approved pinned origins succeeds cleanly
            val preApprovedCtx = buildZeroWsContext(
                authId = "FCT004C-465-APPROVED-2",
                originHttp = originHttp,
                pinnedApiOrigin = "https://127.0.0.1:${server.port}",
                pinnedWssOrigin = "wss://127.0.0.1:${server.port}",
                nowMs = nowMs
            )
            assertTrue(controller.activatePilot(preApprovedCtx) is GateActivationResult.Activated)
            assertNull("New activation clears prior quarantine observation", controller.lastQuarantinedObservation.value)

            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{"code":1,"data":{"api_url":"$originHttp/api","wss_url":"ws://127.0.0.1:${server.port}/ws","region_name":"us","jwt_token":"jwt-approved-2","expired_time":3600}}"""
                )
            )
            val okLogin = controller.submitCredentials(
                AuthCredentials("+1", "pilot-465@example.invalid", "SecretPass1!".toCharArray())
            )
            assertTrue("Expected approved run to succeed, got $okLogin", okLogin is AuthResult.Success)
            assertEquals(1, saveCount)
            assertEquals(2, server.requestCount)

            wsDelegate.close()
        } finally {
            server.shutdown()
        }
    }
}
