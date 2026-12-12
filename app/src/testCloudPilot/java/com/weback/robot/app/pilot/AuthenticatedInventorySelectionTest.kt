package com.weback.robot.app.pilot

import com.weback.robot.app.session.DeviceInventoryRepository
import com.weback.robot.app.session.SessionCoordinator
import com.weback.robot.core.AuthMonotonicClock
import com.weback.robot.core.BootSessionTimeProvider
import com.weback.robot.core.BootTimeSnapshot
import com.weback.robot.core.DispatcherProvider
import com.weback.robot.domain.model.*
import com.weback.robot.domain.pilot.*
import com.weback.robot.protocol.RobotTransport
import com.weback.robot.protocol.auth.AuthGateway
import com.weback.robot.protocol.auth.RegionEndpointRouter
import com.weback.robot.protocol.inventory.DeviceInventoryGateway
import com.weback.robot.protocol.inventory.InventoryFetchResult
import com.weback.robot.protocol.inventory.OkHttpDeviceInventoryGateway
import com.weback.robot.protocol.pilot.PilotCapabilityRestrictedAuthGateway
import com.weback.robot.protocol.pilot.PilotCapabilityRestrictedInventoryGateway
import com.weback.robot.protocol.pilot.PilotReadOnlyTelemetryTransport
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
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import java.net.InetAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Revision-R B / B7-R03..R09. Expected answers are committed oracle literals, not calls to
 * production expiry/classification/admission helpers. Everything here is synthetic; evidence
 * references and countersignatures below do not establish real account or physical ownership.
 * Source authoring is separate from execution and independent acceptance.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AuthenticatedInventorySelectionTest {
    private val runtime = ExpectedCandidateIdentity(
        "112233445566778899aabbccddeeff0011223344", "com.weback.robot.pilot", "0.1.0-alpha", "a".repeat(64)
    )

    private fun session(
        issue: Long = 10_000L,
        lifetime: Long = 5L,
        prior: Long = 0L
    ) = SessionCredentials("synthetic-only", "https://api.invalid/api", "wss://ws.invalid/ws", "us", lifetime, issue, prior)

    private fun target(name: String = "r8s_synthetic_unit") = DeviceInventoryItem(
        name, "xs-x8-eu", "Synthetic unit", true,
        capability = DeviceCapability("xs-x8-eu-", DeviceCapabilityCategory.LASER_SLAM, ControlCompatibility.MvpSupportedShadowWs)
    )

    private fun context(id: String, deadline: Long = 20_000L) = PilotAuthorizationContext(
        authorizationId = id,
        candidateIdentity = runtime,
        accountScope = PilotAccountScope(PilotAccountScopeType.PERSONAL_OR_PRODUCTION, "+1", "owner***", "owner@example.invalid"),
        targetDevice = PilotTargetDevice("LaserSlam", "r8s_synthetic_unit", "R8S-01"),
        permittedOperations = setOf(PilotOperation.LOGIN, PilotOperation.USER_THING_LIST_GET),
        endpointConfig = PilotEndpointConfig(
            "https://auth.invalid", pinnedApiOrigin = "https://api.invalid", pinnedWssOrigin = "wss://ws.invalid",
            endpointProvenanceRef = "PRIVATE-ENDPOINT-REVIEW-01"
        ),
        readOnlyMode = true,
        physicalRobotCommandsPermitted = false,
        budgets = PilotRequestBudgets.strictAuthAndInventoryOnly(observationWindowMs = deadline),
        authorizedAtElapsedMs = 0L,
        observationDeadlineElapsedMs = deadline,
        externalApproval = PilotExternalApproval("PO-review-01", "Lead-review-01", "PRIVATE-APPROVAL-01"),
        ownerAccountSelectionScope = PilotOwnerAccountSelectionScope(
            PilotOwnerAccountSelectionPurpose.AUTH_INVENTORY_LOCAL_SELECTION,
            "PRIVATE-IDENTITY-REVIEW-01", "abcdef0123456789".repeat(4)
        )
    )

    private class Clock(var now: Long) : AuthMonotonicClock {
        var observeRead: (() -> Unit)? = null
        override fun elapsedRealtimeMs(): Long {
            observeRead?.invoke()
            return now
        }
    }

    private class Store : TokenStore {
        var stored: PersistedSessionRecord? = null
        var saves = 0
        var clears = 0
        var failClear = false
        var clearEntered: CompletableDeferred<Unit>? = null
        var releaseClear: CompletableDeferred<Unit>? = null
        override suspend fun load() = stored?.let { TokenLoadResult.Loaded(it) } ?: TokenLoadResult.Empty
        override suspend fun save(record: PersistedSessionRecord): TokenSaveResult {
            saves++
            stored = record
            return TokenSaveResult.Success
        }
        override suspend fun clear(): TokenClearResult {
            clears++
            clearEntered?.complete(Unit)
            releaseClear?.await() // storage boundary, always outside production monitors
            return if (failClear) TokenClearResult.Failure("SYNTHETIC_CLEAR_FAILURE") else {
                stored = null
                TokenClearResult.Success
            }
        }
    }

    private class Telemetry : PilotReadOnlyTelemetryTransport {
        override val connectionState = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected())
        override val robotState = MutableStateFlow(RobotState())
        override val pilotObservation = MutableStateFlow<PilotFieldObservation?>(null)
        var connects = 0
        var selections = 0
        override fun connect(session: SessionCredentials, epoch: Long) { connects++ }
        override fun selectDevice(item: DeviceInventoryItem?, epoch: Long) { selections++ }
        override fun invalidateForEpoch(expectedEpoch: Long, reason: ConnectivityError) = Unit
        override fun forceDisconnect(reason: ConnectivityError, expectedEpoch: Long?) = Unit
        override fun currentGeneration() = 0L
        override fun close() = Unit
    }

    private inner class Harness(
        private val scope: CoroutineScope,
        scheduler: TestCoroutineScheduler,
        now: Long = 10_000L,
        var suppliedSession: SessionCredentials = session(),
        val store: Store = Store()
    ) {
        val clock = Clock(now)
        val dispatchers = TestDispatcherProvider(StandardTestDispatcher(scheduler))
        val gate = PilotAuthorizationGate(setOf("https://auth.invalid"), clock = PilotClock { clock.now })
        val telemetry = Telemetry()
        var authCalls = 0
        var inventoryCalls = 0
        var commandDispatches = 0
        var snapshotsForbidden = false
        var rows: List<DeviceInventoryItem> = listOf(target())
        var fetch: (suspend () -> InventoryFetchResult)? = null
        val coordinator = SessionCoordinator(
            object : AuthGateway {
                override suspend fun signIn(credentials: AuthCredentials): AuthResult {
                    authCalls++
                    return AuthResult.Success(suppliedSession)
                }
            }, store,
            BootSessionTimeProvider {
                check(!snapshotsForbidden) { "Selection must not access Settings-backed timeProvider" }
                BootTimeSnapshot("synthetic-boot", clock.now, 1_700_000_000_000L)
            }
        )
        val repository = DeviceInventoryRepository(coordinator, object : DeviceInventoryGateway {
            override suspend fun fetchThings(session: SessionCredentials): InventoryFetchResult {
                inventoryCalls++
                return fetch?.invoke() ?: InventoryFetchResult.Success(rows, clock.now)
            }
        })
        val simulator = object : RobotTransport {
            override val robotState = MutableStateFlow(RobotState())
            override suspend fun sendCommand(command: RobotCommand): CommandResult {
                commandDispatches++
                return CommandResult.Rejected(CommandRejectionReason.TRANSPORT_REJECTED, "synthetic")
            }
        }
        fun newController() = PilotSessionController(
            gate = gate, expectedRuntimeIdentity = runtime,
            trustPolicy = AuthorizedPilotEndpointTrustPolicy(context("configuration").endpointConfig, setOf("https://auth.invalid")),
            sessionCoordinator = coordinator, inventoryRepository = repository,
            pilotAuthGateway = null, pilotWsDelegate = null,
            simulatorTransport = simulator, authClock = clock, dispatchers = dispatchers, scope = scope,
            telemetryTransportOverride = telemetry
        )
        val controller = newController()

        suspend fun authenticate(ctx: PilotAuthorizationContext = context("run-1")) {
            assertTrue(controller.activatePilot(ctx) is GateActivationResult.Activated)
            assertTrue(controller.submitCredentials(AuthCredentials("+1", "owner@example.invalid", charArrayOf('x'))) is AuthResult.Success)
        }
        suspend fun ready(ctx: PilotAuthorizationContext = context("run-1")) {
            authenticate(ctx)
            assertNotNull(controller.fetchAndValidateTargetInventory())
            assertFalse(controller.effectiveLocalSelection() is PilotLocalSelectionProjection.Selected)
            assertTrue(controller.requestLocalSelection())
            assertTrue(controller.effectiveLocalSelection() is PilotLocalSelectionProjection.Selected)
            assertNull(repository.selectedDevice.value)
        }
        fun assertNoSelection() {
            assertFalse(controller.requestLocalSelection())
            assertEquals(PilotLocalSelectionProjection.NotSelected, controller.effectiveLocalSelection())
        }
        fun traffic() = listOf(authCalls, inventoryCalls, telemetry.connects, telemetry.selections, commandDispatches)
        fun assertNoAddedTraffic(baseline: List<Int>) = assertEquals(baseline, traffic())
    }

    private suspend fun TestScope.withHarness(
        now: Long = 10_000L,
        token: SessionCredentials = session(),
        block: suspend Harness.() -> Unit
    ) {
        val h = Harness(backgroundScope, testScheduler, now, token)
        try { h.block() } finally { h.controller.close() }
    }

    @Test fun p02ExplicitSelectionIsLocalRepeatableAndSeparateFromGenericSelection() = runTest {
        withHarness {
            authenticate()
            assertNotNull(controller.fetchAndValidateTargetInventory())
            assertEquals(PilotLocalSelectionProjection.NotSelected, controller.effectiveLocalSelection())
            val before = traffic()
            val saves = store.saves
            snapshotsForbidden = true
            assertTrue(controller.requestLocalSelection())
            repeat(3) { assertTrue(controller.requestLocalSelection()) }
            val projection = controller.effectiveLocalSelection() as PilotLocalSelectionProjection.Selected
            assertEquals("R8S-01", projection.targetSummary.thingNameRedacted)
            assertEquals("xs-x8-eu-", projection.targetSummary.normalizedSubType)
            assertNull(repository.selectedDevice.value)
            assertTrue(controller.connectionState.value is ConnectionState.Disconnected)
            assertEquals(saves, store.saves)
            assertNoAddedTraffic(before)
        }
    }

    private data class Vector(
        val id: String, val issue: Long = 10_000L, val lifetime: Long = 5L, val prior: Long = 0L,
        val initial: Long = 10_000L, val deadline: Long = 20_000L, val now: Long, val eligible: Boolean
    )

    @Test fun t01ThroughT17LiteralLifetimeMatrix() = runTest {
        val vectors = listOf(
            Vector("T01", now = 14_999L, eligible = true),
            Vector("T02", now = 15_000L, eligible = false),
            Vector("T03-before-auth-deadline", now = 15_001L, eligible = false),
            Vector("T03-at-auth-deadline", now = 20_000L, eligible = false),
            Vector("T04-before", deadline = 14_000L, now = 13_999L, eligible = true),
            Vector("T04-at", deadline = 14_000L, now = 14_000L, eligible = false),
            Vector("T05-before", prior = 2_000L, now = 12_999L, eligible = true),
            Vector("T05-at", prior = 2_000L, now = 13_000L, eligible = false),
            Vector("T06", lifetime = 0L, now = 10_001L, eligible = false),
            Vector("T07", lifetime = -1L, now = 10_001L, eligible = false),
            Vector("T08", prior = -1L, now = 10_001L, eligible = false),
            Vector("T09", issue = -1L, initial = 1L, now = 1L, eligible = false),
            Vector("T10", now = -1L, eligible = false),
            Vector("T11", now = 9_999L, eligible = false),
            Vector("T12", issue = 0L, lifetime = 9_223_372_036_854_776L, initial = 1L, now = 1L, eligible = false),
            Vector("T13", issue = 100L, prior = 9_223_372_036_854_775_757L, initial = 200L, now = 200L, eligible = false),
            Vector("T15-before", deadline = 15_000L, now = 14_999L, eligible = true),
            Vector("T15-at", deadline = 15_000L, now = 15_000L, eligible = false),
            Vector("T16", prior = 5_000L, now = 10_000L, eligible = false),
            Vector("T17", deadline = 10_000L, now = 10_000L, eligible = false)
        )
        for (v in vectors) {
            withHarness(v.initial, session(v.issue, v.lifetime, v.prior)) {
                val activation = controller.activatePilot(context(v.id, v.deadline))
                if (activation is GateActivationResult.Activated) {
                    val result = controller.submitCredentials(AuthCredentials("+1", "owner@example.invalid", charArrayOf('x')))
                    if (result is AuthResult.Success) assertNotNull(controller.fetchAndValidateTargetInventory())
                    else assertFalse("Invalid startup token ${v.id}", v.eligible)
                } else assertFalse("Invalid authorization ${v.id}", v.eligible)
                val before = traffic()
                clock.now = v.now
                assertEquals(v.id, v.eligible, controller.requestLocalSelection())
                assertEquals(v.id, v.eligible, controller.effectiveLocalSelection() is PilotLocalSelectionProjection.Selected)
                assertNoAddedTraffic(before)
            }
        }
    }

    @Test fun t14ObservedRollbackRejectsAndCannotReviveTheSameEpoch() = runTest {
        withHarness {
            ready()
            clock.now = 12_000L
            assertTrue(controller.effectiveLocalSelection() is PilotLocalSelectionProjection.Selected)
            val before = traffic()
            clock.now = 11_999L
            assertNoSelection()
            clock.now = 12_001L
            assertNoSelection()
            assertNoAddedTraffic(before)
        }
    }

    @Test fun l01IdleDeadlineUsesTokenLifetimeWithoutAnotherUserAction() = runTest {
        withHarness {
            ready()
            runCurrent() // arm the existing controller deadline job at now=10000
            val before = traffic()
            clock.now = 14_999L
            advanceTimeBy(4_999L)
            runCurrent()
            assertTrue(controller.effectiveLocalSelection() is PilotLocalSelectionProjection.Selected)
            clock.now = 15_000L
            advanceTimeBy(1L)
            runCurrent()
            assertNoSelection()
            assertFalse(gate.isAuthorized)
            assertEquals(PilotModeState.OfflineDefault, controller.pilotModeState.value)
            assertNoAddedTraffic(before)
        }
    }

    @Test fun l01AuthorizationFirstAndPriorElapsedShortenTheExistingJob() = runTest {
        for ((prior, deadline, end) in listOf(Triple(0L, 14_000L, 14_000L), Triple(2_000L, 20_000L, 13_000L))) {
            withHarness(token = session(prior = prior)) {
                ready(context("shorter-$end", deadline))
                runCurrent()
                val before = traffic()
                clock.now = end
                advanceTimeBy(end - 10_000L)
                runCurrent()
                assertFalse(gate.isAuthorized)
                assertNoSelection()
                assertNoAddedTraffic(before)
            }
        }
    }

    @Test fun l02C09ResumeRevalidatesBeforeUsingAnyCachedProjection() = runTest {
        withHarness {
            ready()
            clock.now = 14_999L
            val cached = controller.effectiveLocalSelection()
            assertTrue(cached is PilotLocalSelectionProjection.Selected)
            val before = traffic()
            clock.now = 15_001L
            assertTrue(controller.enforceDeadlineIfExpired())
            assertNoSelection()
            assertNotNull(controller.lastTargetInventory.value) // sanitized history is separate
            assertEquals(PilotModeState.OfflineDefault, controller.pilotModeState.value)
            assertNoAddedTraffic(before)
        }
    }

    @Test fun n07C06LogoutCommitInvalidatesBeforeStorageFinishes() = runTest {
        withHarness {
            ready()
            val before = traffic()
            store.clearEntered = CompletableDeferred()
            store.releaseClear = CompletableDeferred()
            val logout = async(start = CoroutineStart.UNDISPATCHED) { coordinator.signOut() }
            store.clearEntered!!.await()
            assertNoSelection() // no barrier/wait is held inside a production monitor
            assertEquals(InventoryState.Idle, repository.inventoryState.value)
            assertNull(repository.refreshWithReceipt().localSelectionReceipt)
            store.releaseClear!!.complete(Unit)
            logout.await()
            assertNoAddedTraffic(before)
        }
    }

    @Test fun n08N09C01C02C04ExpiredOrRevokedAuthoritiesNeverUseCachedIntent() = runTest {
        for (invalidation in listOf("token", "authorization", "revocation")) {
            withHarness(token = session(lifetime = if (invalidation == "token") 5L else 30L)) {
                ready(context("single-condition", if (invalidation == "token") 50_000L else 20_000L))
                val before = traffic()
                when (invalidation) {
                    "token" -> clock.now = 15_000L
                    "authorization" -> clock.now = 20_000L
                    else -> gate.revoke(PilotAbortReason.UserEmergencyDisconnect)
                }
                assertNoSelection()
                assertNoSelection()
                assertNoAddedTraffic(before)
            }
        }
    }

    @Test fun n10N11L03ReplacementRejectsOldExpiryWithoutChangingNewStateOrDeadline() = runTest {
        withHarness {
            ready()
            runCurrent()
            // Capture the actual old job's session token, then deliver its expiry after replacement.
            val bindingField = PilotSessionController::class.java.getDeclaredField("localSelectionSession").apply { isAccessible = true }
            val oldBinding = requireNotNull(bindingField.get(controller))
            val oldExpire = PilotSessionController::class.java.declaredMethods.single { it.name == "revokeExpiredLocalSession" }
                .apply { isAccessible = true }
            controller.emergencyDisconnectAndWipe()
            clock.now = 11_000L
            suppliedSession = session(issue = 11_000L, lifetime = 30L)
            ready(context("replacement", 25_000L))
            runCurrent()
            val replacementEpoch = coordinator.currentEpoch()
            val replacementGeneration = gate.currentGeneration()
            val replacementJob = PilotSessionController::class.java.getDeclaredField("deadlineJob").apply { isAccessible = true }.get(controller)
            val before = traffic()
            oldExpire.invoke(controller, oldBinding)
            assertTrue(controller.effectiveLocalSelection() is PilotLocalSelectionProjection.Selected)
            assertEquals(replacementEpoch, coordinator.currentEpoch())
            assertEquals(replacementGeneration, gate.currentGeneration())
            assertSame(replacementJob, PilotSessionController::class.java.getDeclaredField("deadlineJob").apply { isAccessible = true }.get(controller))
            clock.now = 24_999L
            assertTrue(controller.effectiveLocalSelection() is PilotLocalSelectionProjection.Selected)
            clock.now = 25_000L
            assertNoSelection()
            assertNoAddedTraffic(before)
        }
    }

    @Test fun n10DirectSessionReplacementCannotReuseAnOldReceiptEvenForEqualCredentials() = runTest {
        withHarness {
            ready()
            val bindingField = PilotSessionController::class.java.getDeclaredField("localSelectionSession").apply { isAccessible = true }
            val oldBinding = requireNotNull(bindingField.get(controller))
            assertTrue(coordinator.signIn(AuthCredentials("+1", "replacement@example.invalid", charArrayOf('x'))) is AuthResult.Success)
            val replacementEpoch = coordinator.currentEpoch()
            val generation = gate.currentGeneration()
            val before = traffic()
            PilotSessionController::class.java.declaredMethods.single { it.name == "revokeExpiredLocalSession" }
                .apply { isAccessible = true }.invoke(controller, oldBinding)
            assertNoSelection()
            assertEquals(InventoryState.Idle, repository.inventoryState.value)
            assertEquals(replacementEpoch, coordinator.currentEpoch())
            assertEquals(generation, gate.currentGeneration())
            assertTrue(coordinator.sessionState.value is SessionState.Authenticated)
            assertNoAddedTraffic(before)
        }
    }

    private fun retainedBinding(controller: PilotSessionController): Any = requireNotNull(
        PilotSessionController::class.java.getDeclaredField("localSelectionSession").apply { isAccessible = true }.get(controller)
    )

    private fun installedDeadline(controller: PilotSessionController): Any = requireNotNull(
        PilotSessionController::class.java.getDeclaredField("deadlineJob").apply { isAccessible = true }.get(controller)
    )

    /** Replay the existing private arm boundary, without adding a production callback/seam. */
    private fun deliverCapturedArm(controller: PilotSessionController, captured: Any, bound: Boolean) {
        fun field(name: String): Any = captured.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(captured)
        val context = field("context") as PilotAuthorizationContext
        PilotSessionController::class.java.declaredMethods.single { it.name == "scheduleObservationDeadline" }
            .apply { isAccessible = true }
            .invoke(controller, field("controllerEpoch"), field("generation"), context.observationDeadlineElapsedMs, if (bound) captured else null)
    }

    @Test fun l03DelayedEpochNotificationCannotClearOrRearmAReplacementBinding() = runTest {
        withHarness {
            ready()
            val previousEpoch = coordinator.currentEpoch()
            // Capture the actual registered controller listener. Delivery is outside commitLock;
            // invoking it later models an already captured old notification, without lock waits.
            @Suppress("UNCHECKED_CAST")
            val listener = (SessionCoordinator::class.java.getDeclaredField("epochListeners")
                .apply { isAccessible = true }.get(coordinator) as List<(Long) -> Unit>).last()
            controller.emergencyDisconnectAndWipe()
            val logoutEpoch = coordinator.currentEpoch()
            clock.now = 11_000L
            suppliedSession = session(issue = 11_000L, lifetime = 5L)
            ready(context("epoch-replacement", 25_000L))
            runCurrent()
            val replacementEpoch = coordinator.currentEpoch()
            val replacementGeneration = gate.currentGeneration()
            val replacementBinding = retainedBinding(controller)
            val replacementJob = installedDeadline(controller)
            val revision = controller.localSelectionRevision.value
            val before = traffic()
            assertTrue(previousEpoch < logoutEpoch)
            assertTrue(logoutEpoch < replacementEpoch)

            listener(previousEpoch)
            listener(logoutEpoch)

            assertSame(replacementBinding, retainedBinding(controller))
            assertSame(replacementJob, installedDeadline(controller))
            assertEquals(revision, controller.localSelectionRevision.value)
            assertEquals(replacementEpoch, coordinator.currentEpoch())
            assertEquals(replacementGeneration, gate.currentGeneration())
            assertTrue(controller.effectiveLocalSelection() is PilotLocalSelectionProjection.Selected)
            clock.now = 16_000L
            advanceTimeBy(5_000L)
            runCurrent()
            // Observe delivery before any gate/projection read could independently enforce expiry.
            assertEquals(PilotModeState.OfflineDefault, controller.pilotModeState.value)
            assertNoSelection()
            assertNoAddedTraffic(before)
        }
    }

    @Test fun l03LateBoundArmAfterLogoutCannotDisplaceTheCurrentAuthorizationTimer() = runTest {
        withHarness {
            ready()
            runCurrent()
            val previousBinding = retainedBinding(controller)
            coordinator.signOut()
            runCurrent()
            val authorizationJob = installedDeadline(controller)
            val before = traffic()

            deliverCapturedArm(controller, previousBinding, bound = true)

            assertSame(authorizationJob, installedDeadline(controller))
            assertNoSelection()
            clock.now = 20_000L
            advanceTimeBy(10_000L)
            runCurrent()
            assertEquals(PilotModeState.OfflineDefault, controller.pilotModeState.value)
            assertNoAddedTraffic(before)
        }
    }

    @Test fun l03LateUnboundArmCannotReplaceTheCurrentShorterSessionDeadline() = runTest {
        withHarness {
            ready()
            runCurrent()
            val currentBinding = retainedBinding(controller)
            val currentJob = installedDeadline(controller)
            val before = traffic()

            deliverCapturedArm(controller, currentBinding, bound = false)

            assertSame(currentBinding, retainedBinding(controller))
            assertSame(currentJob, installedDeadline(controller))
            assertTrue(controller.effectiveLocalSelection() is PilotLocalSelectionProjection.Selected)
            clock.now = 15_000L
            advanceTimeBy(5_000L)
            runCurrent()
            assertEquals(PilotModeState.OfflineDefault, controller.pilotModeState.value)
            assertNoSelection()
            assertNoAddedTraffic(before)
        }
    }

    @Test fun revokedEpochCompletionReturnsIdleWithoutAcceptedRowsOrReceipt() = runTest {
        withHarness {
            ready()
            val entered = CompletableDeferred<Unit>()
            val result = CompletableDeferred<InventoryFetchResult>()
            fetch = { entered.complete(Unit); result.await() }
            val old = async(start = CoroutineStart.UNDISPATCHED) { repository.refreshWithReceipt() }
            entered.await()
            coordinator.signOut()
            val before = traffic()
            result.complete(InventoryFetchResult.Success(listOf(target()), clock.now))
            val completion = old.await()
            assertEquals(InventoryState.Idle, completion.state)
            assertNull(completion.accepted)
            assertNull(completion.localSelectionReceipt)
            assertEquals(InventoryState.Idle, repository.inventoryState.value)
            assertNoSelection()
            assertNoAddedTraffic(before)
        }
    }

    @Test fun n12N13N14MissingDuplicateUnsupportedAndWrongAssociationFailClosed() = runTest {
        val valid = target()
        val unsupported = valid.copy(capability = DeviceCapability("unknown", DeviceCapabilityCategory.UNKNOWN, ControlCompatibility.UnsupportedUnknown))
        for (items in listOf(emptyList(), listOf(valid, valid), listOf(target("other_unit")), listOf(unsupported))) {
            withHarness {
                authenticate()
                rows = items
                assertNull(controller.fetchAndValidateTargetInventory())
                val before = traffic()
                assertNoSelection()
                assertFalse(gate.isAuthorized)
                assertNoAddedTraffic(before)
            }
        }
        withHarness {
            ready()
            gate.revoke(PilotAbortReason.UserEmergencyDisconnect)
            val changedAssociation = context("different-association").copy(
                targetDevice = PilotTargetDevice("LaserSlam", "another_unit", "R8S-02")
            )
            assertTrue(gate.activate(changedAssociation, runtime, clock.now) is GateActivationResult.Activated)
            val before = traffic()
            assertNoSelection()
            assertEquals("different-association", gate.currentContext?.authorizationId)
            assertNoAddedTraffic(before)
        }
    }

    @Test fun n15C07EveryRefreshInvalidatesReceiptDespiteEqualRowsAndTimestamps() = runTest {
        withHarness {
            ready()
            val previousState = repository.inventoryState.value
            assertNotNull(repository.refreshWithReceipt().localSelectionReceipt)
            assertEquals(previousState, repository.inventoryState.value)
            val before = traffic()
            assertNoSelection()
            assertNoAddedTraffic(before)
        }
    }

    @Test fun n15FailedAndPendingRefreshAlsoInvalidateTheOldKey() = runTest {
        withHarness {
            ready()
            val entered = CompletableDeferred<Unit>()
            val result = CompletableDeferred<InventoryFetchResult>()
            fetch = { entered.complete(Unit); result.await() }
            val refresh = async(start = CoroutineStart.UNDISPATCHED) { repository.refreshWithReceipt() }
            entered.await()
            val before = traffic()
            assertNoSelection()
            result.complete(InventoryFetchResult.Failure(ConnectivityError.NetworkUnavailable))
            refresh.await()
            assertNoSelection()
            assertNoAddedTraffic(before)
        }
    }

    @Test fun n16SupersededReceiptCanLeaveHistoryButCannotEstablishSelection() = runTest {
        withHarness {
            authenticate()
            val summary = controller.fetchAndValidateTargetInventory {
                rows = emptyList()
                repository.refreshWithReceipt()
            }
            assertNotNull(summary)
            assertEquals(summary, controller.lastTargetInventory.value)
            val before = traffic()
            assertNoSelection()
            assertNoAddedTraffic(before)
        }
    }

    @Test fun c05L04OldInventoryCompletionCannotOverwriteReplacementIntent() = runTest {
        withHarness {
            authenticate()
            val entered = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            val old = async(start = CoroutineStart.UNDISPATCHED) {
                controller.fetchAndValidateTargetInventory { entered.complete(Unit); release.await() }
            }
            entered.await()
            controller.emergencyDisconnectAndWipe()
            suppliedSession = session(lifetime = 30L)
            ready(context("replacement", 25_000L))
            val replacementSummary = controller.lastTargetInventory.value
            val before = traffic()
            release.complete(Unit)
            assertNull(old.await())
            assertEquals(replacementSummary, controller.lastTargetInventory.value)
            assertTrue(controller.effectiveLocalSelection() is PilotLocalSelectionProjection.Selected)
            assertNoAddedTraffic(before)
        }
    }

    @Test fun c03AllFourGuardsAreHeldAtClockSampleAndInvalidationWinsBeforePresentation() = runTest {
        withHarness {
            ready()
            val locks = listOf(
                PilotSessionController::class.java.getDeclaredField("stateLock").apply { isAccessible = true }.get(controller),
                PilotAuthorizationGate::class.java.getDeclaredField("lock").apply { isAccessible = true }.get(gate),
                DeviceInventoryRepository::class.java.getDeclaredField("lock").apply { isAccessible = true }.get(repository),
                SessionCoordinator::class.java.getDeclaredField("commitLock").apply { isAccessible = true }.get(coordinator)
            )
            val observations = mutableListOf<List<Boolean>>()
            clock.observeRead = { observations.add(locks.map { Thread.holdsLock(it) }) }
            clock.elapsedRealtimeMs() // positive attachment/sensitivity: unguarded sample is detected
            assertEquals(listOf(false, false, false, false), observations.single())
            observations.clear()
            snapshotsForbidden = true
            assertTrue(controller.requestLocalSelection())
            assertTrue(controller.effectiveLocalSelection() is PilotLocalSelectionProjection.Selected)
            assertTrue(observations.isNotEmpty())
            assertTrue(observations.all { it == listOf(true, true, true, true) })
            clock.observeRead = null
            gate.revoke(PilotAbortReason.UserEmergencyDisconnect)
            assertNoSelection()
        }
    }

    @Test fun c02QueuedRequestInvalidatedBeforeGuardEntryCannotCommit() = runTest {
        withHarness {
            ready()
            val requested = CompletableDeferred<Unit>()
            val enterGuard = CompletableDeferred<Unit>()
            val action = async(start = CoroutineStart.UNDISPATCHED) {
                requested.complete(Unit)
                enterGuard.await() // only before calling the synchronous guarded operation
                controller.requestLocalSelection()
            }
            requested.await()
            val before = traffic()
            gate.revoke(PilotAbortReason.UserEmergencyDisconnect)
            enterGuard.complete(Unit)
            assertFalse(action.await())
            assertNoSelection()
            assertNoAddedTraffic(before)
        }
    }

    @Test fun selectionRevisionPublishesOnlyAfterEverySelectionGuardReleases() = runTest {
        withHarness {
            authenticate()
            assertNotNull(controller.fetchAndValidateTargetInventory())
            val locks = listOf(
                PilotSessionController::class.java.getDeclaredField("stateLock").apply { isAccessible = true }.get(controller),
                PilotAuthorizationGate::class.java.getDeclaredField("lock").apply { isAccessible = true }.get(gate),
                DeviceInventoryRepository::class.java.getDeclaredField("lock").apply { isAccessible = true }.get(repository),
                SessionCoordinator::class.java.getDeclaredField("commitLock").apply { isAccessible = true }.get(coordinator)
            )
            val deliveries = mutableListOf<List<Boolean>>()
            val observer = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                controller.localSelectionRevision.collect {
                    deliveries.add(locks.map { lock -> Thread.holdsLock(lock) })
                }
            }
            assertTrue(controller.requestLocalSelection())
            assertTrue(deliveries.size >= 2) // initial emission and actual intent notification
            assertTrue(deliveries.all { it == listOf(false, false, false, false) })
            observer.cancel()
        }
    }

    @Test fun l05N18C08CleanupFailureIsVisibleAfterImmediateLogicalRevocation() = runTest {
        withHarness {
            ready()
            val before = traffic()
            store.failClear = true
            controller.revokeAndBeginCleanupAsync()
            assertNoSelection()
            assertFalse(gate.isAuthorized)
            runCurrent()
            assertEquals(false, controller.lastDisconnectResult.value?.storageCleared)
            assertEquals("SYNTHETIC_CLEAR_FAILURE", controller.lastDisconnectResult.value?.incompleteStorageReason)
            assertEquals(false, controller.lastDisconnectResult.value?.serverSideTokenRevocationClaimed)
            assertTrue(controller.activatePilot(context("cannot-restore")) is GateActivationResult.Rejected)
            assertNoSelection()
            assertNoAddedTraffic(before)
        }
    }

    @Test fun n17C10RecreatedControllerAndProcessDoNotRestoreTrustFromTokensOrHistory() = runTest {
        withHarness {
            ready()
            assertNotNull(store.stored)
            val recreated = newController()
            try {
                assertEquals(PilotLocalSelectionProjection.NotSelected, recreated.effectiveLocalSelection())
                assertFalse(recreated.requestLocalSelection())
            } finally { recreated.close() }
            val fresh = Harness(backgroundScope, testScheduler, store = store)
            try {
                assertFalse(fresh.gate.isAuthorized)
                fresh.assertNoSelection()
                assertEquals(PilotModeState.OfflineDefault, fresh.controller.pilotModeState.value)
                assertEquals(InventoryState.Idle, fresh.repository.inventoryState.value)
                assertEquals(listOf(0, 0, 0, 0, 0), fresh.traffic())
            } finally { fresh.controller.close() }
        }
    }

    @Test fun authenticationOnlyScopeCannotCreateLocalSelectionOrInventoryTraffic() = runTest {
        withHarness {
            val authOnly = context("auth-only").copy(
                accountScope = context("unused").accountScope.copy(scopeType = PilotAccountScopeType.DEDICATED_ISOLATED_TEST_ACCOUNT),
                ownerAccountSelectionScope = null,
                permittedOperations = setOf(PilotOperation.LOGIN),
                budgets = PilotRequestBudgets.strictAuthAndInventoryOnly(observationWindowMs = 20_000L, maxInventoryRequests = 0)
            )
            authenticate(authOnly)
            val before = traffic()
            assertNoSelection()
            assertNoAddedTraffic(before)
        }
    }

    @Test fun p03Z01AttachedWireObserversProveZeroTrafficForSelectionRepetitionAndInvalidation() = runTest {
        val http = AtomicInteger()
        val upgrades = AtomicInteger()
        val frames = AtomicInteger()
        val commands = AtomicInteger()
        val frameSeen = CountDownLatch(1)
        val probeOpened = CountDownLatch(1)
        val probeClosed = CountDownLatch(1)
        val server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        val origin = "http://127.0.0.1:${server.port}"
        val wsOrigin = "ws://127.0.0.1:${server.port}"
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.getHeader("Upgrade")?.equals("websocket", ignoreCase = true) == true) {
                    upgrades.incrementAndGet()
                    return MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
                        override fun onMessage(webSocket: WebSocket, text: String) {
                            frames.incrementAndGet()
                            frameSeen.countDown()
                        }
                        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                            webSocket.close(code, reason)
                        }
                    })
                }
                http.incrementAndGet()
                return when (request.path) {
                    "/probe-http" -> MockResponse().setBody("observer-positive")
                    "/prod/oauth" -> MockResponse().setBody(
                        """{"code":1,"data":{"api_url":"$origin/api","wss_url":"$wsOrigin/ws","region_name":"us","jwt_token":"synthetic-only","expired_time":5}}"""
                    )
                    "/api" -> MockResponse().setBody(
                        """{"code":1,"data":{"thing_list":[{"thing_name":"r8s_synthetic_unit","sub_type":"xs-x8-eu","thing_nickname":"Synthetic unit","is_admin":true}]}}"""
                    )
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        val probeClient = OkHttpClient.Builder().callTimeout(2, TimeUnit.SECONDS).build()
        val clock = Clock(10_000L)
        val gate = PilotAuthorizationGate(setOf(origin), clock = PilotClock { clock.now })
        val endpoint = PilotEndpointConfig(
            origin, pinnedApiOrigin = "https://127.0.0.1:${server.port}", pinnedWssOrigin = "wss://127.0.0.1:${server.port}"
        )
        val trust = AuthorizedPilotEndpointTrustPolicy(endpoint, setOf(origin), allowLoopbackForHermeticTests = true)
        val loopback = TestLoopbackTrustPolicy(setOf(
            UriValidator.NormalizedOrigin("http", "127.0.0.1", server.port),
            UriValidator.NormalizedOrigin("ws", "127.0.0.1", server.port)
        ))
        val calls = PilotActiveCallRegistry()
        val client = PilotClientFactory.buildPilotOkHttpClient(
            trustPolicy = trust, activeCallRegistry = calls, admissionGate = gate, authClock = clock
        )
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val dispatchers = object : DispatcherProvider {
            override val main = testDispatcher
            override val default = testDispatcher
            override val io = Dispatchers.IO
        }
        val auth = PilotCapabilityRestrictedAuthGateway(
            router = RegionEndpointRouter(globalOverrideUrl = "$origin/prod/oauth"),
            trustPolicy = loopback, authClock = clock, dispatchers = dispatchers,
            baseClient = client, pilotEndpointTrustPolicy = trust, admissionGate = gate
        )
        val inventory = PilotCapabilityRestrictedInventoryGateway(
            OkHttpDeviceInventoryGateway(loopback, clock, dispatchers, client = client),
            admissionGate = gate, authClock = clock, pilotEndpointTrustPolicy = trust
        )
        val store = Store()
        val coordinator = SessionCoordinator(auth, store, BootSessionTimeProvider {
            BootTimeSnapshot("synthetic-boot", clock.now, 1_700_000_000_000L)
        })
        val repository = DeviceInventoryRepository(coordinator, inventory)
        val ws = OkHttpWebSocketTransport(loopback, clock, dispatchers, ConnectionConfig(), client = client)
        val simulator = object : RobotTransport {
            override val robotState = MutableStateFlow(RobotState())
            override suspend fun sendCommand(command: RobotCommand): CommandResult {
                commands.incrementAndGet()
                return CommandResult.Rejected(CommandRejectionReason.TRANSPORT_REJECTED, "synthetic observer positive")
            }
        }
        val controller = PilotSessionController(
            gate, runtime, trust, coordinator, repository, auth, ws, simulator, clock,
            dispatchers = dispatchers, activeCallRegistry = calls, scope = backgroundScope
        )
        fun observed() = listOf(http.get(), upgrades.get(), frames.get(), commands.get())
        try {
            // Prove every actual synthetic boundary is attached before measuring zero deltas.
            probeClient.newCall(Request.Builder().url("$origin/probe-http").build()).execute().use {
                assertEquals(200, it.code)
            }
            val probe = probeClient.newWebSocket(Request.Builder().url("$wsOrigin/probe-ws").build(), object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) { probeOpened.countDown() }
                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) { probeClosed.countDown() }
            })
            // Bounded waits are outside all production guards and use only loopback fixtures.
            assertTrue(probeOpened.await(2, TimeUnit.SECONDS))
            assertTrue(probe.send("observer-positive"))
            assertTrue(frameSeen.await(2, TimeUnit.SECONDS))
            assertTrue(probe.close(1000, "complete"))
            assertTrue(probeClosed.await(2, TimeUnit.SECONDS))
            simulator.sendCommand(RobotCommand.CLEAN)
            assertEquals(listOf(1, 1, 1, 1), observed())

            assertTrue(controller.activatePilot(context("wire-positive").copy(endpointConfig = endpoint)) is GateActivationResult.Activated)
            assertTrue(controller.submitCredentials(AuthCredentials("+1", "owner@example.invalid", charArrayOf('x'))) is AuthResult.Success)
            assertNotNull(controller.fetchAndValidateTargetInventory())
            assertEquals(listOf(3, 1, 1, 1), observed()) // one login + one inventory, separate from P03
            val baseline = observed()
            assertTrue(controller.requestLocalSelection())
            repeat(3) { assertTrue(controller.requestLocalSelection()) }
            assertTrue(controller.effectiveLocalSelection() is PilotLocalSelectionProjection.Selected)
            assertNull(repository.selectedDevice.value)
            controller.emergencyDisconnectAndWipe()
            assertFalse(controller.requestLocalSelection())
            assertEquals(PilotLocalSelectionProjection.NotSelected, controller.effectiveLocalSelection())
            runCurrent()
            assertEquals(baseline, observed()) // literal delta HTTP/upgrade/frame/dispatch = 0/0/0/0
            assertEquals(4, server.requestCount)

            // Z01 sensitivity control: one independently injected fixture event must make
            // the same zero-delta assertion reject. This request does not use pilot authority.
            probeClient.newCall(Request.Builder().url("$origin/probe-http").build()).execute().use {
                assertEquals(200, it.code)
            }
            val rejection = runCatching { assertEquals(baseline, observed()) }.exceptionOrNull()
            assertTrue(rejection is AssertionError)
            assertEquals(listOf(4, 1, 1, 1), observed())
        } finally {
            controller.close()
            probeClient.dispatcher.executorService.shutdownNow()
            probeClient.connectionPool.evictAll()
            client.dispatcher.executorService.shutdownNow()
            client.connectionPool.evictAll()
            server.shutdown()
        }
    }
}
