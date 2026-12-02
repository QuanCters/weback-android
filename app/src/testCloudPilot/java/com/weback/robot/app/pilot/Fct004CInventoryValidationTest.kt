package com.weback.robot.app.pilot

import com.weback.robot.app.session.DeviceInventoryRepository
import com.weback.robot.app.session.SessionCoordinator
import com.weback.robot.core.AuthMonotonicClock
import com.weback.robot.core.BootSessionTimeProvider
import com.weback.robot.core.BootTimeSnapshot
import com.weback.robot.domain.model.AuthCredentials
import com.weback.robot.domain.model.AuthResult
import com.weback.robot.domain.model.CommandRejectionReason
import com.weback.robot.domain.model.CommandResult
import com.weback.robot.domain.model.RobotCommand
import com.weback.robot.domain.model.RobotState
import com.weback.robot.domain.model.RobotMode
import com.weback.robot.domain.model.ControlCompatibility
import com.weback.robot.domain.model.PersistedSessionRecord
import com.weback.robot.domain.model.InventoryState
import com.weback.robot.domain.model.SessionCredentials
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
import com.weback.robot.domain.pilot.PilotExternalApproval
import com.weback.robot.domain.pilot.PilotModeState
import com.weback.robot.domain.pilot.PilotOperation
import com.weback.robot.domain.pilot.PilotRequestBudgets
import com.weback.robot.domain.pilot.PilotTargetDevice
import com.weback.robot.protocol.SimulatorRobotTransport
import com.weback.robot.protocol.RobotTransport
import com.weback.robot.protocol.auth.RegionEndpointRouter
import com.weback.robot.protocol.inventory.DeviceInventoryGateway
import com.weback.robot.protocol.inventory.InventoryFetchResult
import com.weback.robot.protocol.inventory.OkHttpDeviceInventoryGateway
import com.weback.robot.protocol.pilot.PilotCapabilityRestrictedAuthGateway
import com.weback.robot.protocol.pilot.PilotCapabilityRestrictedInventoryGateway
import com.weback.robot.protocol.pilot.PilotReadOnlyWebSocketTransport
import com.weback.robot.protocol.ws.ConnectionConfig
import com.weback.robot.protocol.ws.OkHttpWebSocketTransport
import com.weback.robot.security.DiagnosticEvent
import com.weback.robot.security.DiagnosticLogger
import com.weback.robot.security.NoOpDiagnosticLogger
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
class Fct004CInventoryValidationTest {

    @Test
    fun movementWithoutPilotAuthorizationIsRejectedWithoutAnyOutboundRequest() = runTest {
        val server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        try {
            val sends = AtomicInteger()
            val recorder = object : RobotTransport {
                override val robotState = MutableStateFlow(RobotState())
                override suspend fun sendCommand(command: RobotCommand): CommandResult {
                    sends.incrementAndGet()
                    return CommandResult.Rejected(CommandRejectionReason.TRANSPORT_REJECTED, "fixture")
                }
            }
            val (controller, gate, _) = setupHarness(
                server, 10_000L, backgroundScope, testScheduler, simulatorTransport = recorder
            )
            try {
                assertFalse(gate.isAuthorized)
                for (command in listOf(RobotCommand.CLEAN, RobotCommand.DOCK, RobotCommand.RESUME)) {
                    val result = controller.dispatchPhysicalCommandInPilot(command)
                    assertTrue(result is CommandResult.Rejected)
                    assertEquals(CommandRejectionReason.TRANSPORT_REJECTED, (result as CommandResult.Rejected).reason)
                    testScheduler.runCurrent()
                    assertEquals("Simulator sends after rejected $command", 0, sends.get())
                    assertEquals(0, server.requestCount)
                    assertEquals(PilotModeState.OfflineDefault, controller.pilotModeState.value)
                }
            } finally {
                controller.close()
            }
        } finally {
            server.shutdown()
        }
    }

    @Test fun unknownCapabilityCannotDispatchMovement() =
        assertNoMovementAfterInventory(subtype = "unknown-fixture", inventoryAccepted = false)

    @Test fun wrongDeviceCannotDispatchMovement() =
        assertNoMovementAfterInventory(thing = "other_laser", inventoryAccepted = false)

    @Test fun expiredTargetAuthorizationCannotDispatchMovement() =
        assertNoMovementAfterInventory(expire = true)

    @Test fun validReadOnlyTargetCannotDispatchMovement() = assertNoMovementAfterInventory()

    @Test fun activeAuthorizationWithChangedSelectionCannotDispatchMovement() =
        assertNoMovementAfterInventory(changeSelection = true)

    private fun assertNoMovementAfterInventory(
        thing: String = "laser_target_01",
        subtype: String = "xs-x8-eu",
        inventoryAccepted: Boolean = true,
        expire: Boolean = false,
        changeSelection: Boolean = false
    ) = runTest {
        val server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        val sends = AtomicInteger()
        val recorder = object : RobotTransport {
            override val robotState = MutableStateFlow(RobotState())
            override suspend fun sendCommand(command: RobotCommand): CommandResult {
                sends.incrementAndGet()
                return CommandResult.Rejected(CommandRejectionReason.TRANSPORT_REJECTED, "fixture")
            }
        }
        val start = 10_000L
        val clock = AuthMonotonicClock { start + testScheduler.currentTime }
        val pilotAttempts = AtomicInteger()
        val logger = object : DiagnosticLogger {
            override fun log(event: DiagnosticEvent) {
                if (event.category == "PILOT_OUTBOUND_BLOCKED") pilotAttempts.incrementAndGet()
            }
        }
        lateinit var repository: DeviceInventoryRepository
        val (controller, gate, coordinator) = setupHarness(server, start, backgroundScope, testScheduler,
            authClock = clock, simulatorTransport = recorder, controllerLogger = logger) { session, gateway ->
            DeviceInventoryRepository(session, gateway).also { repository = it }
        }
        try {
            val ctx = strictContext("WB012-FIXTURE", server.port, start)
            assertTrue(controller.activatePilot(ctx) is GateActivationResult.Activated)
            val host = "127.0.0.1:${server.port}"
            server.enqueue(MockResponse().setBody(
                """{"code":1,"data":{"api_url":"http://$host/api","wss_url":"ws://$host/ws","region_name":"us","jwt_token":"fixture","expired_time":3600}}"""))
            val login = controller.submitCredentials(AuthCredentials("+1", "pilot@test.invalid", "Secret1!".toCharArray()))
            assertTrue(login is AuthResult.Success)
            val otherItem = if (changeSelection) {
                """,{"thing_name":"second_fixture","sub_type":"xs-x8-eu","is_admin":true}"""
            } else ""
            server.enqueue(MockResponse().setBody(
                """{"code":1,"data":{"thing_list":[{"thing_name":"$thing","sub_type":"$subtype","thing_nickname":"Fixture","is_admin":true}$otherItem]}}"""))
            val inventory = controller.fetchAndValidateTargetInventory()
            assertEquals(inventoryAccepted, inventory != null)
            testScheduler.runCurrent()
            assertEquals(inventoryAccepted, gate.isAuthorized)
            val epoch = coordinator.currentEpoch()
            if (inventoryAccepted) {
                assertNotNull(repository.selectDevice(thing, epoch))
                assertEquals(thing, controller.selectedDevice.value?.thingName)
                assertEquals(thing, gate.currentContext?.targetDevice?.expectedTargetThingName)
            }
            if (changeSelection) {
                assertNotNull(repository.selectDevice("second_fixture", epoch))
                assertEquals("second_fixture", controller.selectedDevice.value?.thingName)
                assertEquals(thing, gate.currentContext?.targetDevice?.expectedTargetThingName)
                assertTrue(gate.isAuthorized)
            }
            if (expire) {
                testScheduler.advanceTimeBy(ctx.observationDeadlineElapsedMs - clock.elapsedRealtimeMs() + 1)
                testScheduler.runCurrent()
                assertFalse("Expired target authorization", gate.isAuthorized)
            }
            for (operation in listOf("login", "user_thing_list_get")) {
                val request = requireNotNull(server.takeRequest(1, java.util.concurrent.TimeUnit.SECONDS))
                val body = Json.parseToJsonElement(request.body.readUtf8()).jsonObject
                val payload = if (operation == "login") body.getValue("payload").jsonObject else body
                assertEquals(operation, payload.getValue("opt").jsonPrimitive.content)
                assertNull(request.getHeader("Upgrade"))
            }
            val result = controller.dispatchPhysicalCommandInPilot(RobotCommand.CLEAN)
            assertTrue(result is CommandResult.Rejected)
            testScheduler.runCurrent()
            assertEquals(0, sends.get())
            assertEquals("No outbound call at the pilot boundary", 0, pilotAttempts.get())
            assertEquals(2, server.requestCount)
            val boundary = controller.pilotTelemetryTransport as PilotReadOnlyWebSocketTransport
            assertFalse(boundary.sendOutbound("fixture", coordinator.currentEpoch()))
            assertEquals("Blocked pilot call must reach the recorder", 1, pilotAttempts.get())
            assertEquals(2, server.requestCount)
            // Exercise the same recorder independently to detect a disconnected send counter.
            recorder.sendCommand(RobotCommand.CLEAN)
            assertEquals(1, sends.get())
        } finally {
            controller.close()
            server.shutdown()
        }
    }

    /** WB-010-DEF-01: the user-visible read-only result must preserve missing telemetry fields. */
    @Test
    fun inventoryReportsOnlyValidatedValuesInTheAuthorizedTargetSummary() = runTest {
        data class Case(val status: String, val battery: Int?, val mode: RobotMode?, val error: Int? = null)
        val cases = listOf(
            Case("""{"battery_level":-1,"working_status":"new-mode"}""", null, null),
            Case("""{"battery_level":-37}""", null, null),
            Case("""{"battery_level":null}""", null, null),
            Case("""{}""", null, null),
            Case("""null""", null, null),
            Case("""{"battery_level":1}""", 1, null),
            Case("""{"battery_level":99}""", 99, null),
            Case("""{"battery_level":240}""", null, null),
            Case("""{"battery_level":101}""", null, null),
            Case("""{"working_status":"charging"}""", null, RobotMode.CHARGING),
            Case("""{"battery_level":0}""", 0, null),
            Case("""{"battery_level":100,"working_status":"Pause"}""", 100, RobotMode.PAUSED),
            Case("""{"working_status":"fault","error_info":71}""", null, RobotMode.FAULT, 71),
            Case("""{"battery_level":0,"error_info":0}""", 0, null, 0)
        )
        for ((status, expectedBattery, expectedMode, expectedError) in cases) {
            val server = MockWebServer()
            server.start(InetAddress.getByName("127.0.0.1"), 0)
            try {
                val now = 5000L
                val (controller, _, _) = setupHarness(server, now, backgroundScope, testScheduler)
                val origin = "http://127.0.0.1:${server.port}"
                assertTrue(controller.activatePilot(strictContext("FCT004C-INV-STATUS", server.port, now)) is GateActivationResult.Activated)
                server.enqueue(MockResponse().setBody(
                    """{"code":1,"data":{"api_url":"$origin/api","wss_url":"ws://127.0.0.1:${server.port}/ws","region_name":"us","jwt_token":"fixture","expired_time":3600}}"""
                ))
                assertTrue(controller.submitCredentials(AuthCredentials("+1", "pilot@test.invalid", charArrayOf('x'))) is AuthResult.Success)
                server.enqueue(MockResponse().setBody(
                    """{"code":1,"data":{"thing_list":[
                        {"thing_name":"other","sub_type":"xs-x8-eu","thing_status":{"battery_level":85,"error_info":23}},
                        {"thing_name":"laser_target_01","sub_type":"xs-x8-eu","thing_status":$status}
                    ]}}"""
                ))
                val summary = requireNotNull(controller.fetchAndValidateTargetInventory())
                assertEquals("Battery from $status", expectedBattery, summary.batteryPercentage)
                assertEquals("Mode from $status", expectedMode, summary.mode)
                assertEquals("Error from authorized target $status", expectedError, summary.errorCode)
                assertEquals(2, server.requestCount)
            } finally {
                server.shutdown()
            }
        }
    }

    @Test
    fun receiptRowsKeepTheirAgeUntilPublicationAndClearOnNextAuthorization() = runTest {
        withReceivedInventory { controller, setTime, port, repository ->
            val summary = requireNotNull(controller.fetchAndValidateTargetInventory {
                assertEquals(InventoryState.Empty, repository.refreshInventory())
                setTime(904_999L)
            })
            assertEquals(5_100L, summary.receivedAtElapsedMs)
            assertEquals(899_899L, controller.inventoryReadAgeMs(summary))
            assertEquals(37, summary.batteryPercentage)
            assertEquals("LASER_TARGET_01", summary.thingNameRedacted)
            val verified = controller.pilotModeState.value as PilotModeState.InventoryVerified
            assertEquals(1L, verified.remainingWindowMs)
            assertEquals(summary, verified.targetSummary)
            controller.emergencyDisconnectAndWipe()
            assertEquals(summary, controller.lastTargetInventory.value)
            assertTrue(controller.activatePilot(strictContext("next", port, 904_999L)) is GateActivationResult.Activated)
            assertNull(controller.lastTargetInventory.value)
        }
    }

    @Test
    fun exactDeadlineAndRollbackAtPublicationRejectReceivedSummary() = runTest {
        for (publication in listOf(905_000L, 905_001L, 5_099L, 4_999L)) {
            withReceivedInventory { controller, setTime, _, _ ->
                assertNull(controller.fetchAndValidateTargetInventory { setTime(publication) })
                assertNull(controller.lastTargetInventory.value)
                assertEquals(PilotModeState.OfflineDefault, controller.pilotModeState.value)
                assertEquals(PilotAbortReason.ObservationWindowExpired, controller.lastAbortReason.value)
            }
        }
    }

    @Test
    fun replacementAuthorizationCannotPublishPreviousTarget() = runTest {
        withReceivedInventory { controller, _, port, _ ->
            val result = controller.fetchAndValidateTargetInventory {
                controller.emergencyDisconnectAndWipe()
                val next = strictContext("replacement", port, 5_200L).copy(
                    targetDevice = PilotTargetDevice("LaserSlam", "different_target", "DIFFERENT")
                )
                assertTrue(controller.activatePilot(next) is GateActivationResult.Activated)
            }
            assertNull(result)
            assertNull(controller.lastTargetInventory.value)
            assertEquals("replacement", (controller.pilotModeState.value as PilotModeState.AuthorizedReady).authorizationId)
        }
    }

    @Test
    fun unscopedEmergencyWipeClaimsTheAuthorizationPresentAtRevocation() = runTest {
        val server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        val now = 5_000L
        val (controller, gate, _) = setupHarness(server, now, backgroundScope, testScheduler)
        try {
            val result = controller.emergencyDisconnectAndWipe(PilotAbortReason.UserEmergencyDisconnect, null) {
                val target = strictContext("current", server.port, now)
                assertTrue(gate.activate(target, runtimeId, now) is GateActivationResult.Activated)
            }
            assertFalse(gate.isAuthorized)
            assertTrue(result.networkRevokedImmediately)
            assertTrue(result.storageCleared)
            assertEquals(PilotAbortReason.UserEmergencyDisconnect, controller.lastAbortReason.value)
            assertEquals(0, server.requestCount)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun staleGenerationCleanupPreservesReplacementBeforeControllerPublishesActivation() = runTest {
        val server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        val now = 5_000L
        val (controller, gate, _) = setupHarness(server, now, backgroundScope, testScheduler)
        try {
            val original = strictContext("original", server.port, now)
            assertTrue(controller.activatePilot(original) is GateActivationResult.Activated)
            val receiptGeneration = gate.currentGeneration()
            controller.emergencyDisconnectAndWipe(expectedGeneration = receiptGeneration)

            // Model the point in activatePilot after gate.activate succeeds and before
            // the controller publishes the new generation under its state lock.
            val replacement = strictContext("replacement", server.port, now)
            assertTrue(gate.activate(replacement, runtimeId, now) is GateActivationResult.Activated)
            val replacementGeneration = gate.currentGeneration()

            // A delayed failure from the old receipt takes this same cleanup entry point.
            controller.emergencyDisconnectAndWipe(
                PilotAbortReason.TargetValidationFailed,
                expectedGeneration = receiptGeneration
            )

            assertEquals(replacement, gate.currentContext)
            assertEquals(replacementGeneration, gate.currentGeneration())
            assertFalse(gate.hasInFlightOrIncompleteCleanup())
            assertEquals(PilotAbortReason.UserEmergencyDisconnect, controller.lastAbortReason.value)
            assertEquals(0, server.requestCount)
        } finally {
            controller.close()
            server.shutdown()
        }
    }

    @Test fun omittedRoleStaysUnknownInTheAuthorizedTargetSummary() = runTest {
        withReceivedInventory { controller, _, _, _ ->
            val target = requireNotNull(controller.fetchAndValidateTargetInventory())
            assertNull("The accepted target did not report is_admin", target.isAdmin)
        }
    }

    private suspend fun kotlinx.coroutines.test.TestScope.withReceivedInventory(
        verify: suspend (PilotSessionController, (Long) -> Unit, Int, DeviceInventoryRepository) -> Unit
    ) {
        val server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        var now = 5_000L
        lateinit var repository: DeviceInventoryRepository
        val responseLogger = object : DiagnosticLogger {
            override fun log(event: DiagnosticEvent) {
                if (event.category == "INVENTORY_RESPONSE") now = 5_100L
            }
        }
        val (controller, _, _) = setupHarness(
            server, now, backgroundScope, testScheduler, AuthMonotonicClock { now }, responseLogger
        ) { coordinator, gateway ->
            val fixtureGateway = object : DeviceInventoryGateway {
                var delivered = false
                override suspend fun fetchThings(session: SessionCredentials): InventoryFetchResult {
                    if (delivered) return InventoryFetchResult.Success(emptyList())
                    delivered = true
                    return gateway.fetchThings(session).also { now = 5_200L }
                }
            }
            DeviceInventoryRepository(coordinator, fixtureGateway).also { repository = it }
        }
        try {
            val port = server.port
            assertTrue(controller.activatePilot(strictContext("receipt", port, now)) is GateActivationResult.Activated)
            server.enqueue(MockResponse().setBody(
                """{"code":1,"data":{"api_url":"http://127.0.0.1:$port/api","wss_url":"ws://127.0.0.1:$port/ws","region_name":"us","jwt_token":"fixture","expired_time":3600}}"""
            ))
            assertTrue(controller.submitCredentials(AuthCredentials("+1", "pilot@test.invalid", charArrayOf('x'))) is AuthResult.Success)
            server.enqueue(MockResponse().setBody(
                """{"code":1,"data":{"thing_list":[
                    {"thing_name":"other","sub_type":"xs-x8-eu","thing_status":{"battery_level":85}},
                    {"thing_name":"laser_target_01","sub_type":"xs-x8-eu","thing_status":{"battery_level":37}}
                ]}}"""
            ))
            verify(controller, { now = it }, port, repository)
            assertEquals(2, server.requestCount)
        } finally {
            controller.close()
            server.shutdown()
        }
    }

    private val runtimeId = ExpectedCandidateIdentity(
        candidateCommitSha = "bc7f6d6589b4962c092574d998f6dfce532b17c7",
        applicationId = "com.weback.robot.pilot",
        versionName = "0.1.0-alpha",
        apkSha256 = "1".repeat(64)
    )

    private fun setupHarness(
        server: MockWebServer,
        nowMs: Long,
        scope: kotlinx.coroutines.CoroutineScope,
        scheduler: kotlinx.coroutines.test.TestCoroutineScheduler,
        authClock: AuthMonotonicClock = AuthMonotonicClock { nowMs },
        inventoryLogger: DiagnosticLogger = NoOpDiagnosticLogger,
        simulatorTransport: RobotTransport? = null,
        controllerLogger: DiagnosticLogger = NoOpDiagnosticLogger,
        repositoryFactory: (SessionCoordinator, DeviceInventoryGateway) -> DeviceInventoryRepository = ::DeviceInventoryRepository
    ): Triple<PilotSessionController, PilotAuthorizationGate, SessionCoordinator> {
        val dispatchers = TestDispatcherProvider(StandardTestDispatcher(scheduler))
        val originHttp = "http://127.0.0.1:${server.port}"
        val loopbackPolicy = TestLoopbackTrustPolicy(
            setOf(
                UriValidator.NormalizedOrigin("http", "127.0.0.1", server.port),
                UriValidator.NormalizedOrigin("ws", "127.0.0.1", server.port)
            )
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
        val gate = PilotAuthorizationGate(
            allowedAuthOrigins = setOf(originHttp),
            clock = PilotClock { authClock.elapsedRealtimeMs() }
        )
        val activeCalls = PilotActiveCallRegistry()
        val pilotClient = PilotClientFactory.buildPilotOkHttpClient(
            trustPolicy = pilotTrust,
            activeCallRegistry = activeCalls,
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
        val pilotInv = PilotCapabilityRestrictedInventoryGateway(
            OkHttpDeviceInventoryGateway(loopbackPolicy, authClock, dispatchers, inventoryLogger, client = pilotClient),
            admissionGate = gate,
            authClock = authClock,
            pilotEndpointTrustPolicy = pilotTrust
        )
        val tokenStore = object : TokenStore {
            override suspend fun save(record: PersistedSessionRecord) = TokenSaveResult.Success
            override suspend fun load() = TokenLoadResult.Empty
            override suspend fun clear() = TokenClearResult.Success
        }
        val coordinator = SessionCoordinator(
            pilotAuth,
            tokenStore,
            BootSessionTimeProvider { BootTimeSnapshot("boot-i", authClock.elapsedRealtimeMs(), 1_700_000_000_000L) }
        )
        val invRepo = repositoryFactory(coordinator, pilotInv)
        val wsDelegate = OkHttpWebSocketTransport(loopbackPolicy, authClock, dispatchers, ConnectionConfig(), client = pilotClient)
        val controller = PilotSessionController(
            gate = gate,
            expectedRuntimeIdentity = runtimeId,
            trustPolicy = pilotTrust,
            sessionCoordinator = coordinator,
            inventoryRepository = invRepo,
            pilotAuthGateway = pilotAuth,
            pilotWsDelegate = wsDelegate,
            simulatorTransport = simulatorTransport ?: SimulatorRobotTransport(dispatcherProvider = dispatchers),
            logger = controllerLogger,
            authClock = authClock,
            dispatchers = dispatchers,
            activeCallRegistry = activeCalls,
            scope = scope
        )
        return Triple(controller, gate, coordinator)
    }

    private fun strictContext(authId: String, port: Int, nowMs: Long) = PilotAuthorizationContext(
        authorizationId = authId,
        candidateIdentity = runtimeId,
        accountScope = PilotAccountScope(
            PilotAccountScopeType.DEDICATED_ISOLATED_TEST_ACCOUNT,
            "+1",
            "p***@test.invalid",
            "pilot@test.invalid"
        ),
        targetDevice = PilotTargetDevice("LaserSlam", "laser_target_01", "LASER_TARGET_01"),
        permittedOperations = setOf(PilotOperation.LOGIN, PilotOperation.USER_THING_LIST_GET),
        endpointConfig = PilotEndpointConfig(
            approvedAuthOrigin = "http://127.0.0.1:$port",
            approvedAuthPath = "/prod/oauth",
            pinnedApiOrigin = "https://127.0.0.1:$port",
            pinnedWssOrigin = "wss://127.0.0.1:$port"
        ),
        readOnlyMode = true,
        physicalRobotCommandsPermitted = false,
        budgets = PilotRequestBudgets(
            maxInitialWsConnections = 0,
            maxWsReconnectAttempts = 0,
            observationWindowMs = 900_000L
        ),
        authorizedAtElapsedMs = nowMs,
        observationDeadlineElapsedMs = nowMs + 900_000L,
        externalApproval = PilotExternalApproval("PO-Human", "Lead-Human", "EXT-$authId")
    )

    @Test
    fun preApprovedOriginPermitsOneTargetInventoryQueryWithZeroWsAndExposesTargetOnly() = runTest {
        val server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        val nowMs = 10_000L
        val (controller, gate, _) = setupHarness(server, nowMs, backgroundScope, testScheduler)
        try {
            val originHttp = "http://127.0.0.1:${server.port}"
            assertTrue(controller.activatePilot(strictContext("FCT004C-INV-OK", server.port, nowMs)) is GateActivationResult.Activated)

            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{"code":1,"data":{"api_url":"$originHttp/api","wss_url":"ws://127.0.0.1:${server.port}/ws","region_name":"us","jwt_token":"jwt-inv-ok","expired_time":3600}}"""
                )
            )
            val loginRes = controller.submitCredentials(AuthCredentials("+1", "pilot@test.invalid", "Secret1!".toCharArray()))
            assertTrue(loginRes is AuthResult.Success)
            assertTrue(controller.pilotModeState.value is PilotModeState.AuthenticatedInventoryReady)

            // Inventory contains unsupported devices + unauthorized laser device + authorized target
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{"code":1,"data":{"thing_list":[
                        {"thing_name":"gyro_other_secret","sub_type":"yw-vs01","thing_nickname":"GyroOther","is_admin":false},
                        {"thing_name":"laser_other_secret","sub_type":"xs-x8-eu","thing_nickname":"OtherLaser","is_admin":true},
                        {"thing_name":"laser_target_01","sub_type":"xs-x8-eu","thing_nickname":"Living Laser","is_admin":true,"thing_status":{"battery_level":91,"working_status":"charging","error_info":0}}
                    ]}}"""
                )
            )
            val targetSummary = controller.fetchAndValidateTargetInventory()
            assertNotNull("Authorized target summary must be returned", targetSummary)
            assertEquals("LASER_TARGET_01", targetSummary!!.thingNameRedacted)
            assertEquals("Living Laser", targetSummary.nickname)
            assertEquals("xs-x8-eu-", targetSummary.normalizedSubType)
            assertEquals(ControlCompatibility.MvpSupportedShadowWs, targetSummary.compatibility)
            assertTrue(controller.pilotModeState.value is PilotModeState.InventoryVerified)

            // Strictly 2 HTTP calls total (1 login + 1 inventory), 0 WS connections, 0 physical robot commands
            assertEquals(2, server.requestCount)
            // Second inventory attempt BEFORE any abort must fail due to inventory budget exhaustion (0 extra requests)
            assertNull("Second inventory attempt must be rejected with 0 extra requests", controller.fetchAndValidateTargetInventory())
            assertEquals(2, server.requestCount)
            assertFalse(gate.isAuthorized)

            // Re-activate fresh run and verify selectAndObserveDevice MUST fail closed in FCT-004C with 0 WS upgrades
            assertTrue(controller.activatePilot(strictContext("FCT004C-INV-NO-WS", server.port, nowMs)) is GateActivationResult.Activated)
            assertFalse("selectAndObserveDevice MUST fail closed in FCT-004C", controller.selectAndObserveDevice("laser_target_01"))
            testScheduler.runCurrent()
            assertEquals(2, server.requestCount)
            assertFalse(gate.isAuthorized)

            // Re-activate fresh run and verify physical robot command is rejected and revokes authorization with 0 frames
            assertTrue(controller.activatePilot(strictContext("FCT004C-INV-NO-CMD", server.port, nowMs)) is GateActivationResult.Activated)
            assertTrue(
                "Physical robot commands must be rejected in FCT-004C",
                controller.dispatchPhysicalCommandInPilot(com.weback.robot.domain.model.RobotCommand.CLEAN)
                    is com.weback.robot.domain.model.CommandResult.Rejected
            )
            testScheduler.runCurrent()
            assertEquals(2, server.requestCount)
            assertFalse(gate.isAuthorized)
        } finally {
            controller.close()
            server.shutdown()
        }
    }

    @Test fun malformedTargetStatusTerminatesInventoryAndClearsAuthorization() = runTest {
        // Envelope, data, list, target and status occupy the first five levels.
        val wrappers = 27
        val tooDeep = listOf("[]", "{}").map { empty ->
            val extension = "[".repeat(wrappers) + empty + "]".repeat(wrappers)
            """{"extension":$extension}"""
        }
        for (status in listOf("""{"battery_level":"n/a" "battery_level":7}""", """{"error_info":00}""") + tooDeep) {
            val server = MockWebServer()
            server.start(InetAddress.getByName("127.0.0.1"), 0)
            val now = 5000L
            val (controller, gate, coordinator) = setupHarness(server, now, backgroundScope, testScheduler)
            try {
                val port = server.port
                val origin = "127.0.0.1:$port"
                assertTrue(controller.activatePilot(strictContext("WB010-SYNTAX", port, now)) is GateActivationResult.Activated)
                server.enqueue(MockResponse().setBody(
                    """{"code":1,"data":{"api_url":"http://$origin/api","wss_url":"ws://$origin/ws","region_name":"us","jwt_token":"fixture","expired_time":3600}}"""
                ))
                assertTrue(controller.submitCredentials(AuthCredentials("+1", "pilot@test.invalid", charArrayOf('x'))) is AuthResult.Success)
                val target = """{"thing_name":"laser_target_01","sub_type":"xs-x8-eu","is_admin":true,"thing_status":$status}"""
                server.enqueue(MockResponse().setBody("""{"code":1,"data":{"thing_list":[$target]}}"""))
                assertNull(controller.fetchAndValidateTargetInventory())
                testScheduler.runCurrent()
                assertNull(controller.lastTargetInventory.value)
                assertFalse(gate.isAuthorized)
                assertFalse(coordinator.sessionState.value is SessionState.Authenticated)
                assertEquals(PilotModeState.OfflineDefault, controller.pilotModeState.value)
                assertEquals(2, server.requestCount)
            } finally {
                controller.close()
                server.shutdown()
            }
        }
    }

    @Test
    fun missingMismatchedUnsupportedOrMalformedTargetTerminatesRunSafely() = runTest {
        val server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        val nowMs = 10_000L
        val (controller, gate, coordinator) = setupHarness(server, nowMs, backgroundScope, testScheduler)
        try {
            val originHttp = "http://127.0.0.1:${server.port}"
            val laser = """{"thing_name":"laser_target_01","sub_type":"xs-x8-eu"}"""
            val gyro = """{"thing_name":"laser_target_01","sub_type":"yw-vs01"}"""
            val badInventories = listOf(
                // WB-008-DEF-01: exactly one inventory row must own the target identity.
                """{"code":1,"data":{"thing_list":[$laser,$gyro]}}""",
                """{"code":1,"data":{"thing_list":[$gyro,$laser]}}""",
                """{"code":1,"data":{"thing_list":[$laser,$laser]}}""",
                // Missing target (empty)
                """{"code":1,"data":{"thing_list":[]}}""",
                // Mismatched thing_name
                """{"code":1,"data":{"thing_list":[{"thing_name":"wrong_laser","sub_type":"xs-x8-eu","thing_nickname":"Wrong","is_admin":true}]}}""",
                // Unsupported capability (visual/gyro instead of LaserSlam)
                """{"code":1,"data":{"thing_list":[{"thing_name":"laser_target_01","sub_type":"yw-vs01","thing_nickname":"Gyro","is_admin":true}]}}""",
                // Malformed payload
                """{"code":1,"data":{"thing_list":"invalid"}}""",
                // A malformed reported scalar invalidates the entire read-only response.
                """{"code":1,"data":{"thing_list":[{"thing_name":"laser_target_01","sub_type":"xs-x8-eu","thing_status":{"error_info":"7 8"}}]}}""",
                """{"code":1,"data":{"thing_list":[{"thing_name":"laser_target_01","sub_type":"xs-x8-eu","thing_status":{"connected":"tr\u0075e"}}]}}""",
                """{"code":1,"data":{"thing_list":[{"thing_name":"laser_target_01","sub_type":"xs-x8-eu","is_admin":"tr\u0075e"}]}}"""
            )
            badInventories.forEachIndexed { idx, invBody ->
                assertTrue(
                    controller.activatePilot(strictContext("FCT004C-INV-BAD-$idx", server.port, nowMs)) is GateActivationResult.Activated
                )
                server.enqueue(
                    MockResponse().setResponseCode(200).setBody(
                        """{"code":1,"data":{"api_url":"$originHttp/api","wss_url":"ws://127.0.0.1:${server.port}/ws","region_name":"us","jwt_token":"jwt-bad-$idx","expired_time":3600}}"""
                    )
                )
                assertTrue(
                    controller.submitCredentials(AuthCredentials("+1", "pilot@test.invalid", "Secret1!".toCharArray())) is AuthResult.Success
                )
                server.enqueue(MockResponse().setResponseCode(200).setBody(invBody))
                val summary = controller.fetchAndValidateTargetInventory()
                for (expectedOperation in listOf("login", "user_thing_list_get")) {
                    val request = requireNotNull(server.takeRequest(1, java.util.concurrent.TimeUnit.SECONDS))
                    assertEquals("POST", request.method)
                    assertNull("Read-only inventory cannot upgrade to WS", request.getHeader("Upgrade"))
                    val body = Json.parseToJsonElement(request.body.readUtf8()).jsonObject
                    val operation = if (expectedOperation == "login") body.getValue("payload").jsonObject else body
                    assertEquals(expectedOperation, operation.getValue("opt").jsonPrimitive.content)
                }
                testScheduler.runCurrent()
                assertEquals("One login and one inventory request each", 2 * (idx + 1), server.requestCount)
                assertNull("Invalid inventory case $idx must return null", summary)
                assertFalse("Invalid inventory case $idx must revoke authorization", gate.isAuthorized)
                assertFalse("Invalid inventory case $idx must sign out session", coordinator.sessionState.value is SessionState.Authenticated)
                assertEquals(PilotModeState.OfflineDefault, controller.pilotModeState.value)
            }
        } finally {
            controller.close()
            server.shutdown()
        }
    }
}
