package com.weback.robot.ui.pilot

import androidx.compose.runtime.Composable
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.app.pilot.PilotSessionController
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.net.InetAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Revision-R U cases use the approved literal P02/N14/N16-N18/C04/C05/C09-C10/L01-L02/L05
 * outcomes. Synthetic identities/approval records below prove application behavior only.
 * Recomposition checks do not replace actual Activity/process or Android pre-live acceptance.
 * This source has no execution or acceptance credit until separately admitted verification.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class AuthenticatedInventorySelectionUiTest {
    @get:Rule val ui = createComposeRule()

    private val runtime = ExpectedCandidateIdentity(
        "112233445566778899aabbccddeeff0011223344", "com.weback.robot.pilot", "0.1.0-alpha", "a".repeat(64)
    )

    private fun context(id: String = "synthetic-owner-run") = PilotAuthorizationContext(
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
        budgets = PilotRequestBudgets.strictAuthAndInventoryOnly(observationWindowMs = 20_000L),
        authorizedAtElapsedMs = 0L,
        observationDeadlineElapsedMs = 20_000L,
        externalApproval = PilotExternalApproval("PO-review-01", "Lead-review-01", "PRIVATE-APPROVAL-01"),
        ownerAccountSelectionScope = PilotOwnerAccountSelectionScope(
            PilotOwnerAccountSelectionPurpose.AUTH_INVENTORY_LOCAL_SELECTION,
            "PRIVATE-IDENTITY-REVIEW-01", "abcdef0123456789".repeat(4)
        )
    )

    private fun target() = DeviceInventoryItem(
        "r8s_synthetic_unit", "xs-x8-eu", "Synthetic unit", true,
        capability = DeviceCapability("xs-x8-eu-", DeviceCapabilityCategory.LASER_SLAM, ControlCompatibility.MvpSupportedShadowWs)
    )

    private class Clock(@Volatile var now: Long = 10_000L) : AuthMonotonicClock {
        override fun elapsedRealtimeMs() = now
    }

    private class Store : TokenStore {
        var stored: PersistedSessionRecord? = null
        var failClear = false
        override suspend fun load() = stored?.let { TokenLoadResult.Loaded(it) } ?: TokenLoadResult.Empty
        override suspend fun save(record: PersistedSessionRecord): TokenSaveResult {
            stored = record
            return TokenSaveResult.Success
        }
        override suspend fun clear(): TokenClearResult = if (failClear) TokenClearResult.Failure("SYNTHETIC_CLEAR_FAILURE") else {
            stored = null
            TokenClearResult.Success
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

    private inner class Harness(private val scope: CoroutineScope, scheduler: TestCoroutineScheduler) : AutoCloseable {
        val clock = Clock()
        val store = Store()
        val dispatchers = TestDispatcherProvider(StandardTestDispatcher(scheduler))
        val gate = PilotAuthorizationGate(setOf("https://auth.invalid"), clock = PilotClock { clock.now })
        val telemetry = Telemetry()
        var authCalls = 0
        var inventoryCalls = 0
        var commands = 0
        var rows = listOf(target())
        val coordinator = SessionCoordinator(object : AuthGateway {
            override suspend fun signIn(credentials: AuthCredentials): AuthResult {
                authCalls++
                return AuthResult.Success(SessionCredentials(
                    "synthetic-only", "https://api.invalid/api", "wss://ws.invalid/ws", "us", 5L, 10_000L
                ))
            }
        }, store, BootSessionTimeProvider { BootTimeSnapshot("synthetic-boot", clock.now, 1_700_000_000_000L) })
        val repository = DeviceInventoryRepository(coordinator, object : DeviceInventoryGateway {
            override suspend fun fetchThings(session: SessionCredentials): InventoryFetchResult {
                inventoryCalls++
                return InventoryFetchResult.Success(rows, clock.now)
            }
        })
        val simulator = object : RobotTransport {
            override val robotState = MutableStateFlow(RobotState())
            override suspend fun sendCommand(command: RobotCommand): CommandResult {
                commands++
                return CommandResult.Rejected(CommandRejectionReason.TRANSPORT_REJECTED, "synthetic")
            }
        }
        fun newController() = PilotSessionController(
            gate = gate, expectedRuntimeIdentity = runtime,
            trustPolicy = AuthorizedPilotEndpointTrustPolicy(context().endpointConfig, setOf("https://auth.invalid")),
            sessionCoordinator = coordinator, inventoryRepository = repository,
            pilotAuthGateway = null, pilotWsDelegate = null, simulatorTransport = simulator,
            authClock = clock, dispatchers = dispatchers, scope = scope, telemetryTransportOverride = telemetry
        )
        val controller = newController()
        suspend fun ready(authorization: PilotAuthorizationContext = context()) {
            assertTrue(controller.activatePilot(authorization) is GateActivationResult.Activated)
            assertTrue(controller.submitCredentials(AuthCredentials("+1", "owner@example.invalid", charArrayOf('x'))) is AuthResult.Success)
            assertNotNull(controller.fetchAndValidateTargetInventory())
            assertEquals(PilotLocalSelectionProjection.NotSelected, controller.effectiveLocalSelection())
        }
        fun traffic() = listOf(authCalls, inventoryCalls, telemetry.connects, telemetry.selections, commands)
        override fun close() = controller.close()
    }

    private suspend fun TestScope.withHarness(block: suspend Harness.() -> Unit) {
        val harness = Harness(backgroundScope, testScheduler)
        try { harness.block() } finally { harness.close() }
    }

    private fun state(controller: PilotSessionController, summary: TargetInventorySummary? = controller.lastTargetInventory.value) = PilotSheetUiState(
        modeState = controller.pilotModeState.value,
        authorizationId = "synthetic-owner-run", modeLabel = "Synthetic owner-selection fixture",
        approvedAuthOrigin = "https://auth.invalid", pinnedApiOrigin = null, pinnedWssOrigin = null,
        remainingObservationMs = 5_000L, connectionState = ConnectionState.Disconnected(),
        inventoryState = InventoryState.Idle, selectedDevice = null, lastAbortReason = null,
        lastDisconnectResult = null, isLivePilotSupported = true, isLiveWorkflowActive = true,
        targetInventorySummary = summary
    )

    @Composable
    private fun sheet(
        state: PilotSheetUiState,
        controller: PilotSessionController,
        enabled: Boolean = true
    ) {
        // Observe only a revision notification. The projection itself is always read under the
        // controller's guards in the production Sheet, including after a rejected explicit click.
        val revision by controller.localSelectionRevision.collectAsState()
        PilotReadinessSheet(
            state = state,
            onSubmitCredentials = { error("unexpected login") },
            onCancelCredentialEntry = { error("unexpected credential action") },
            onRefreshInventory = { error("unexpected refresh") },
            onSelectDevice = { error("generic selection must not be used") },
            onEmergencyDisconnect = {}, onDismissSheet = {},
            onRequestLocalSelection = if (enabled) ({ controller.requestLocalSelection() }) else null,
            readLocalSelection = if (enabled) ({
                @Suppress("UNUSED_EXPRESSION")
                revision
                controller.effectiveLocalSelection()
            }) else null
        )
    }

    private fun clickSelection() = ui.onNodeWithTag("btn_pilot_select_local_target")
        .performScrollTo().assertIsEnabled().performClick()

    private fun assertSelected() {
        val status = ui.onNodeWithTag("pilot_local_selection_status").performScrollTo()
        for (literal in listOf(
            "Authentication: current for local selection", "Authorization: current for local selection",
            "Inventory: current authorized target", "Local selection: selected", "Physical connectivity: NOT_ESTABLISHED"
        )) status.assertTextContains(literal)
        ui.onNodeWithText("r8s_synthetic_unit", substring = true).assertDoesNotExist()
        ui.onNodeWithText("PRIVATE-IDENTITY-REVIEW-01", substring = true).assertDoesNotExist()
    }

    private fun assertNotSelected() {
        ui.onNodeWithTag("pilot_local_selection_status").performScrollTo()
            .assertTextContains("Local selection: not selected")
            .assertTextContains("Authentication: not confirmed by local selection")
            .assertTextContains("Authorization: not confirmed by local selection")
            .assertTextContains("Inventory: snapshot only; current target not confirmed")
            .assertTextContains("Physical connectivity: NOT_ESTABLISHED")
        ui.onNodeWithText("Local selection: selected").assertDoesNotExist()
    }

    // Supplemental Sheet-boundary oracles: callbacks intentionally leave the displayed
    // expired model unchanged, as an AlreadyClean result may do. No controller-intent claim.
    @Composable
    private fun detailsLifecycleSheet(
        displayed: PilotSheetUiState,
        controller: PilotSessionController,
        close: () -> Unit = {},
        emergency: () -> Unit = {}
    ) {
        PilotReadinessSheet(
            state = displayed,
            onSubmitCredentials = { error("unexpected login") },
            onCancelCredentialEntry = { error("unexpected credential action") },
            onRefreshInventory = { error("unexpected refresh") },
            onSelectDevice = { error("information must not select a device") },
            onEmergencyDisconnect = emergency,
            onDismissSheet = close,
            onRequestLocalSelection = { error("information must not request selection") },
            readLocalSelection = { controller.effectiveLocalSelection() }
        )
    }

    private fun sheetExitAction(tag: String): () -> Boolean = requireNotNull(
        ui.onNodeWithTag(tag).performScrollTo().fetchSemanticsNode()
            .config[SemanticsActions.OnClick].action
    )

    private fun openHistoricalDetails() {
        ui.onNodeWithText("Device information").performScrollTo().performClick()
        ui.onAllNodes(isDialog()).assertCountEquals(1)
        ui.onNode(hasAnyAncestor(isDialog()) and hasText(
            "Historical cloud inventory snapshot · Device update time unknown"
        )).assertIsDisplayed()
    }

    @Test fun detailsAutomaticExpiryRemainsReadOnlyAndDialogDoneIsNotWorkflowExit() = runTest {
        withHarness {
            ready()
            val expired = state(controller).copy(
                modeState = PilotModeState.OfflineDefault,
                lastAbortReason = PilotAbortReason.ObservationWindowExpired
            )
            gate.revoke(PilotAbortReason.ObservationWindowExpired)
            val baseline = traffic()
            ui.setContent { detailsLifecycleSheet(expired, controller) }
            openHistoricalDetails()
            ui.onNode(hasAnyAncestor(isDialog()) and hasClickAction()).performClick()
            ui.onAllNodes(isDialog()).assertCountEquals(0)
            ui.onNodeWithText("Device information").performScrollTo().assertIsDisplayed()
            assertEquals(PilotLocalSelectionProjection.NotSelected, controller.effectiveLocalSelection())
            assertFalse(controller.requestLocalSelection())
            ui.onNodeWithText("Local selection: selected").assertDoesNotExist()
            assertEquals(baseline, traffic())
        }
    }

    @Test fun detailsSheetCloseAlreadyCleanWithdrawsOpenDialogAcrossRecomposition() = runTest {
        withHarness {
            ready()
            var displayed by mutableStateOf(state(controller).copy(
                modeState = PilotModeState.OfflineDefault,
                lastAbortReason = PilotAbortReason.ObservationWindowExpired
            ))
            gate.revoke(PilotAbortReason.ObservationWindowExpired)
            var closes = 0
            val baseline = traffic()
            ui.setContent { detailsLifecycleSheet(displayed, controller, close = { closes++ }) }
            // Capture the actual Sheet action before the modal opens; invoke that same
            // semantics callback to verify dialog withdrawal, not physical modal clickability.
            val exit = sheetExitAction("btn_pilot_close_sheet")
            openHistoricalDetails()
            ui.runOnIdle { assertTrue(exit()) }
            ui.onAllNodes(isDialog()).assertCountEquals(0)
            ui.onNodeWithText("Device information").assertDoesNotExist()
            ui.runOnIdle { displayed = displayed.copy(remainingObservationMs = 4_000L, observationNowMs = 11_000L) }
            ui.onAllNodes(isDialog()).assertCountEquals(0)
            ui.onNodeWithText("Device information").assertDoesNotExist()
            assertEquals(1, closes)
            assertEquals(PilotLocalSelectionProjection.NotSelected, controller.effectiveLocalSelection())
            assertEquals(baseline, traffic())
        }
    }

    @Test fun detailsEmergencyAlreadyCleanWithdrawsOpenDialogAcrossRecomposition() = runTest {
        withHarness {
            ready()
            var displayed by mutableStateOf(state(controller).copy(
                modeState = PilotModeState.OfflineDefault,
                lastAbortReason = PilotAbortReason.ObservationWindowExpired
            ))
            gate.revoke(PilotAbortReason.ObservationWindowExpired)
            var emergencies = 0
            val baseline = traffic()
            ui.setContent { detailsLifecycleSheet(displayed, controller, emergency = { emergencies++ }) }
            val exit = sheetExitAction("btn_pilot_emergency_disconnect")
            openHistoricalDetails()
            ui.runOnIdle { assertTrue(exit()) }
            ui.onAllNodes(isDialog()).assertCountEquals(0)
            ui.onNodeWithText("Device information").assertDoesNotExist()
            ui.runOnIdle { displayed = displayed.copy(remainingObservationMs = 3_000L, observationNowMs = 12_000L) }
            ui.onAllNodes(isDialog()).assertCountEquals(0)
            ui.onNodeWithText("Device information").assertDoesNotExist()
            assertEquals(1, emergencies)
            assertEquals(PilotLocalSelectionProjection.NotSelected, controller.effectiveLocalSelection())
            assertEquals(baseline, traffic())
        }
    }

    @Test fun detailsNewVerifiedRunAndSnapshotReplacementResetPresentationOnly() = runTest {
        withHarness {
            ready()
            val verified = state(controller)
            val summary = requireNotNull(verified.targetInventorySummary)
            val expired = verified.copy(modeState = PilotModeState.OfflineDefault,
                lastAbortReason = PilotAbortReason.ObservationWindowExpired)
            var displayed by mutableStateOf(expired, referentialEqualityPolicy())
            gate.revoke(PilotAbortReason.ObservationWindowExpired)
            val baseline = traffic()
            ui.setContent { detailsLifecycleSheet(displayed, controller) }
            val exit = sheetExitAction("btn_pilot_close_sheet")
            openHistoricalDetails()
            ui.runOnIdle { assertTrue(exit()) }
            ui.onNodeWithText("Device information").assertDoesNotExist()
            ui.runOnIdle { displayed = verified }
            ui.onAllNodes(isDialog()).assertCountEquals(0)
            ui.onNodeWithText("Device information").performScrollTo().performClick()
            ui.onAllNodes(isDialog()).assertCountEquals(1)
            assertEquals(PilotLocalSelectionProjection.NotSelected, controller.effectiveLocalSelection())
            val replacement = summary.copy()
            assertEquals(summary, replacement)
            assertNotSame(summary, replacement)
            ui.runOnIdle { displayed = expired.copy(targetInventorySummary = replacement) }
            ui.onAllNodes(isDialog()).assertCountEquals(0)
            openHistoricalDetails()
            ui.runOnIdle { displayed = expired.copy(targetInventorySummary = null) }
            ui.onAllNodes(isDialog()).assertCountEquals(0)
            ui.onNodeWithText("Device information").assertDoesNotExist()
            ui.runOnIdle { displayed = expired }
            ui.onNodeWithText("Device information").performScrollTo().assertIsDisplayed()
            ui.onAllNodes(isDialog()).assertCountEquals(0)
            assertEquals(PilotLocalSelectionProjection.NotSelected, controller.effectiveLocalSelection())
            assertEquals(baseline, traffic())
        }
    }

    @Test fun p02ExplicitSelectionSeparatesAllFiveDimensionsAndNeverUsesGenericSelection() = runTest {
        withHarness {
            ready()
            val cached = state(controller)
            val baseline = traffic()
            ui.setContent { sheet(cached, controller) }
            assertNotSelected()
            clickSelection()
            assertSelected()
            clickSelection()
            assertSelected()
            assertEquals(listOf(1, 1, 0, 0, 0), traffic())
            assertEquals(baseline, traffic())
            assertNull(repository.selectedDevice.value)
            ui.onNodeWithTag("target_inventory_summary").performScrollTo()
                .assertTextContains("Historical cloud inventory snapshot · Device update time unknown")
        }
    }

    @Test fun c04N16RevocationRetractsSelectionEvenWhileInventoryAndModeRemainCached() = runTest {
        withHarness {
            ready()
            val cached = state(controller)
            var redraw by mutableIntStateOf(0)
            ui.setContent { sheet(cached.copy(observationNowMs = redraw.toLong()), controller) }
            clickSelection()
            assertSelected()
            val baseline = traffic()
            ui.runOnIdle {
                gate.revoke(PilotAbortReason.UserEmergencyDisconnect)
                redraw++
            }
            assertNotSelected()
            clickSelection() // A stale rendered action cannot restore revoked authority.
            assertNotSelected()
            assertEquals(baseline, traffic())
            ui.onNodeWithTag("target_inventory_summary").performScrollTo().assertIsDisplayed()
        }
    }

    @Test fun c05CachedModelDeliveryCannotReplaceTheFreshlyGuardedTarget() = runTest {
        withHarness {
            ready()
            val cached = state(controller)
            var displayed by mutableStateOf(cached)
            ui.setContent { sheet(displayed, controller) }
            clickSelection()
            controller.emergencyDisconnectAndWipe()
            ready(context("replacement").copy(
                targetDevice = PilotTargetDevice("LaserSlam", "r8s_synthetic_unit", "R8S-02")
            ))
            assertTrue(controller.requestLocalSelection())
            ui.runOnIdle { displayed = cached.copy(observationNowMs = 10_001L) }
            assertSelected()
            ui.onNodeWithTag("pilot_local_selection_target").performScrollTo()
                .assertTextContains("Locally selected target: R8S-02")
            // The independently labeled history can still describe R8S-01; it is never the
            // source of the active target shown above, even after a late UI model delivery.
            assertEquals(listOf(2, 2, 0, 0, 0), traffic())
        }
    }

    @Test fun l01L02LiteralTokenDeadlineRetractsOnFreshReadWithoutTimerOrCleanupDelivery() = runTest {
        withHarness {
            ready()
            val cached = state(controller)
            var redraw by mutableIntStateOf(0)
            ui.setContent { sheet(cached.copy(observationNowMs = redraw.toLong()), controller) }
            clickSelection()
            ui.runOnIdle { clock.now = 14_999L; redraw++ }
            assertSelected()
            val baseline = traffic()
            // Do not advance the coroutine scheduler. The render must recheck the literal
            // equality deadline before pending cleanup or an expiry notification can run.
            ui.runOnIdle { clock.now = 15_000L; redraw++ }
            assertNotSelected()
            ui.runOnIdle { clock.now = 15_001L; redraw++ }
            assertNotSelected()
            assertEquals(baseline, traffic())
        }
    }

    @Test fun n14ChangedTargetAssociationCannotBeSelectedFromHistoricalSummary() = runTest {
        withHarness {
            ready()
            val cached = state(controller)
            gate.revoke(PilotAbortReason.UserEmergencyDisconnect)
            val replacement = context("wrong-association").copy(
                targetDevice = PilotTargetDevice("LaserSlam", "other_synthetic_unit", "OTHER")
            )
            assertTrue(gate.activate(replacement, runtime, clock.now) is GateActivationResult.Activated)
            val baseline = traffic()
            ui.setContent { sheet(cached, controller) }
            clickSelection()
            assertNotSelected()
            assertEquals(baseline, traffic())
        }
    }

    @Test fun c09C10NewCompositionAndNewControllerNeverRestoreCachedSelectedTrust() = runTest {
        withHarness {
            ready()
            val cached = state(controller)
            var composition by mutableIntStateOf(0)
            var displayedController by mutableStateOf(controller)
            ui.setContent { key(composition) { sheet(cached, displayedController) } }
            clickSelection()
            assertSelected()
            val baseline = traffic()
            val replacement = newController() // Existing session/cache are deliberately retained.
            try {
                ui.runOnIdle { displayedController = replacement; composition++ }
                assertNotSelected()
                clickSelection()
                assertNotSelected()
                ui.runOnIdle { composition++ }
                assertNotSelected()
                assertEquals(baseline, traffic())
            } finally { replacement.close() }
        }
    }

    @Test fun l05N18CleanupFailureRemainsVisibleAfterSelectionAuthorityIsRemoved() = runTest {
        withHarness {
            ready()
            var displayed by mutableStateOf(state(controller))
            ui.setContent { sheet(displayed, controller) }
            clickSelection()
            store.failClear = true
            val baseline = traffic()
            controller.emergencyDisconnectAndWipe()
            runCurrent()
            ui.runOnIdle {
                displayed = displayed.copy(
                    modeState = controller.pilotModeState.value,
                    lastAbortReason = controller.lastAbortReason.value,
                    lastDisconnectResult = controller.lastDisconnectResult.value,
                    hasUnresolvedLiveSession = true
                )
            }
            assertNotSelected()
            ui.onNodeWithTag("btn_pilot_select_local_target").performScrollTo().assertIsNotEnabled()
            ui.onNodeWithTag("pilot_unresolved_live_notice").performScrollTo().assertIsDisplayed()
            ui.onNodeWithTag("pilot_disconnect_status").performScrollTo()
                .assertTextContains("Storage Cleared=false", substring = true)
            assertEquals(baseline, traffic())
        }
    }

    @Test fun v01AbsentCallbacksAndOfflineBuildNeverExposeLocalSelection() = runTest {
        withHarness {
            ready()
            var displayed by mutableStateOf(state(controller))
            var callbacks by mutableStateOf(false)
            ui.setContent { sheet(displayed, controller, enabled = callbacks) }
            ui.onNodeWithTag("pilot_local_selection_panel").assertDoesNotExist()
            ui.runOnIdle {
                displayed = displayed.copy(isLivePilotSupported = false)
                callbacks = true
            }
            ui.onNodeWithTag("pilot_local_selection_panel").assertDoesNotExist()
            assertEquals(listOf(1, 1, 0, 0, 0), traffic())
        }
    }

    @Test fun ownerCredentialLabelDoesNotRelabelTheAccountAsAnIsolatedTestAccount() = runTest {
        withHarness {
            ready()
            val credentialState = state(controller).copy(
                modeState = PilotModeState.AuthorizedReady("synthetic-owner-run", 5_000L)
            )
            var callbacks by mutableStateOf(false)
            ui.setContent { sheet(credentialState, controller, enabled = callbacks) }
            ui.onNodeWithText("Authorized Isolated Test Account").performScrollTo().assertIsDisplayed()
            ui.runOnIdle { callbacks = true }
            ui.onNodeWithText("Externally authorized account").performScrollTo().assertIsDisplayed()
            ui.onNodeWithText("Authorized Isolated Test Account").assertDoesNotExist()
            assertEquals(listOf(1, 1, 0, 0, 0), traffic())
        }
    }

    @Test
    @Config(qualifiers = "vi")
    fun vietnameseSelectionRetainsSeparateStatusAndPhysicalConnectionDisclosure() = runTest {
        withHarness {
            ready()
            val cached = state(controller)
            ui.setContent { sheet(cached, controller) }
            clickSelection()
            ui.onNodeWithTag("pilot_local_selection_status").performScrollTo()
                .assertTextContains("Lựa chọn trong ứng dụng: đã chọn")
                .assertTextContains("Xác thực: hiện còn hiệu lực cho lựa chọn trong ứng dụng")
                .assertTextContains("Quyền: hiện còn hiệu lực cho lựa chọn trong ứng dụng")
                .assertTextContains("Danh mục thiết bị: thiết bị đích hiện được cấp quyền")
                .assertTextContains("Kết nối vật lý: CHƯA ĐƯỢC XÁC LẬP (NOT_ESTABLISHED)")
            ui.onNodeWithText("r8s_synthetic_unit", substring = true).assertDoesNotExist()
        }
    }

    @Test fun p03Z01UiClicksAndInvalidationAddZeroTrafficAtAttachedWireAndDispatchBoundaries() = runTest {
        val http = AtomicInteger()
        val upgrades = AtomicInteger()
        val frames = AtomicInteger()
        val commands = AtomicInteger()
        val opened = CountDownLatch(1)
        val frameSeen = CountDownLatch(1)
        val closed = CountDownLatch(1)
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
                            frames.incrementAndGet(); frameSeen.countDown()
                        }
                        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(code, reason) }
                    })
                }
                http.incrementAndGet()
                return when (request.path) {
                    "/probe" -> MockResponse().setBody("synthetic-positive")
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
        val clock = Clock()
        val gate = PilotAuthorizationGate(setOf(origin), clock = PilotClock { clock.now })
        val endpoint = PilotEndpointConfig(origin,
            pinnedApiOrigin = "https://127.0.0.1:${server.port}", pinnedWssOrigin = "wss://127.0.0.1:${server.port}")
        val trust = AuthorizedPilotEndpointTrustPolicy(endpoint, setOf(origin), allowLoopbackForHermeticTests = true)
        val loopback = TestLoopbackTrustPolicy(setOf(
            UriValidator.NormalizedOrigin("http", "127.0.0.1", server.port),
            UriValidator.NormalizedOrigin("ws", "127.0.0.1", server.port)
        ))
        val calls = PilotActiveCallRegistry()
        val client = PilotClientFactory.buildPilotOkHttpClient(trustPolicy = trust,
            activeCallRegistry = calls, admissionGate = gate, authClock = clock)
        val dispatcher = StandardTestDispatcher(testScheduler)
        val dispatchers = object : DispatcherProvider {
            override val main = dispatcher
            override val default = dispatcher
            override val io = Dispatchers.IO
        }
        val auth = PilotCapabilityRestrictedAuthGateway(
            router = RegionEndpointRouter(globalOverrideUrl = "$origin/prod/oauth"),
            trustPolicy = loopback, authClock = clock, dispatchers = dispatchers,
            baseClient = client, pilotEndpointTrustPolicy = trust, admissionGate = gate
        )
        val inventory = PilotCapabilityRestrictedInventoryGateway(
            OkHttpDeviceInventoryGateway(loopback, clock, dispatchers, client = client), gate, clock, trust
        )
        val coordinator = SessionCoordinator(auth, Store(), BootSessionTimeProvider {
            BootTimeSnapshot("synthetic-boot", clock.now, 1_700_000_000_000L)
        })
        val repository = DeviceInventoryRepository(coordinator, inventory)
        val ws = OkHttpWebSocketTransport(loopback, clock, dispatchers, ConnectionConfig(), client = client)
        val simulator = object : RobotTransport {
            override val robotState = MutableStateFlow(RobotState())
            override suspend fun sendCommand(command: RobotCommand): CommandResult {
                commands.incrementAndGet()
                return CommandResult.Rejected(CommandRejectionReason.TRANSPORT_REJECTED, "synthetic-positive")
            }
        }
        val controller = PilotSessionController(gate, runtime, trust, coordinator, repository, auth, ws,
            simulator, clock, dispatchers = dispatchers, activeCallRegistry = calls, scope = backgroundScope)
        fun observed() = listOf(http.get(), upgrades.get(), frames.get(), commands.get())
        try {
            // Independent positive controls attach actual loopback HTTP/WS and command observers.
            probeClient.newCall(Request.Builder().url("$origin/probe").build()).execute().use { assertEquals(200, it.code) }
            val probe = probeClient.newWebSocket(Request.Builder().url("$wsOrigin/probe-ws").build(), object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) { opened.countDown() }
                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) { closed.countDown() }
            })
            assertTrue(opened.await(2, TimeUnit.SECONDS))
            assertTrue(probe.send("synthetic-positive"))
            assertTrue(frameSeen.await(2, TimeUnit.SECONDS))
            assertTrue(probe.close(1000, "complete"))
            assertTrue(closed.await(2, TimeUnit.SECONDS))
            simulator.sendCommand(RobotCommand.CLEAN)
            assertEquals(listOf(1, 1, 1, 1), observed())
            assertTrue(controller.activatePilot(context().copy(endpointConfig = endpoint)) is GateActivationResult.Activated)
            assertTrue(controller.submitCredentials(AuthCredentials("+1", "owner@example.invalid", charArrayOf('x'))) is AuthResult.Success)
            assertNotNull(controller.fetchAndValidateTargetInventory())
            assertEquals(listOf(3, 1, 1, 1), observed()) // Separate authorized LOGIN+INVENTORY baseline.
            val cached = state(controller)
            ui.setContent { sheet(cached, controller) }
            val baseline = observed()
            clickSelection()
            assertSelected()
            repeat(2) { clickSelection() }
            controller.emergencyDisconnectAndWipe()
            runCurrent()
            assertNotSelected()
            assertEquals(baseline, observed())
            assertEquals(4, server.requestCount)
            assertNull(repository.selectedDevice.value)
            // Sensitivity: the same zero-delta assertion must reject one extra fixture event.
            probeClient.newCall(Request.Builder().url("$origin/probe").build()).execute().use { assertEquals(200, it.code) }
            assertTrue(runCatching { assertEquals(baseline, observed()) }.exceptionOrNull() is AssertionError)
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
