package com.weback.robot

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.weback.robot.core.AppContainer
import com.weback.robot.domain.pilot.GateActivationResult
import com.weback.robot.domain.pilot.PilotAbortReason
import com.weback.robot.domain.pilot.PilotAuthorizationContext
import com.weback.robot.domain.pilot.PilotModeState
import com.weback.robot.ui.DashboardViewModel
import com.weback.robot.ui.pilot.EphemeralPasswordBuffer
import com.weback.robot.ui.pilot.PilotReadinessSheet
import com.weback.robot.ui.pilot.PilotSheetUiState
import com.weback.robot.ui.screens.DashboardScreen
import com.weback.robot.ui.theme.WeBackTheme
import kotlinx.coroutines.launch

private enum class ActivePilotWorkflow {
    OFFLINE_MOCK,
    LIVE_PILOT
}

class MainActivity : ComponentActivity() {

    internal companion object {
        @Volatile
        internal var testContainerOverride: AppContainer? = null

        @Volatile
        internal var testLiveAuthorizationContext: PilotAuthorizationContext? = null
    }

    internal var activePasswordBuffer: EphemeralPasswordBuffer? = null
        private set

    private fun resolveContainer(): AppContainer =
        (if (BuildConfig.DEBUG) testContainerOverride else null)
            ?: (application as WeBackApplication).container

    private fun resolveStagedLiveContext(): PilotAuthorizationContext? =
        if (BuildConfig.PILOT_INTERNET_CAPABLE && BuildConfig.DEBUG) testLiveAuthorizationContext else null

    private val viewModel: DashboardViewModel by viewModels {
        val container = resolveContainer()
        DashboardViewModel.Factory(
            robotTransport = container.robotTransport,
            dispatchers = container.dispatcherProvider,
            clock = container.clock,
            appVersion = getString(R.string.app_version)
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val container = resolveContainer()
            val mockPilotController = container.offlineMockPilotController
            val livePilotController = container.pilotSessionController
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()

            var activeWorkflow by remember { mutableStateOf(ActivePilotWorkflow.OFFLINE_MOCK) }
            var liveAuthReviewVisible by remember { mutableStateOf(false) }
            var liveAuthReviewError by remember { mutableStateOf<String?>(null) }
            var showPilotSheet by remember { mutableStateOf(false) }

            val isLiveActive = BuildConfig.PILOT_INTERNET_CAPABLE && activeWorkflow == ActivePilotWorkflow.LIVE_PILOT
            val activeController = if (isLiveActive) livePilotController else mockPilotController
            val activeGate = if (isLiveActive) container.pilotAuthorizationGate else container.offlineMockAuthorizationGate

            val pilotMode by activeController.pilotModeState.collectAsStateWithLifecycle()
            val remainingMs by activeController.remainingObservationMs.collectAsStateWithLifecycle()
            val connectionState by activeController.connectionState.collectAsStateWithLifecycle()
            val inventoryState by activeController.inventoryState.collectAsStateWithLifecycle()
            val selectedDevice by activeController.selectedDevice.collectAsStateWithLifecycle()
            val lastAbort by activeController.lastAbortReason.collectAsStateWithLifecycle()
            val lastDisconnect by activeController.lastDisconnectResult.collectAsStateWithLifecycle()
            val targetInventorySummary by activeController.targetInventorySummary.collectAsStateWithLifecycle()
            val lastQuarantinedObservation by activeController.lastQuarantinedObservation.collectAsStateWithLifecycle()

            val passwordBuffer = remember { EphemeralPasswordBuffer() }
            activePasswordBuffer = passwordBuffer
            DisposableEffect(Unit) {
                onDispose {
                    passwordBuffer.wipe()
                    if (activePasswordBuffer === passwordBuffer) {
                        activePasswordBuffer = null
                    }
                }
            }
            val coroutineScope = rememberCoroutineScope()

            val stagedLiveCtx = resolveStagedLiveContext()
            val liveReviewSummary = stagedLiveCtx?.let { ctx ->
                buildString {
                    append("Auth ID: ${ctx.authorizationId}\n")
                    append("PO: ${ctx.externalApproval?.approvedByProductOwner ?: "NONE"} (${ctx.externalApproval?.productOwnerApproved == true}) | ")
                    append("Lead: ${ctx.externalApproval?.approvedByLeadMaintainer ?: "NONE"} (${ctx.externalApproval?.leadMaintainerApproved == true}) | ")
                    append("Ref: ${ctx.externalApproval?.externalRecordRef ?: "NONE"}\n")
                    append("Target: ${ctx.targetDevice.redactedTag} (${ctx.targetDevice.expectedSubTypeFamily}) | ")
                    append("Auth Origin: ${ctx.endpointConfig.approvedAuthOrigin}${ctx.endpointConfig.approvedAuthPath}\n")
                    append("Budgets: login<=${ctx.budgets.maxLoginAttempts}, inv<=${ctx.budgets.maxInventoryRequests}, ws=${ctx.budgets.maxInitialWsConnections}/${ctx.budgets.maxWsReconnectAttempts}, cmd=${ctx.budgets.maxPhysicalRobotCommands}, window<=${ctx.budgets.observationWindowMs}ms")
                }
            }

            WeBackTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    DashboardScreen(
                        uiState = uiState,
                        onIntent = viewModel::onIntent,
                        onOpenPilotSheet = { showPilotSheet = true }
                    )

                    if (showPilotSheet) {
                        Surface(modifier = Modifier.fillMaxSize()) {
                            PilotReadinessSheet(
                                state = PilotSheetUiState(
                                    modeState = pilotMode,
                                    authorizationId = activeGate.currentContext?.authorizationId
                                        ?: "DISABLED (OFFLINE)",
                                    modeLabel = if (isLiveActive) {
                                        "LIVE PILOT (ZERO-WS AUTH & SINGLE TARGET INVENTORY) — ${BuildConfig.APPLICATION_ID}"
                                    } else if (BuildConfig.PILOT_INTERNET_CAPABLE) {
                                        "PILOT BUILD (${BuildConfig.APPLICATION_ID}) — OFFLINE DEFAULT / SYNTHETIC MOCK WORKFLOW ONLY"
                                    } else {
                                        "OFFLINE / MOCK PILOT WORKFLOW — SYNTHETIC FIXTURES ONLY (NO NETWORK)"
                                    },
                                    approvedAuthOrigin = activeGate.currentContext
                                        ?.endpointConfig?.approvedAuthOrigin ?: "DISABLED",
                                    pinnedApiOrigin = activeGate.currentContext
                                        ?.endpointConfig?.pinnedApiOrigin,
                                    pinnedWssOrigin = activeGate.currentContext
                                        ?.endpointConfig?.pinnedWssOrigin,
                                    quarantinedSummary = (pilotMode as? PilotModeState.AwaitingOriginConfirmation)?.observedOrigins
                                        ?: lastQuarantinedObservation,
                                    remainingObservationMs = remainingMs,
                                    connectionState = connectionState,
                                    inventoryState = inventoryState,
                                    selectedDevice = selectedDevice,
                                    lastAbortReason = lastAbort,
                                    lastDisconnectResult = lastDisconnect,
                                    allowLiveWorkflowEntry = BuildConfig.PILOT_INTERNET_CAPABLE,
                                    isLiveWorkflowActive = isLiveActive,
                                    isLiveAuthReviewVisible = liveAuthReviewVisible,
                                    liveAuthReviewSummary = liveReviewSummary,
                                    liveAuthReviewError = liveAuthReviewError,
                                    allowTelemetryObserve = !isLiveActive,
                                    targetInventorySummary = targetInventorySummary
                                ),
                                passwordBuffer = passwordBuffer,
                                onSubmitCredentials = { creds ->
                                    coroutineScope.launch {
                                        activeController.submitCredentials(creds)
                                    }
                                },
                                onCancelCredentialEntry = {
                                    coroutineScope.launch {
                                        activeController.emergencyDisconnectAndWipe(PilotAbortReason.UserEmergencyDisconnect)
                                    }
                                },
                                onRefreshInventory = {
                                    coroutineScope.launch {
                                        if (isLiveActive) {
                                            livePilotController.fetchAndValidateTargetInventory()
                                        } else {
                                            mockPilotController.refreshReadOnlyInventory()
                                        }
                                    }
                                },
                                onSelectDevice = { thingName ->
                                    if (!isLiveActive) {
                                        mockPilotController.selectAndObserveDevice(thingName)
                                    }
                                },
                                onEmergencyDisconnect = {
                                    coroutineScope.launch {
                                        activeController.emergencyDisconnectAndWipe(PilotAbortReason.UserEmergencyDisconnect)
                                    }
                                },
                                onDismissSheet = {
                                    showPilotSheet = false
                                    liveAuthReviewVisible = false
                                    liveAuthReviewError = null
                                },
                                onStartMockPilot = {
                                    liveAuthReviewVisible = false
                                    liveAuthReviewError = null
                                    activeWorkflow = ActivePilotWorkflow.OFFLINE_MOCK
                                    container.startOfflineMockPilot()
                                },
                                onStartLiveAuthReview = if (BuildConfig.PILOT_INTERNET_CAPABLE) {
                                    {
                                        activeWorkflow = ActivePilotWorkflow.LIVE_PILOT
                                        liveAuthReviewVisible = true
                                        liveAuthReviewError = null
                                    }
                                } else {
                                    null
                                },
                                onValidateLiveAuthorization = if (BuildConfig.PILOT_INTERNET_CAPABLE) {
                                    {
                                        val currentCtx = resolveStagedLiveContext()
                                        if (currentCtx == null) {
                                            liveAuthReviewError = "External countersigned PilotAuthorizationContext is required; UI controls cannot grant authorization."
                                        } else {
                                            when (val res = livePilotController.activatePilot(currentCtx, isUiCheckboxOnly = false)) {
                                                is GateActivationResult.Activated -> {
                                                    liveAuthReviewVisible = false
                                                    liveAuthReviewError = null
                                                }
                                                is GateActivationResult.Rejected -> {
                                                    liveAuthReviewError = res.safeMessage
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    null
                                },
                                onCancelLiveAuthReview = {
                                    liveAuthReviewVisible = false
                                    liveAuthReviewError = null
                                    activeWorkflow = ActivePilotWorkflow.OFFLINE_MOCK
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        activePasswordBuffer?.wipe()
        activePasswordBuffer = null
        super.onDestroy()
    }
}
