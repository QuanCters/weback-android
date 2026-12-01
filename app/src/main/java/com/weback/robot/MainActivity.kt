package com.weback.robot

import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.weback.robot.map.fixture.SimulatorMapContent
import com.weback.robot.ui.DashboardViewModel
import com.weback.robot.schedule.scheduleContent
import com.weback.robot.ui.map.DiagnosticInspectorScreen
import com.weback.robot.ui.map.DiagnosticInspectorViewModel
import com.weback.robot.ui.map.MapScreen
import com.weback.robot.ui.map.MapViewModel
import com.weback.robot.ui.screens.SimulatorSettingsPanel
import com.weback.robot.ui.screens.AppLanguagePreference
import com.weback.robot.ui.screens.DashboardScreen
import com.weback.robot.ui.theme.WeBackTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val dashboardTransport by lazy { (application as WeBackApplication).container.robotTransport }
    private val simulatorSchedules by lazy { scheduleContent(dashboardTransport) }

    private val viewModel: DashboardViewModel by viewModels {
        val app = application as WeBackApplication
        DashboardViewModel.Factory(
            robotTransport = dashboardTransport,
            dispatchers = app.container.dispatcherProvider,
            clock = app.container.clock,
            appVersion = getString(R.string.app_version)
        )
    }

    private val mapViewModel: MapViewModel by viewModels {
        val app = application as WeBackApplication
        MapViewModel.Factory(
            repository = app.container.localMapRepository,
            dispatchers = app.container.dispatcherProvider
        )
    }

    private val inspectorViewModel: DiagnosticInspectorViewModel by viewModels {
        DiagnosticInspectorViewModel.Factory((application as WeBackApplication).container.localMapRepository)
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase)
        (newBase.applicationContext as? WeBackApplication)?.sessionUiLocale?.let { language ->
            applyOverrideConfiguration(Configuration().apply { setLocale(language) })
        }
    }

    override fun onResume() {
        super.onResume()
        val bridge = (application as? WeBackApplication)?.container?.pilotCapabilityBridge ?: return
        lifecycleScope.launch {
            bridge.enforceDeadlinesOnResume()
        }
    }

    override fun onStop() {
        super.onStop()
        mapViewModel.clearTargetConfirmation()
        val app = application as? WeBackApplication ?: return
        if (isChangingConfigurations) {
            app.container.localMapRepository.onConfigurationChanged()
        } else {
            app.container.localMapRepository.onLifecycleBackground()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val app = application as WeBackApplication
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val mapUiState by mapViewModel.uiState.collectAsStateWithLifecycle()
            var showLocalMapViewer by rememberSaveable { mutableStateOf(false) }

            var showInspector by rememberSaveable { mutableStateOf(false) }

            val renderWorkspace: @Composable (
                onOpenPilotSheet: (() -> Unit)?,
                pilotButtonLabel: String,
                unresolvedCleanupNotice: String?,
                hideLocalMapForPilotSheet: Boolean,
                selectedDeviceId: String?
            ) -> Unit = { onOpenPilotSheet, pilotButtonLabel, unresolvedCleanupNotice, hideLocalMapForPilotSheet, selectedDeviceId ->
                BackHandler(enabled = showLocalMapViewer && !hideLocalMapForPilotSheet) {
                    showLocalMapViewer = false
                }

                if (showInspector && showLocalMapViewer && !hideLocalMapForPilotSheet) {
                    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).safeDrawingPadding()) {
                        Box(Modifier.weight(1f)) {
                            DiagnosticInspectorScreen(inspectorViewModel, onBack = { showInspector = false })
                        }
                        if (mapUiState.canStopLive) {
                            OutlinedButton(
                                onClick = mapViewModel::onStopSession,
                                modifier = Modifier
                                    .padding(horizontal = 12.dp)
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("btn_live_stop")
                            ) {
                                Text(stringResource(R.string.action_live_stop))
                            }
                        }
                    }
                } else if (showLocalMapViewer && !hideLocalMapForPilotSheet) {
                    Surface(modifier = Modifier.fillMaxSize()) {
                        MapScreen(
                            viewModel = mapViewModel,
                            onOpenDiagnostics = { showInspector = true },
                            onNavigateBack = { showLocalMapViewer = false }
                        )
                    }
                } else {
                    DashboardScreen(
                        uiState = uiState,
                        onIntent = viewModel::onIntent,
                        selectedDeviceId = selectedDeviceId,
                        dashboardVisible = !hideLocalMapForPilotSheet,
                        onOpenPilotSheet = onOpenPilotSheet,
                        pilotButtonLabel = pilotButtonLabel,
                        unresolvedCleanupNotice = unresolvedCleanupNotice,
                        schedulePanel = simulatorSchedules,
                        onOpenLocalMap = { showLocalMapViewer = true },
                        settings = {
                            if (BuildConfig.BUILD_TYPE == "debug" && !hideLocalMapForPilotSheet) {
                                AppLanguagePreference { selected ->
                                    if (app.sessionUiLocale != selected) {
                                        app.sessionUiLocale = selected
                                        recreate()
                                    }
                                }
                                viewModel.simulatorSettingsSource?.let { simulator ->
                                    SimulatorSettingsPanel(simulator)
                                    SimulatorMapContent(simulator)
                                }
                            }
                        }
                    )
                }
            }

            val bridge = app.container.pilotCapabilityBridge
            if (bridge != null) {
                bridge.Content(
                    showLocalMapViewer = showLocalMapViewer,
                    onDismissLocalMapViewer = { showInspector = false; showLocalMapViewer = false }
                ) { onOpenPilotSheet, pilotButtonLabel, unresolvedCleanupNotice, hideLocalMapForPilotSheet, selectedDeviceId ->
                    renderWorkspace(
                        onOpenPilotSheet,
                        pilotButtonLabel,
                        unresolvedCleanupNotice,
                        hideLocalMapForPilotSheet,
                        selectedDeviceId
                    )
                }
            } else {
                WeBackTheme {
                    Box(modifier = Modifier.fillMaxSize()) {
                        renderWorkspace(
                            null,
                            "",
                            null,
                            false,
                            null
                        )
                    }
                }
            }
        }
    }
}
