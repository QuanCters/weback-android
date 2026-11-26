package com.weback.robot.app.pilot

import com.weback.robot.app.session.DeviceInventoryRepository
import com.weback.robot.app.session.SessionCoordinator
import com.weback.robot.core.AuthMonotonicClock
import com.weback.robot.core.BootSessionTimeProvider
import com.weback.robot.core.BootTimeSnapshot
import com.weback.robot.core.DefaultDispatcherProvider
import com.weback.robot.domain.model.AuthCredentials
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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * TEST-PILOT-468 (REQ-PILOT-467 / AC-467.2):
 * Verifies AuthMonotonicClock 15-minute deadline expiry, active call cancellation,
 * buffer/origin/token cleanup, explicit storage failure reporting, late-callback rejection,
 * and return to OFFLINE_DEFAULT without claiming remote bearer token revocation.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class Fct004CExpiryAndTeardownTest {

    private val runtimeIdentity = ExpectedCandidateIdentity(
        candidateCommitSha = "ed8b8c584fd45d9750be33945579ecbbbd93be20",
        applicationId = "com.weback.robot.pilot",
        versionName = "0.1.0-alpha",
        apkSha256 = "e".repeat(64)
    )

    private fun buildContext(
        authId: String,
        originHttp: String,
        port: Int,
        nowMs: Long,
        windowMs: Long = PilotRequestBudgets.MAX_FCT004C_OBSERVATION_WINDOW_MS
    ): PilotAuthorizationContext {
        val budgets = PilotRequestBudgets.zeroWebSocketPilot(observationWindowMs = windowMs)
        return PilotAuthorizationContext(
            authorizationId = authId,
            candidateIdentity = runtimeIdentity,
            accountScope = PilotAccountScope(
                scopeType = PilotAccountScopeType.DEDICATED_ISOLATED_TEST_ACCOUNT,
                regionCallingCode = "+1",
                authorizedAccountAlias = "p***@example.invalid",
                authorizedAccountIdentifier = "pilot-468@example.invalid"
            ),
            targetDevice = PilotTargetDevice("LaserSlam", "laser_target_01", "LASER_468"),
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
            observationDeadlineElapsedMs = nowMs + windowMs,
            externalApproval = PilotExternalApproval("PO-Human", "Lead-Human", "REF-$authId"),
            environment = PilotEnvironment.LIVE_PILOT
        )
    }

    @Test
    fun ac467_2_monotonicFifteenMinuteDeadlineTriggersTeardownAndDeepSleepEnforcesExpiry() = runTest {
        val server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        try {
            var nowMs = 10_000L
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
                PilotEndpointConfig(
                    originHttp,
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
                RegionEndpointRouter(globalOverrideUrl = "$originHttp/prod/oauth"),
                loopbackPolicy, authClock, dispatchers = dispatchers, baseClient = pilotClient,
                pilotEndpointTrustPolicy = pilotTrust, admissionGate = gate
            )
            val pilotInv = PilotCapabilityRestrictedInventoryGateway(
                OkHttpDeviceInventoryGateway(loopbackPolicy, authClock, dispatchers, client = pilotClient),
                admissionGate = gate, authClock = authClock, pilotEndpointTrustPolicy = pilotTrust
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

            // 1. Virtual clock advances to 900_000ms (15 min) deadline -> automatic teardown
            val ctx1 = buildContext("FCT004C-468-15M", originHttp, server.port, nowMs = nowMs)
            assertTrue(controller.activatePilot(ctx1) is GateActivationResult.Activated)

            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{"code":1,"data":{"api_url":"$originHttp/api","wss_url":"ws://127.0.0.1:${server.port}/ws","region_name":"us","jwt_token":"jwt-15m","expired_time":3600}}"""
                )
            )
            assertTrue(
                controller.submitCredentials(
                    AuthCredentials("+1", "pilot-468@example.invalid", "SecretPass1!".toCharArray())
                ) is AuthResult.Success
            )
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{"code":1,"data":{"thing_list":[{"thing_name":"laser_target_01","sub_type":"xs-x8-eu","thing_nickname":"Target15M","is_admin":true}]}}"""
                )
            )
            assertNotNull(controller.fetchAndValidateTargetInventory())
            assertNotNull(controller.targetInventorySummary.value)

            nowMs += PilotRequestBudgets.MAX_FCT004C_OBSERVATION_WINDOW_MS
            advanceTimeBy(PilotRequestBudgets.MAX_FCT004C_OBSERVATION_WINDOW_MS)
            runCurrent()

            assertFalse(gate.isAuthorized)
            assertEquals(PilotModeState.OfflineDefault, controller.pilotModeState.value)
            assertNull(controller.targetInventorySummary.value)
            assertEquals(PilotAbortReason.ObservationWindowExpired, controller.lastAbortReason.value)
            assertEquals(SessionState.SignedOut, coordinator.sessionState.value)
            assertTrue(tokenStore.load() is TokenLoadResult.Empty)
            val disc = controller.lastDisconnectResult.value
            assertNotNull(disc)
            assertTrue(disc!!.networkRevokedImmediately)
            assertTrue(disc.storageCleared)
            assertTrue(disc.restoredOfflineSimulator)
            assertFalse("Must never claim server-side bearer token revocation", disc.serverSideTokenRevocationClaimed)

            // 2. Simulated deep sleep (monotonic clock jumps past deadline without coroutine delay) -> enforceDeadlineIfExpired()
            nowMs = 1_000_000L
            val ctx2 = buildContext("FCT004C-468-SLEEP", originHttp, server.port, nowMs = nowMs, windowMs = 60_000L)
            assertTrue(controller.activatePilot(ctx2) is GateActivationResult.Activated)
            nowMs += 60_000L
            assertTrue(controller.enforceDeadlineIfExpired())
            assertFalse(gate.isAuthorized)
            assertEquals(PilotModeState.OfflineDefault, controller.pilotModeState.value)
            assertEquals(PilotAbortReason.ObservationWindowExpired, controller.lastAbortReason.value)

            controller.close()
            wsDelegate.close()
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun ac467_2_explicitStorageFailureReportingCancelsCallsAndBlocksReactivationUntilCleared() = runBlocking {
        val server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        try {
            val nowMs = 10_000L
            val authClock = AuthMonotonicClock { nowMs }
            val timeProvider = BootSessionTimeProvider { BootTimeSnapshot("boot_1", nowMs, 1_700_000_000_000L) }
            val dispatchers = DefaultDispatcherProvider()
            val originHttp = "http://127.0.0.1:${server.port}"
            val loopbackPolicy = TestLoopbackTrustPolicy(
                setOf(
                    UriValidator.NormalizedOrigin("http", "127.0.0.1", server.port),
                    UriValidator.NormalizedOrigin("ws", "127.0.0.1", server.port)
                )
            )
            var failClear = true
            val clearBarrier = CompletableDeferred<Unit>()
            val clearRelease = CompletableDeferred<Unit>()
            val tokenStore = object : TokenStore {
                override suspend fun save(record: PersistedSessionRecord) = TokenSaveResult.Success
                override suspend fun load() = TokenLoadResult.Empty
                override suspend fun clear(): TokenClearResult {
                    if (failClear) {
                        clearBarrier.complete(Unit)
                        clearRelease.await()
                        return TokenClearResult.Failure("KEYSTORE_WIPE_FAILED")
                    }
                    return TokenClearResult.Success
                }
            }
            val gate = PilotAuthorizationGate(
                allowedAuthOrigins = setOf(originHttp),
                clock = PilotClock { authClock.elapsedRealtimeMs() }
            )
            val pilotTrust = AuthorizedPilotEndpointTrustPolicy(
                PilotEndpointConfig(
                    originHttp,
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
                RegionEndpointRouter(globalOverrideUrl = "$originHttp/prod/oauth"),
                loopbackPolicy, authClock, dispatchers = dispatchers, baseClient = pilotClient,
                pilotEndpointTrustPolicy = pilotTrust, admissionGate = gate
            )
            val pilotInv = PilotCapabilityRestrictedInventoryGateway(
                OkHttpDeviceInventoryGateway(loopbackPolicy, authClock, dispatchers, client = pilotClient),
                admissionGate = gate, authClock = authClock, pilotEndpointTrustPolicy = pilotTrust
            )
            val coordinator = SessionCoordinator(pilotAuth, tokenStore, timeProvider)
            val invRepo = DeviceInventoryRepository(coordinator, pilotInv)
            val wsDelegate = OkHttpWebSocketTransport(loopbackPolicy, authClock, dispatchers, ConnectionConfig(), client = pilotClient)
            val controllerScope = CoroutineScope(SupervisorJob() + dispatchers.default)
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
                scope = controllerScope,
                ownsScope = true
            )

            // 1. Storage clear failure reported explicitly & blocks reactivation until resolved
            assertTrue(
                controller.activatePilot(buildContext("FCT004C-468-STORAGE-1", originHttp, server.port, nowMs)) is GateActivationResult.Activated
            )
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{"code":1,"data":{"api_url":"$originHttp/api","wss_url":"ws://127.0.0.1:${server.port}/ws","region_name":"us","jwt_token":"jwt-storage","expired_time":3600}}"""
                )
            )
            assertTrue(
                controller.submitCredentials(
                    AuthCredentials("+1", "pilot-468@example.invalid", "SecretPass1!".toCharArray())
                ) is AuthResult.Success
            )

            val disconnectJob = async(dispatchers.default) {
                controller.emergencyDisconnectAndWipe(PilotAbortReason.UserEmergencyDisconnect)
            }
            clearBarrier.await()
            assertFalse(gate.isAuthorized)
            assertEquals(PilotModeState.OfflineDefault, controller.pilotModeState.value)

            clearRelease.complete(Unit)
            val discRes = disconnectJob.await()
            assertTrue(discRes.networkRevokedImmediately)
            assertFalse(discRes.storageCleared)
            assertEquals("KEYSTORE_WIPE_FAILED", discRes.incompleteStorageReason)
            assertFalse(discRes.serverSideTokenRevocationClaimed)
            assertTrue(
                controller.activatePilot(buildContext("FCT004C-468-STORAGE-BLOCKED", originHttp, server.port, nowMs))
                    is GateActivationResult.Rejected
            )

            val report = controller.exportSanitizedReport(emptyList())
            assertTrue(report.contains("storage_cleared=false"))
            assertTrue(report.contains("incomplete_storage_reason=KEYSTORE_WIPE_FAILED"))
            assertTrue(report.contains("server_side_token_revocation_claimed=false"))

            // Retry once storage clear succeeds
            failClear = false
            val retryDisc = controller.emergencyDisconnectAndWipe(PilotAbortReason.UserEmergencyDisconnect)
            assertTrue(retryDisc.storageCleared)
            assertNull(retryDisc.incompleteStorageReason)

            // 2. Late inventory callback from revoked Run 1 MUST NOT overwrite or tear down Run 2
            val run1InvArrived = CountDownLatch(1)
            val reqCounter = AtomicInteger(0)
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    return when (reqCounter.incrementAndGet()) {
                        1 -> MockResponse().setResponseCode(200).setBody(
                            """{"code":1,"data":{"api_url":"$originHttp/api","wss_url":"ws://127.0.0.1:${server.port}/ws","region_name":"us","jwt_token":"jwt-r1","expired_time":3600}}"""
                        )
                        2 -> {
                            run1InvArrived.countDown()
                            Thread.sleep(400)
                            MockResponse().setResponseCode(200).setBody(
                                """{"code":1,"data":{"thing_list":[{"thing_name":"laser_target_01","sub_type":"xs-x8-eu","thing_nickname":"StaleRun1","is_admin":true}]}}"""
                            )
                        }
                        3 -> MockResponse().setResponseCode(200).setBody(
                            """{"code":1,"data":{"api_url":"$originHttp/api","wss_url":"ws://127.0.0.1:${server.port}/ws","region_name":"us","jwt_token":"jwt-r2","expired_time":3600}}"""
                        )
                        else -> MockResponse().setResponseCode(200).setBody(
                            """{"code":1,"data":{"thing_list":[{"thing_name":"laser_target_01","sub_type":"xs-x8-eu","thing_nickname":"FreshRun2","is_admin":true}]}}"""
                        )
                    }
                }
            }

            assertTrue(
                controller.activatePilot(buildContext("FCT004C-468-RUN1", originHttp, server.port, nowMs)) is GateActivationResult.Activated
            )
            val run1Gen = gate.currentGeneration()
            assertTrue(
                controller.submitCredentials(
                    AuthCredentials("+1", "pilot-468@example.invalid", "SecretPass1!".toCharArray())
                ) is AuthResult.Success
            )
            val lateRun1Inv = async(dispatchers.default) {
                controller.fetchAndValidateTargetInventory()
            }
            assertTrue(run1InvArrived.await(2, TimeUnit.SECONDS))
            controller.emergencyDisconnectAndWipe(PilotAbortReason.UserEmergencyDisconnect, expectedGeneration = run1Gen)

            assertTrue(
                controller.activatePilot(buildContext("FCT004C-468-RUN2", originHttp, server.port, nowMs)) is GateActivationResult.Activated
            )
            assertTrue(
                controller.submitCredentials(
                    AuthCredentials("+1", "pilot-468@example.invalid", "SecretPass1!".toCharArray())
                ) is AuthResult.Success
            )
            val run2Summary = controller.fetchAndValidateTargetInventory()
            assertEquals("FreshRun2", run2Summary?.nickname)

            // Wait for late Run 1 inventory job -> must return null and leave Run 2 intact
            assertNull(lateRun1Inv.await())
            assertEquals("FreshRun2", controller.targetInventorySummary.value?.nickname)
            assertTrue(gate.isAuthorized)
            assertTrue(coordinator.sessionState.value is SessionState.Authenticated)

            // Stale expectedGeneration disconnect must be ignored
            controller.emergencyDisconnectAndWipe(PilotAbortReason.ObservationWindowExpired, expectedGeneration = run1Gen)
            assertTrue(gate.isAuthorized)
            assertEquals("FreshRun2", controller.targetInventorySummary.value?.nickname)

            controller.close()
            wsDelegate.close()
        } finally {
            server.shutdown()
        }
    }
}
